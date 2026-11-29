package com.openjarvis.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfEvolutionPolicyTest {

    @Test
    fun allowsOrdinaryKotlinSourceAsIsolatedProposal() {
        val decision = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/example/Feature.kt",
            "package com.example\nclass Feature"
        )
        assertTrue(decision.allowed)
        assertEquals(SelfEvolutionPolicy.ChangeRisk.LOW, decision.risk)
    }

    @Test
    fun requiresReviewForAgentAndSecuritySensitiveSource() {
        val decision = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/openjarvis/agent/AgentCore.kt",
            "class AgentCore"
        )
        assertTrue(decision.allowed)
        assertEquals(SelfEvolutionPolicy.ChangeRisk.REVIEW_REQUIRED, decision.risk)
    }

    @Test
    fun blocksBuildAndManifestFiles() {
        assertFalse(SelfEvolutionPolicy.evaluate("app/build.gradle", "plugins {}").allowed)
        assertFalse(SelfEvolutionPolicy.evaluate("app/src/main/AndroidManifest.xml", "<manifest/>").allowed)
    }

    @Test
    fun blocksTraversalAndUnsupportedExtensions() {
        assertFalse(SelfEvolutionPolicy.evaluate("../outside/Feature.kt", "class Feature").allowed)
        assertFalse(SelfEvolutionPolicy.evaluate("app/src/main/res/layout/screen.xml", "<View/>").allowed)
    }

    @Test
    fun blocksOversizedProposals() {
        val decision = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/example/Feature.kt",
            "x".repeat(SelfEvolutionPolicy.MAX_PROPOSAL_CHARS + 1)
        )
        assertFalse(decision.allowed)
    }
}
