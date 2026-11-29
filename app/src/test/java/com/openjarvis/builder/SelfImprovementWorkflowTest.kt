package com.openjarvis.builder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic CI checks for the guarded self-improvement pipeline.
 *
 * These tests exercise proposal validation and policy enforcement with a
 * deliberately broken fixture. They do not claim to invoke the live LLM.
 */
class SelfImprovementWorkflowTest {

    @Test
    fun acceptsAReviewedCorrectionForAnIsolatedSourceBug() {
        val original = """
            package com.example
            class Counter {
                fun next(value: Int): Int = value - 1
            }
        """.trimIndent()

        val corrected = """
            package com.example
            class Counter {
                fun next(value: Int): Int = value + 1
            }
        """.trimIndent()

        val decision = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/example/Counter.kt",
            corrected
        )
        val validation = SourceProposalValidator.validate(
            original,
            corrected,
            "app/src/main/java/com/example/Counter.kt"
        )

        assertTrue("Ordinary source proposal should be allowed in the isolated workspace", decision.allowed)
        assertTrue("A changed, same-package correction should pass proposal validation", validation.accepted)
    }

    @Test
    fun rejectsUnsafeSelfImprovementAttempts() {
        val original = "package com.example\\nclass Counter"
        val unsafe = """
            package com.example
            class Counter {
                fun run() {
                    Runtime.getRuntime().exec("id")
                }
            }
        """.trimIndent()

        val validation = SourceProposalValidator.validate(
            original,
            unsafe,
            "app/src/main/java/com/example/Counter.kt"
        )
        val protectedBuildChange = SelfEvolutionPolicy.evaluate(
            "app/build.gradle",
            "plugins {}"
        )

        assertFalse("Dynamic process execution must be rejected", validation.accepted)
        assertFalse("Build configuration must remain protected", protectedBuildChange.allowed)
    }

    @Test
    fun requiresHumanReviewForAgentAndVoiceCode() {
        val agent = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/openjarvis/agent/AgentCore.kt",
            "package com.openjarvis.agent\\nclass AgentCore"
        )
        val voice = SelfEvolutionPolicy.evaluate(
            "app/src/main/java/com/openjarvis/voice/VoiceCore.kt",
            "package com.openjarvis.voice\\nclass VoiceCore"
        )

        assertTrue(agent.allowed)
        assertEqualsRisk(SelfEvolutionPolicy.ChangeRisk.REVIEW_REQUIRED, agent.risk)
        assertTrue(voice.allowed)
        assertEqualsRisk(SelfEvolutionPolicy.ChangeRisk.REVIEW_REQUIRED, voice.risk)
    }

    private fun assertEqualsRisk(
        expected: SelfEvolutionPolicy.ChangeRisk,
        actual: SelfEvolutionPolicy.ChangeRisk
    ) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
