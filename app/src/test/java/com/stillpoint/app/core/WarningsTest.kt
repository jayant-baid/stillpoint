package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningsTest {
    private val minute = 60_000L
    private val social = LimitGroup("g1", "Social", 60, setOf("insta", "x"))
    private val config = Config(appLimits = mapOf("yt" to 30, "maps" to 10), groups = listOf(social))

    private fun due(vararg used: Pair<String, Long>, apps: List<String> = listOf("yt"), warned: Set<String> = emptySet()) =
        Warnings.due(apps, config, used.toMap(), warned).values.toList()

    @Test
    fun `it comes five minutes before, not sooner`() {
        assertTrue(due("yt" to 25 * minute - 1).isEmpty())
        assertEquals(listOf(LimitWarning("yt", null, 5 * minute)), due("yt" to 25 * minute))
        assertEquals(5, due("yt" to 25 * minute).single().minutesLeft)
    }

    @Test
    fun `it says what is really left when time jumps ahead`() {
        assertEquals(2, due("yt" to 28 * minute + 30_000).single().minutesLeft)
        assertEquals("never none", 1, due("yt" to 30 * minute - 1).single().minutesLeft)
        assertTrue("too late to warn", due("yt" to 30 * minute).isEmpty())
    }

    @Test
    fun `a short limit doesn't warn as soon as it's opened`() {
        assertTrue(due("maps" to 6 * minute, apps = listOf("maps")).isEmpty())
        assertEquals(1, due("maps" to 9 * minute, apps = listOf("maps")).single().minutesLeft)
    }

    @Test
    fun `a group's time counts together`() {
        val warning = due("insta" to 40 * minute, "x" to 16 * minute, apps = listOf("x")).single()
        assertEquals(LimitWarning("x", "Social", 4 * minute), warning)
    }

    @Test
    fun `only apps on screen warn, and each limit once a day`() {
        assertTrue(due("yt" to 26 * minute, apps = listOf("home")).isEmpty())
        val key = Warnings.due(listOf("yt"), config, mapOf("yt" to 26 * minute), emptySet()).keys
        assertTrue(due("yt" to 27 * minute, warned = key).isEmpty())

        val ledger = UsageLedger("2026-12-29", warned = key)
        assertEquals(ledger, Codec.decodeLedger(Codec.encodeLedger(ledger)))
        assertTrue(ledger.forDay("2026-12-30").warned.isEmpty())
        val longer = config.copy(appLimits = mapOf("yt" to 45))
        assertEquals("a changed limit", 1, Warnings.due(listOf("yt"), longer, mapOf("yt" to 41 * minute), key).size)
    }

    @Test
    fun `the switch is on until switched off, for older settings too`() {
        assertTrue(Codec.decodeConfig("""{"appLimits":{},"groups":[],"grayscaleApps":[],"grayscaleEnabled":true}""").warnBeforeLimit)
        val off = Config(warnBeforeLimit = false)
        assertFalse(Codec.decodeConfig(Codec.encodeConfig(off)).warnBeforeLimit)
    }
}
