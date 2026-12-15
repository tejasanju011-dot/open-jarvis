package com.openjarvis.bridge

import android.content.Context
import android.net.LocalServerSocket
import android.net.LocalSocket
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.graphify.GraphifyRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.util.concurrent.atomic.AtomicInteger

/**
 * Same-device IPC bridge. Android's abstract local socket namespace replaces TCP.
 * Peer identity comes from kernel-provided credentials, never Process.myUid().
 */
class SocketServer(
    private val context: Context,
    private val agentCore: AgentCore,
    private val graphifyRepo: GraphifyRepository
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile private var serverSocket: LocalServerSocket? = null
    @Volatile private var isRunning = false
    private val activeClients = AtomicInteger(0)
    private val lifecycleLock = Any()

    companion object {
        const val SOCKET_NAME = "openjarvis.bridge"
        private const val MAX_COMMAND_LENGTH = 2000
        private const val MAX_CLIENTS = 4
        private const val CLIENT_READ_TIMEOUT_MS = 5_000
    }

    fun start() {
        synchronized(lifecycleLock) {
            if (isRunning) return
            isRunning = true
            scope.launch { acceptConnections() }
        }
    }

    fun stop() = synchronized(lifecycleLock) {
        isRunning = false
        try { serverSocket?.close() } catch (_: Exception) { }
        serverSocket = null
        scope.coroutineContext[Job]?.cancelChildren()
    }

    /** TCP ports are no longer used; retained for compatibility with older callers. */
    @Deprecated("The bridge now uses an abstract local socket, not a TCP port.")
    fun getPort(): Int = 0

    private suspend fun acceptConnections() = withContext(Dispatchers.IO) {
        try {
            val localServer = LocalServerSocket(SOCKET_NAME)
            serverSocket = localServer
            while (isRunning) {
                try {
                    val client = localServer.accept()
                    if (activeClients.incrementAndGet() > MAX_CLIENTS) {
                        activeClients.decrementAndGet()
                        try { client.close() } catch (_: Exception) { }
                        continue
                    }
                    scope.launch {
                        try { handleClient(client) }
                        finally { activeClients.decrementAndGet() }
                    }
                } catch (e: Exception) {
                    if (isRunning) delay(100)
                }
            }
        } catch (e: Exception) {
            if (isRunning) e.printStackTrace()
        } finally {
            try { serverSocket?.close() } catch (_: Exception) { }
            serverSocket = null
        }
    }

    private fun isAuthorized(clientSocket: LocalSocket): Boolean =
        try {
            clientSocket.peerCredentials.uid == context.applicationInfo.uid
        } catch (_: Exception) {
            false
        }

    private suspend fun handleClient(clientSocket: LocalSocket) = withContext(Dispatchers.IO) {
        try {
            clientSocket.soTimeout = CLIENT_READ_TIMEOUT_MS
            val writer = PrintWriter(clientSocket.outputStream, true)
            if (!isAuthorized(clientSocket)) {
                writer.println(SocketProtocol.createErrorResponse("", "unauthorized"))
                return@withContext
            }

            val reader = BufferedReader(InputStreamReader(clientSocket.inputStream))
            val line = SocketProtocol.readBoundedLine(reader, MAX_COMMAND_LENGTH) ?: run {
                writer.println(SocketProtocol.createErrorResponse("", "empty, incomplete, or oversized request"))
                return@withContext
            }

            val request = SocketProtocol.parseRequest(line)
            if (request == null) {
                writer.println(SocketProtocol.createErrorResponse("", "invalid JSON"))
                return@withContext
            }

            val (requestId, cmd) = request
            when (cmd.lowercase()) {
                "status" -> handleStatus(writer, requestId)
                "history" -> handleHistory(writer, requestId)
                "providers" -> handleProviders(writer, requestId)
                "memory" -> handleMemory(writer, requestId)
                else -> handleCommand(writer, requestId, cmd)
            }
            writer.flush()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try { clientSocket.close() } catch (_: Exception) { }
        }
    }

    private fun handleStatus(writer: PrintWriter, requestId: String) {
        val accessibilityEnabled = com.openjarvis.accessibility.JarvisAccessibilityService.instance != null
        val provider = try { agentCore.getCurrentProviderName() } catch (_: Exception) { "unknown" }
        val statusJson = buildString {
            append("{")
            append("\"requestId\":\"${SocketProtocol.escapeJson(requestId)}\",")
            append("\"status\":\"done\",")
            append("\"result\":{")
            append("\"service\":\"running\",")
            append("\"accessibility\":${accessibilityEnabled},")
            append("\"provider\":\"${SocketProtocol.escapeJson(provider)}\"")
            append("}}")
        }
        writer.println(statusJson)
    }

    private suspend fun handleHistory(writer: PrintWriter, requestId: String) {
        val tasks = graphifyRepo.getRecentTasks(10)
        val tasksJson = tasks.joinToString(",", "[", "]") { task ->
            """{"id":${task.id},"command":"${SocketProtocol.escapeJson(task.command)}","result":"${SocketProtocol.escapeJson(task.result)}","timestamp":${task.timestamp}}"""
        }
        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"done","result":$tasksJson}""")
    }

    private suspend fun handleProviders(writer: PrintWriter, requestId: String) {
        val providers = graphifyRepo.getProviderStats()
        val providersJson = providers.joinToString(",", "[", "]") { p ->
            """{"name":"${SocketProtocol.escapeJson(p.name)}","useCount":${p.useCount},"successRate":${p.successRate}}"""
        }
        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"done","result":$providersJson}""")
    }

    private suspend fun handleMemory(writer: PrintWriter, requestId: String) {
        val memory = graphifyRepo.buildMemoryContext("")
        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"done","result":"${SocketProtocol.escapeJson(memory)}"}""")
    }

    private suspend fun handleCommand(writer: PrintWriter, requestId: String, cmd: String) {
        val job = scope.launch {
            agentCore.getStateFlow().collectLatest { state ->
                when (state) {
                    is AgentState.Running -> {
                        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"progress","result":"${SocketProtocol.escapeJson(state.step)}"}""")
                        writer.flush()
                    }
                    is AgentState.Done -> {
                        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"done","result":"${SocketProtocol.escapeJson(state.result)}"}""")
                        writer.flush()
                        cancel()
                    }
                    is AgentState.Error -> {
                        writer.println("""{"requestId":"${SocketProtocol.escapeJson(requestId)}","status":"error","result":"${SocketProtocol.escapeJson(state.message)}"}""")
                        writer.flush()
                        cancel()
                    }
                    is AgentState.Idle -> Unit
                }
            }
        }
        agentCore.executeTask(cmd)
        job.join()
    }
}
