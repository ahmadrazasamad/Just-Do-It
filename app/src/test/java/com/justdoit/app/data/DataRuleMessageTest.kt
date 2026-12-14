package com.justdoit.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataRuleMessageTest {

    @Test
    fun everyRuleHasAPlainSentence() {
        for (rule in DataRule.entries) {
            val text = rule.userMessage()
            assertTrue("$rule has no message", text.isNotBlank())
            // No raw enum names such as "LIST_IN_TRASH" or "list in trash" in what the user reads.
            assertFalse("$rule shows its code name: $text", text.contains('_'))
            assertFalse("$rule shows its code name: $text", text.contains(rule.name.lowercase().replace('_', ' ')))
        }
    }

    @Test
    fun limitsMatchTheTextRules() {
        assertTrue(DataRule.TITLE_TOO_LONG.userMessage().contains("${TextRules.TITLE_MAX}"))
        assertTrue(DataRule.NOTE_TOO_LONG.userMessage().contains("${TextRules.NOTE_MAX}"))
        assertTrue(DataRule.LIST_NAME_TOO_LONG.userMessage().contains("${TextRules.LIST_NAME_MAX}"))
    }
}
