package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitEngineTest {
    private val minute = 60_000L
    private val social = LimitGroup("g1", "Social", 30, setOf("insta", "x", "reddit"))

    @Test
    fun `app under its own limit is allowed`() {
        val config = Config(appLimits = mapOf("insta" to 10))
        assertNull(LimitEngine.decide("insta", config, mapOf("insta" to 9 * minute), nowMs = 0).block)
    }

    @Test
    fun `app is blocked exactly when its limit is reached`() {
        val config = Config(appLimits = mapOf("insta" to 10))
        assertEquals(
            BlockReason.AppLimit(10),
            LimitEngine.decide("insta", config, mapOf("insta" to 10 * minute), nowMs = 0).block,
        )
    }

    @Test
    fun `group time is combined across its apps`() {
        val config = Config(groups = listOf(social))
        val usage = mapOf("insta" to 10 * minute, "x" to 10 * minute, "reddit" to 10 * minute)
        assertEquals(30 * minute, LimitEngine.groupUsageMs(social, usage))
        assertEquals(BlockReason.GroupLimit("Social", 30), LimitEngine.decide("insta", config, usage, nowMs = 0).block)
    }

    @Test
    fun `used up group blocks an app that was not used today`() {
        val config = Config(groups = listOf(social))
        val usage = mapOf("insta" to 30 * minute)
        assertEquals(BlockReason.GroupLimit("Social", 30), LimitEngine.decide("reddit", config, usage, nowMs = 0).block)
    }

    @Test
    fun `used up group does not affect apps outside it`() {
        val config = Config(groups = listOf(social))
        assertNull(LimitEngine.decide("maps", config, mapOf("insta" to 30 * minute, "maps" to 99 * minute), nowMs = 0).block)
    }

    @Test
    fun `usage outside the group does not count towards it`() {
        val config = Config(groups = listOf(social))
        assertNull(LimitEngine.decide("insta", config, mapOf("maps" to 99 * minute), nowMs = 0).block)
    }

    @Test
    fun `the tighter of app and group limits wins`() {
        val config = Config(appLimits = mapOf("insta" to 60), groups = listOf(social))
        val usage = mapOf("insta" to 30 * minute)
        assertEquals(BlockReason.GroupLimit("Social", 30), LimitEngine.decide("insta", config, usage, nowMs = 0).block)
    }

    @Test
    fun `grayscale applies only to listed apps`() {
        val config = Config(grayscaleApps = setOf("insta"))
        assertTrue(LimitEngine.decide("insta", config, emptyMap(), nowMs = 0).grayscale)
        assertFalse(LimitEngine.decide("maps", config, emptyMap(), nowMs = 0).grayscale)
    }

    @Test
    fun `master switch pauses grayscale`() {
        val config = Config(grayscaleApps = setOf("insta"), grayscaleEnabled = false)
        assertFalse(LimitEngine.decide("insta", config, emptyMap(), nowMs = 0).grayscale)
    }

    @Test
    fun `exempt apps are never blocked or gray`() {
        val config = Config(appLimits = mapOf("home" to 0), grayscaleApps = setOf("home"))
        val decision = LimitEngine.decide("home", config, mapOf("home" to minute), nowMs = 0, exempt = setOf("home"))
        assertNull(decision.block)
        assertFalse(decision.grayscale)
    }

    @Test
    fun `limits stay flexible unless the lock is on`() {
        val config = Config(appLimits = mapOf("insta" to 10), groups = listOf(social))
        val usage = mapOf("insta" to 60 * minute)
        assertFalse(LimitEngine.isAppLocked("insta", config, usage))
        assertFalse(LimitEngine.isGroupLocked(social, config, usage))
        assertFalse(LimitEngine.anyLocked(config, usage))
    }

    @Test
    fun `lock applies only once a limit has run out`() {
        val config = Config(appLimits = mapOf("insta" to 10), lockExhausted = true)
        assertFalse(LimitEngine.isAppLocked("insta", config, mapOf("insta" to 9 * minute)))
        assertTrue(LimitEngine.isAppLocked("insta", config, mapOf("insta" to 10 * minute)))
    }

    @Test
    fun `lock covers a used up group`() {
        val config = Config(groups = listOf(social), lockExhausted = true)
        val usage = mapOf("insta" to 20 * minute, "x" to 10 * minute)
        assertTrue(LimitEngine.isGroupLocked(social, config, usage))
        assertTrue(LimitEngine.anyLocked(config, usage))
    }

    @Test
    fun `with the lock on an app limit can be shortened or added but not raised`() {
        val config = Config(appLimits = mapOf("insta" to 30), lockExhausted = true)
        val usage = mapOf("insta" to 4 * minute)
        assertFalse(LimitEngine.canSetAppLimit("insta", 31, config, usage))
        assertTrue(LimitEngine.canSetAppLimit("insta", 30, config, usage))
        assertTrue(LimitEngine.canSetAppLimit("insta", 5, config, usage))
        assertTrue(LimitEngine.canSetAppLimit("maps", 240, config, usage))
        assertTrue(LimitEngine.canSetAppLimit("insta", 240, config.copy(lockExhausted = false), usage))
        assertFalse(LimitEngine.canSetAppLimit("insta", 5, config, mapOf("insta" to 30 * minute)))
    }

    @Test
    fun `with the lock on a group can gain apps or lose time but not the reverse`() {
        val config = Config(groups = listOf(social), lockExhausted = true)
        fun can(group: LimitGroup) = LimitEngine.canSaveGroup(group, config, emptyMap())
        assertTrue(can(social.copy(name = "Renamed", minutes = 15, packages = social.packages + "yt")))
        assertFalse(can(social.copy(minutes = 31)))
        assertFalse(can(social.copy(packages = social.packages - "x")))
        assertTrue(can(social.copy(id = "", minutes = 240)))
        assertFalse(LimitEngine.canSaveGroup(social, config, mapOf("x" to 30 * minute)))
    }

    @Test
    fun `no foreground app means no block and no gray`() {
        assertEquals(Decision(null, false), LimitEngine.decide(null, Config(), emptyMap(), nowMs = 0))
    }

    @Test
    fun `an app is used up by its own limit or a shared one`() {
        val config = Config(
            appLimits = mapOf("a" to 1),
            groups = listOf(LimitGroup("g", "G", 2, setOf("b", "c"))),
        )
        val usage = mapOf("a" to 60_000L, "b" to 120_000L)
        assertTrue(LimitEngine.isUsedUp("a", config, usage))
        assertTrue(LimitEngine.isUsedUp("c", config, usage))
        assertFalse(LimitEngine.isUsedUp("a", config, mapOf("a" to 59_999L)))
        assertFalse(LimitEngine.isUsedUp("d", config, usage))
    }

    @Test
    fun `loosening a limit that has run out takes a puzzle`() {
        val config = Config(appLimits = mapOf("yt" to 30), groups = listOf(social))
        val used = mapOf("yt" to 30 * minute, "x" to 30 * minute)
        assertTrue(LimitEngine.loosensSpent("yt", null, config, used))
        assertTrue(LimitEngine.loosensSpent("yt", 45, config, used))
        assertFalse("stricter", LimitEngine.loosensSpent("yt", 15, config, used))
        assertTrue("no way round the warning", LimitEngine.loosensSpent("yt", 60, config, mapOf("yt" to 25 * minute)))
        assertFalse("time left", LimitEngine.loosensSpent("yt", null, config, mapOf("yt" to 23 * minute)))
        val long = Config(appLimits = mapOf("yt" to 120))
        assertTrue("the last fifth", LimitEngine.loosensSpent("yt", null, long, mapOf("yt" to 96 * minute)))
        assertFalse("no limit yet", LimitEngine.loosensSpent("maps", 30, config, used))

        assertTrue(LimitEngine.loosensSpentGroup("g1", null, config, used))
        assertTrue(LimitEngine.loosensSpentGroup("g1", social.copy(minutes = 60), config, used))
        assertTrue(LimitEngine.loosensSpentGroup("g1", social.copy(packages = setOf("x")), config, used))
        assertFalse(LimitEngine.loosensSpentGroup("g1", social.copy(packages = social.packages + "yt"), config, used))
        assertFalse("a new group", LimitEngine.loosensSpentGroup("", social, config, used))

        assertTrue(LimitEngine.anySpent(config, used))
        assertFalse(LimitEngine.anySpent(config, emptyMap()))
    }
}
