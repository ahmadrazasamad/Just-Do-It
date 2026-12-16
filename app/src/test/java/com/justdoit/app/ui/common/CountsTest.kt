package com.justdoit.app.ui.common

import com.justdoit.app.ui.lists.deleteListText
import com.justdoit.app.ui.settings.backupContentsText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class CountsTest {
    @Test
    fun `counts say one or many, with thousands separators`() {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("1 task", countOf(1, "task"))
            assertEquals("0 tasks", countOf(0, "task"))
            assertEquals("2 tasks", countOf(2, "task"))
            assertEquals("12,000 tasks", countOf(12_000, "task"))
            assertEquals("1 deleted task", countOf(1, "deleted task"))
            assertEquals("3 lists", countOf(3, "list"))
            assertEquals("20,000", number(20_000))
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun `several counts name only those that aren't 0, the last one with the noun`() = inUs {
        val counts = { a: Int, c: Int -> countsOf(listOf(a to "active", c to "completed"), "task") }
        assertEquals("2 active and 1 completed task", counts(2, 1))
        assertEquals("1 active and 2 completed tasks", counts(1, 2))
        assertEquals("3 completed tasks", counts(0, 3))
        assertEquals("1 active task", counts(1, 0))
        assertEquals("0 tasks", counts(0, 0))
        assertEquals("1,200 active and 3 completed tasks", counts(1_200, 3))
        assertEquals(
            "1 active, 2 completed and 4 deleted",
            countsOf(listOf(1 to "active", 2 to "completed", 4 to "deleted"), noun = ""),
        )
    }

    @Test
    fun `the Delete list dialog names only the counts that aren't 0`() = inUs {
        val end = " to Trash, together with the list. You can restore them all from Trash with \"Restore list\"."
        assertEquals("Moves 1 task$end", deleteListText(active = 1, completed = 0))
        assertEquals("Moves 5 tasks$end", deleteListText(active = 5, completed = 0))
        assertEquals("Moves 3 completed tasks$end", deleteListText(active = 0, completed = 3))
        assertEquals("Moves 1 completed task$end", deleteListText(active = 0, completed = 1))
        assertEquals("Moves 2 active and 1 completed task$end", deleteListText(active = 2, completed = 1))
        assertEquals("The empty list moves to Trash. You can restore it from Trash.", deleteListText(0, 0))
    }

    @Test
    fun `the import dialog names only the kinds of task the backup has`() = inUs {
        assertEquals("The backup has 2 lists and 5 tasks: 4 active and 1 completed.", backupContentsText(2, 4, 1, 0))
        assertEquals("The backup has 1 list and 3 tasks: 3 deleted.", backupContentsText(1, 0, 0, 3))
        assertEquals("The backup has 1 list and 0 tasks.", backupContentsText(1, 0, 0, 0))
        assertEquals(
            "The backup from today has 6 lists and 7 tasks: 1 active, 2 completed and 4 deleted.",
            backupContentsText(6, 1, 2, 4, from = " from today"),
        )
    }

    private fun inUs(block: () -> Unit) {
        val saved = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try { block() } finally { Locale.setDefault(saved) }
    }
}
