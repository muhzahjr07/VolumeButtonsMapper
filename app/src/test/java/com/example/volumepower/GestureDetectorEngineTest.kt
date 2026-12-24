package risk.tech.volumebuttons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureDetectorEngineTest {

    private class FakeScheduler : GestureDetectorEngine.TimerScheduler {
        var nowMs = 0L
        private val tasks = mutableMapOf<String, Pair<Long, () -> Unit>>()

        override fun postDelayed(tag: String, delayMs: Long, action: () -> Unit) {
            tasks[tag] = (nowMs + delayMs) to action
        }

        override fun cancel(tag: String) {
            tasks.remove(tag)
        }

        fun advanceBy(ms: Long) {
            val target = nowMs + ms
            while (true) {
                val next = tasks.entries.filter { it.value.first <= target }.minByOrNull { it.value.first } ?: break
                nowMs = next.value.first
                tasks.remove(next.key)
                next.value.second.invoke()
            }
            nowMs = target
        }
    }

    private fun defaultPolicy(
        comboEnabled: Boolean = true,
        upDouble: Boolean = false,
        upTriple: Boolean = false,
        upOffDouble: Boolean = false,
        upRepeatNormal: Boolean = false
    ) = GestureDetectorEngine.KeyPolicy(
        longPressMs = 500L,
        multiTapWindowMs = 300L,
        comboEnabled = comboEnabled,
        upDoubleEnabled = upDouble,
        upTripleEnabled = upTriple,
        upOffDoubleEnabled = upOffDouble,
        upLongIsRepeatNormal = upRepeatNormal,
        downDoubleEnabled = false,
        downTripleEnabled = false,
        downOffDoubleEnabled = false,
        downLongIsRepeatNormal = false
    )

    @Test
    fun singlePressFiresImmediatelyWhenMultiTapDisabled() {
        val scheduler = FakeScheduler()
        val fired = mutableListOf<TriggerKey>()
        val engine = GestureDetectorEngine(scheduler, { t, _ -> fired.add(t) }, {})
        val policy = defaultPolicy()

        engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
        scheduler.advanceBy(100)
        engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)

        assertEquals(listOf(TriggerKey.UP_SINGLE), fired)
    }

    @Test
    fun doubleAndTriplePressWorkAccurately() {
        val scheduler = FakeScheduler()
        val fired = mutableListOf<TriggerKey>()
        val engine = GestureDetectorEngine(scheduler, { t, _ -> fired.add(t) }, {})
        val policy = defaultPolicy(upDouble = true, upTriple = true)

        // Triple tap
        repeat(3) {
            engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
            scheduler.advanceBy(40)
            engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)
            scheduler.advanceBy(60)
        }
        assertEquals(listOf(TriggerKey.UP_TRIPLE), fired)

        // Double tap
        fired.clear()
        repeat(2) {
            engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
            scheduler.advanceBy(40)
            engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)
            scheduler.advanceBy(60)
        }
        scheduler.advanceBy(350)
        assertEquals(listOf(TriggerKey.UP_DOUBLE), fired)
    }

    @Test
    fun screenOffSupportsLongAndDoublePress() {
        val scheduler = FakeScheduler()
        val fired = mutableListOf<TriggerKey>()
        val engine = GestureDetectorEngine(scheduler, { t, _ -> fired.add(t) }, {})
        val policy = defaultPolicy(upOffDouble = true)

        // Screen off long press
        engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, false, policy)
        scheduler.advanceBy(550)
        engine.onKeyUp(GestureDetectorEngine.KEY_UP, false, policy)
        assertEquals(listOf(TriggerKey.UP_OFF_LONG), fired)

        // Screen off double press
        fired.clear()
        repeat(2) {
            engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, false, policy)
            scheduler.advanceBy(50)
            engine.onKeyUp(GestureDetectorEngine.KEY_UP, false, policy)
            scheduler.advanceBy(50)
        }
        assertEquals(listOf(TriggerKey.UP_OFF_DOUBLE), fired)
    }

    @Test
    fun simultaneousComboDetectsTapAndLongHold() {
        val scheduler = FakeScheduler()
        val fired = mutableListOf<TriggerKey>()
        val engine = GestureDetectorEngine(scheduler, { t, _ -> fired.add(t) }, {})
        val policy = defaultPolicy(comboEnabled = true)

        // Combo tap
        engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
        scheduler.advanceBy(30)
        engine.onKeyDown(GestureDetectorEngine.KEY_DOWN, 0, true, policy)
        scheduler.advanceBy(80)
        engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)
        engine.onKeyUp(GestureDetectorEngine.KEY_DOWN, true, policy)
        assertEquals(listOf(TriggerKey.COMBO_BOTH_PRESS), fired)

        // Combo long press
        fired.clear()
        engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
        engine.onKeyDown(GestureDetectorEngine.KEY_DOWN, 0, true, policy)
        scheduler.advanceBy(550)
        engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)
        engine.onKeyUp(GestureDetectorEngine.KEY_DOWN, true, policy)
        assertEquals(listOf(TriggerKey.COMBO_BOTH_LONG), fired)
    }

    @Test
    fun holdToRepeatFiresNormalVolumeSteps() {
        val scheduler = FakeScheduler()
        val repeats = mutableListOf<Int>()
        val engine = GestureDetectorEngine(scheduler, { _, _ -> }, { repeats.add(it) })
        val policy = defaultPolicy(upRepeatNormal = true)

        engine.onKeyDown(GestureDetectorEngine.KEY_UP, 0, true, policy)
        scheduler.advanceBy(600)
        engine.onKeyUp(GestureDetectorEngine.KEY_UP, true, policy)

        assertTrue("Expected multiple volume repeat steps, got ${repeats.size}", repeats.size >= 3)
    }

    @Test
    fun perAppProfileAndConditionalMediaResolveInPriorityOrder() {
        val doomProfile = ButtonProfile(
            id = "p1",
            name = "TikTok Scroll",
            bindings = mapOf(TriggerKey.DOWN_SINGLE.prefKey to "doomscroll_up"),
            targetPackages = setOf("com.zhiliaoapp.musically")
        )
        val config = MapperConfig(
            mediaConditionalEnabled = true,
            globalBindings = mapOf(
                TriggerKey.DOWN_SINGLE.prefKey to "normal",
                TriggerKey.UP_LONG.prefKey to "flashlight"
            ),
            profiles = listOf(doomProfile)
        )

        val (pName, action) = ConfigRepository.resolveAction(
            config, TriggerKey.DOWN_SINGLE, "com.zhiliaoapp.musically", isMediaPlaying = false
        )
        assertEquals("TikTok Scroll", pName)
        assertEquals("doomscroll_up", action)

        val (mediaProfile, mediaAction) = ConfigRepository.resolveAction(
            config, TriggerKey.UP_LONG, "com.android.launcher", isMediaPlaying = true
        )
        assertEquals("Media Active", mediaProfile)
        assertEquals("media_next", mediaAction)
    }

    @Test
    fun profilesAndMacrosRoundTripSerialization() {
        val profiles = listOf(
            ButtonProfile("id1", "Work", "💼", mapOf("up_long" to "dnd"), setOf("com.slack"))
        )
        val parsedProfiles = ConfigRepository.parseProfiles(ConfigRepository.serializeProfiles(profiles))
        assertEquals(profiles, parsedProfiles)

        val macros = listOf(
            MacroAction("m1", "Sleep", listOf(MacroStep("dnd", 0L), MacroStep("lock", 300L)))
        )
        val parsedMacros = ConfigRepository.parseMacros(ConfigRepository.serializeMacros(macros))
        assertEquals(macros, parsedMacros)
    }
}
