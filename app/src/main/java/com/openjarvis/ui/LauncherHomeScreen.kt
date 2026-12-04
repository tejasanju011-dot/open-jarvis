package com.openjarvis.ui

import android.content.Intent
import android.content.pm.ResolveInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.openjarvis.ui.theme.VoidColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private data class LauncherApp(
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: android.graphics.drawable.Drawable
)

@Composable
fun LauncherHomeScreen(
    onOpenAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<LauncherApp>>(emptyList()) }
    var showDrawer by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    LaunchedEffect(Unit) {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = context.packageManager.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { info: ResolveInfo ->
                val activity = info.activityInfo ?: return@mapNotNull null
                if (activity.packageName == context.packageName) return@mapNotNull null
                LauncherApp(
                    label = info.loadLabel(context.packageManager)?.toString() ?: activity.packageName,
                    packageName = activity.packageName,
                    activityName = activity.name,
                    icon = info.loadIcon(context.packageManager)
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    val visibleApps = remember(apps, search) {
        apps.filter { it.label.contains(search, ignoreCase = true) }
    }

    Box(
        modifier = modifier.fillMaxSize().background(VoidColor.Void950)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding()
                .navigationBarsPadding().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(30.dp))
            Text(
                text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(currentTimeMillis)),
                color = VoidColor.TextSecondary,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = SimpleDateFormat("h:mm", Locale.getDefault()).format(Date(currentTimeMillis)),
                color = VoidColor.TextPrimary,
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Light
            )
            Spacer(Modifier.height(30.dp))

            if (!showDrawer) {
                Text("J.A.R.V.I.S", color = VoidColor.Cyan,
                    style = MaterialTheme.typography.labelLarge, letterSpacing = MaterialTheme.typography.labelLarge.letterSpacing)
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.size(176.dp).clickable { onOpenAssistant() },
                    shape = CircleShape,
                    color = VoidColor.Void800,
                    border = androidx.compose.foundation.BorderStroke(1.dp, VoidColor.Cyan.copy(alpha = 0.65f)),
                    shadowElevation = 18.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Mic, contentDescription = "Talk to Jarvis",
                                tint = VoidColor.Cyan, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("TALK TO ME", color = VoidColor.TextPrimary,
                                style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
                        }
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text("Your assistant is ready.", color = VoidColor.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    apps.take(4).forEach { app -> AppShortcut(app) }
                }
                Spacer(Modifier.height(18.dp))
            } else {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }
                )
                Spacer(Modifier.height(14.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 76.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleApps, key = { it.packageName }) { app -> AppShortcut(app) }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                shape = RoundedCornerShape(24.dp),
                color = VoidColor.Void800
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavigationAction("Home", Icons.Filled.TaskAlt) { showDrawer = false; search = "" }
                    NavigationAction(if (showDrawer) "Close" else "Apps", Icons.Filled.Apps) { showDrawer = !showDrawer; search = "" }
                    NavigationAction("Tasks", Icons.Filled.TaskAlt, onOpenTasks)
                    NavigationAction("Settings", Icons.Filled.Settings, onOpenSettings)
                }
            }
        }
    }
}

@Composable
private fun AppShortcut(app: LauncherApp) {
    val context = LocalContext.current
    val iconBitmap = remember(app.packageName) { runCatching { app.icon.toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    Column(
        modifier = Modifier.width(72.dp).clickable {
            val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(app.packageName, app.activityName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launch) }
        }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (iconBitmap != null) {
            Image(iconBitmap, contentDescription = app.label,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)))
        }
        Spacer(Modifier.height(5.dp))
        Text(app.label, color = VoidColor.TextPrimary,
            style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun NavigationAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = VoidColor.Cyan, modifier = Modifier.size(22.dp))
        Text(label, color = VoidColor.TextSecondary, style = MaterialTheme.typography.labelSmall)
    }
}
