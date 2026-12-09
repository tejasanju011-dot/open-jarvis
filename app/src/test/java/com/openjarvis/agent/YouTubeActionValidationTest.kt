package com.openjarvis.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeActionValidationTest {
    @Test fun acceptsSearchSubmissionAndFirstResultActions() {
        val result = LLMResponseValidator.validate(
            """[{"action":"press_enter"},{"action":"tap_first_result"}]"""
        )
        assertTrue(result.isValid)
        assertTrue(result.actions.map { it.action }.containsAll(
            listOf(Action.PRESS_ENTER, Action.TAP_FIRST_RESULT)
        ))
    }

    @Test fun parserPreservesYouTubeActionSequence() {
        val actions = ActionJsonParser.parse(
            """[{"action":"type","value":"Paro"},{"action":"press_enter"},{"action":"tap_first_result"}]"""
        )
        assertTrue(actions != null)
        assertTrue(actions!!.map { it.action } == listOf(
            Action.TYPE, Action.PRESS_ENTER, Action.TAP_FIRST_RESULT
        ))
    }
}
