package com.justdoit.app.ui.common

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
}
