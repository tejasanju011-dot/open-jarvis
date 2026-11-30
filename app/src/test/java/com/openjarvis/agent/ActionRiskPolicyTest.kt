package com.openjarvis.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionRiskPolicyTest {
    @Test fun typingInWhatsAppRequiresApproval() {
        assertTrue(ActionRiskPolicy.requiresConfirmation(Action(Action.TYPE, value = "hello"), "com.whatsapp"))
    }

    @Test fun typingInOrdinaryAppDoesNotRequireApproval() {
        assertFalse(ActionRiskPolicy.requiresConfirmation(Action(Action.TYPE, value = "hello"), "com.android.chrome"))
    }

    @Test fun consequentialTapRequiresApproval() {
        assertTrue(ActionRiskPolicy.requiresConfirmation(Action(Action.TAP, text = "Send"), "com.whatsapp"))
        assertTrue(ActionRiskPolicy.requiresConfirmation(Action(Action.TAP, text = "Delete account"), "com.example.app"))
    }

    @Test fun ordinaryNavigationTapDoesNotRequireApproval() {
        assertFalse(ActionRiskPolicy.requiresConfirmation(Action(Action.TAP, text = "Settings"), "com.android.settings"))
    }

    @Test fun unknownForegroundDoesNotTreatTypingAsMessaging() {
        assertFalse(ActionRiskPolicy.requiresConfirmation(Action(Action.TYPE, value = "hello"), null))
    }
}