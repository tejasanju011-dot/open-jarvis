package com.openjarvis.agent

/**
 * Conservative, deterministic risk classification for UI actions.
 * The model's claimed package is not trusted; callers pass the observed foreground package.
 */
object ActionRiskPolicy {
    private val communicationPackages = setOf(
        "com.whatsapp", "com.google.android.apps.messaging", "com.instagram.android",
        "com.facebook.orca", "org.telegram.messenger", "com.discord"
    )
    private val financePackages = setOf(
        "com.google.android.apps.wallet", "com.paytm", "com.phonepe", "com.razorpay"
    )
    private val consequentialTargets = listOf(
        "send", "delete", "remove", "pay", "purchase", "buy", "transfer",
        "post", "publish", "confirm", "submit", "place order"
    )

    fun requiresConfirmation(action: Action, foregroundPackage: String?): Boolean {
        val foreground = foregroundPackage?.lowercase().orEmpty()
        return when (action.action) {
            // If Android cannot identify the active window, fail closed and ask the user.
            Action.TYPE -> foreground.isBlank() ||
                foreground in communicationPackages || foreground in financePackages
            Action.TAP -> {
                val target = action.text?.lowercase()?.trim().orEmpty()
                target.isNotBlank() && consequentialTargets.any { target == it || target.contains(it) }
            }
            else -> false
        }
    }

    fun describe(action: Action, foregroundPackage: String?): String {
        val app = foregroundPackage?.takeIf { it.isNotBlank() } ?: "the current app"
        return when (action.action) {
            Action.TYPE -> "Enter this text in $app:\n${action.value.orEmpty().take(500)}"
            Action.TAP -> "Tap '${action.text.orEmpty()}' in $app"
            else -> "Run ${action.action} in $app"
        }
    }
}

data class PendingActionApproval(
    val description: String,
    val actionType: String
)
