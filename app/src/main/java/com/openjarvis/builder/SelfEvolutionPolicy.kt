package com.openjarvis.builder

/**
 * Runtime policy for maximum-safe-autonomy code evolution.
 *
 * Jarvis may prepare and validate source proposals in its private workspace.
 * Repository publication and release remain separate, authenticated operations;
 * an API token must never be embedded in the APK.
 */
object SelfEvolutionPolicy {

    enum class ChangeRisk { LOW, REVIEW_REQUIRED, PROTECTED }

    data class Decision(
        val allowed: Boolean,
        val risk: ChangeRisk,
        val reason: String
    )

    private val protectedSegments = listOf(
        "manifest",
        "build.gradle",
        "settings.gradle",
        "gradle.properties",
        "local.properties",
        "proguard",
        "keystore",
        "signing",
        "secret",
        "credential",
        "apikey",
        "api_key",
        "token",
        "permission",
        "accessibility",
        ".github/workflows"
    )

    private val reviewRequiredSegments = listOf(
        "diagnostics",
        "security",
        "agent",
        "automation",
        "bridge",
        "voice",
        "wake"
    )

    fun evaluate(relativePath: String, content: String): Decision {
        val path = relativePath.trim().replace(Regex("""\\+"""), "/").lowercase()
        if (path.isBlank() || path.startsWith("/") || path.contains(":") ||
            path.split("/").any { it.isBlank() || it == "." || it == ".." }
        ) {
            return Decision(false, ChangeRisk.PROTECTED, "Unsafe or absolute source path.")
        }

        val extension = path.substringAfterLast('.', "")
        if (extension !in setOf("kt", "java", "md", "txt", "json")) {
            return Decision(false, ChangeRisk.PROTECTED, "This file type is outside the source proposal allowlist.")
        }

        if (protectedSegments.any { segment ->
                path.contains(segment) || path.contains(segment.replace("/", ""))
            }
        ) {
            return Decision(false, ChangeRisk.PROTECTED, "Protected project, permission, signing, workflow, or credential files cannot be changed by the in-app evolution engine.")
        }

        if (content.length > MAX_PROPOSAL_CHARS) {
            return Decision(false, ChangeRisk.PROTECTED, "Proposal exceeds the configured size limit.")
        }

        val review = reviewRequiredSegments.any { path.contains(it) }
        return if (review) {
            Decision(true, ChangeRisk.REVIEW_REQUIRED, "Allowed for proposal generation; mandatory human review and CI verification are required.")
        } else {
            Decision(true, ChangeRisk.LOW, "Allowed in the isolated proposal workspace; build verification is still required.")
        }
    }

    const val MAX_PROPOSAL_CHARS = 200_000
}
