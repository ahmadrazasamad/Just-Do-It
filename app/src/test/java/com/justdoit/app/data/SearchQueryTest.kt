package com.justdoit.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchQueryTest {

    @Test
    fun `every word becomes a quoted prefix`() {
        assertEquals("\"buy*\" \"milk*\"", SearchQuery.toMatch("  buy   milk "))
    }

    @Test
    fun `FTS syntax is taken literally`() {
        assertEquals("\"a-b*\" \"OR*\" \"c*\"", SearchQuery.toMatch("\"a-b\" OR c*"))
    }

    @Test
    fun `nothing searchable gives null`() {
        assertNull(SearchQuery.toMatch(""))
        assertNull(SearchQuery.toMatch("   "))
        assertNull(SearchQuery.toMatch("* \" -"))
    }
}
