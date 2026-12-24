package risk.tech.volumebuttons

/**
 * Pure, deterministic gesture state machine for Volume Up, Volume Down,
 * Simultaneous Combo (Up + Down), Single / Double / Triple / Long Press
 * (both Screen ON and Screen OFF), and smooth hold-to-repeat normal volume.
 */
class GestureDetectorEngine(
    private val scheduler: TimerScheduler,
    private val onTrigger: (trigger: TriggerKey, keyCode: Int) -> Unit,
    private val onVolumeRepeatStep: (keyCode: Int) -> Unit
) {
    interface TimerScheduler {
        fun postDelayed(tag: String, delayMs: Long, action: () -> Unit)
        fun cancel(tag: String)
    }

    data class KeyPolicy(
        val longPressMs: Long,
        val multiTapWindowMs: Long,
        val comboEnabled: Boolean,
        val upDoubleEnabled: Boolean,
        val upTripleEnabled: Boolean,
        val upOffDoubleEnabled: Boolean,
        val upLongIsRepeatNormal: Boolean,
        val downDoubleEnabled: Boolean,
        val downTripleEnabled: Boolean,
        val downOffDoubleEnabled: Boolean,
        val downLongIsRepeatNormal: Boolean
    )

    companion object {
        const val KEY_UP = 24
        const val KEY_DOWN = 25
        private const val REPEAT_INTERVAL_MS = 110L
        private const val TAG_UP_LONG = "up_long"
        private const val TAG_UP_TAP = "up_tap"
        private const val TAG_UP_REPEAT = "up_repeat"
        private const val TAG_DOWN_LONG = "down_long"
        private const val TAG_DOWN_TAP = "down_tap"
        private const val TAG_DOWN_REPEAT = "down_repeat"
        private const val TAG_COMBO_LONG = "combo_long"
    }

    private var isUpDown = false
    private var isDownDown = false
    private var comboActive = false
    private var comboLongFired = false

    private var upTapCount = 0
    private var upLongFired = false
    private var upRepeating = false
    private var upTapScreenOn = true

    private var downTapCount = 0
    private var downLongFired = false
    private var downRepeating = false
    private var downTapScreenOn = true

    fun reset() {
        listOf(
            TAG_UP_LONG, TAG_UP_TAP, TAG_UP_REPEAT,
            TAG_DOWN_LONG, TAG_DOWN_TAP, TAG_DOWN_REPEAT,
            TAG_COMBO_LONG
        ).forEach { scheduler.cancel(it) }
        isUpDown = false
        isDownDown = false
        comboActive = false
        comboLongFired = false
        upTapCount = 0
        upLongFired = false
        upRepeating = false
        downTapCount = 0
        downLongFired = false
        downRepeating = false
    }

    fun onKeyDown(keyCode: Int, repeatCount: Int, isScreenOn: Boolean, policy: KeyPolicy): Boolean {
        if (keyCode != KEY_UP && keyCode != KEY_DOWN) return false
        if (repeatCount > 0) return true // We manage hold/repeat internally

        if (keyCode == KEY_UP) isUpDown = true else isDownDown = true

        // Check simultaneous Volume Up + Volume Down chord
        if (policy.comboEnabled && isUpDown && isDownDown) {
            cancelAllSingleTimers()
            upTapCount = 0
            downTapCount = 0
            comboActive = true
            comboLongFired = false
            scheduler.postDelayed(TAG_COMBO_LONG, policy.longPressMs) {
                comboLongFired = true
                onTrigger(TriggerKey.COMBO_BOTH_LONG, KEY_UP)
            }
            return true
        }

        if (keyCode == KEY_UP) {
            scheduler.cancel(TAG_UP_TAP)
            upLongFired = false
            upRepeating = false
            upTapScreenOn = isScreenOn

            // If double tap is enabled and triple is NOT, second tap fires immediately on DOWN
            val doubleEnabled = if (isScreenOn) policy.upDoubleEnabled else policy.upOffDoubleEnabled
            val tripleEnabled = isScreenOn && policy.upTripleEnabled

            if (upTapCount == 1 && doubleEnabled && !tripleEnabled) {
                upTapCount = 0
                val trigger = if (isScreenOn) TriggerKey.UP_DOUBLE else TriggerKey.UP_OFF_DOUBLE
                onTrigger(trigger, KEY_UP)
                upLongFired = true // Consume upcoming UP
                return true
            }
            if (upTapCount == 2 && tripleEnabled) {
                upTapCount = 0
                onTrigger(TriggerKey.UP_TRIPLE, KEY_UP)
                upLongFired = true // Consume upcoming UP
                return true
            }

            if (isScreenOn && policy.upLongIsRepeatNormal && upTapCount == 0) {
                scheduler.postDelayed(TAG_UP_LONG, 280L) {
                    upRepeating = true
                    upLongFired = true
                    scheduleRepeat(KEY_UP, TAG_UP_REPEAT)
                }
            } else {
                scheduler.postDelayed(TAG_UP_LONG, policy.longPressMs) {
                    upLongFired = true
                    upTapCount = 0
                    val trigger = if (isScreenOn) TriggerKey.UP_LONG else TriggerKey.UP_OFF_LONG
                    onTrigger(trigger, KEY_UP)
                }
            }
            return true
        } else {
            scheduler.cancel(TAG_DOWN_TAP)
            downLongFired = false
            downRepeating = false
            downTapScreenOn = isScreenOn

            val doubleEnabled = if (isScreenOn) policy.downDoubleEnabled else policy.downOffDoubleEnabled
            val tripleEnabled = isScreenOn && policy.downTripleEnabled

            if (downTapCount == 1 && doubleEnabled && !tripleEnabled) {
                downTapCount = 0
                val trigger = if (isScreenOn) TriggerKey.DOWN_DOUBLE else TriggerKey.DOWN_OFF_DOUBLE
                onTrigger(trigger, KEY_DOWN)
                downLongFired = true
                return true
            }
            if (downTapCount == 2 && tripleEnabled) {
                downTapCount = 0
                onTrigger(TriggerKey.DOWN_TRIPLE, KEY_DOWN)
                downLongFired = true
                return true
            }

            if (isScreenOn && policy.downLongIsRepeatNormal && downTapCount == 0) {
                scheduler.postDelayed(TAG_DOWN_LONG, 280L) {
                    downRepeating = true
                    downLongFired = true
                    scheduleRepeat(KEY_DOWN, TAG_DOWN_REPEAT)
                }
            } else {
                scheduler.postDelayed(TAG_DOWN_LONG, policy.longPressMs) {
                    downLongFired = true
                    downTapCount = 0
                    val trigger = if (isScreenOn) TriggerKey.DOWN_LONG else TriggerKey.DOWN_OFF_LONG
                    onTrigger(trigger, KEY_DOWN)
                }
            }
            return true
        }
    }

    fun onKeyUp(keyCode: Int, isScreenOn: Boolean, policy: KeyPolicy): Boolean {
        if (keyCode != KEY_UP && keyCode != KEY_DOWN) return false

        if (keyCode == KEY_UP) isUpDown = false else isDownDown = false

        if (comboActive) {
            scheduler.cancel(TAG_COMBO_LONG)
            if (!comboLongFired) {
                comboLongFired = true
                onTrigger(TriggerKey.COMBO_BOTH_PRESS, keyCode)
            }
            if (!isUpDown && !isDownDown) {
                comboActive = false
                comboLongFired = false
            }
            return true
        }

        if (keyCode == KEY_UP) {
            scheduler.cancel(TAG_UP_LONG)
            scheduler.cancel(TAG_UP_REPEAT)
            if (upLongFired || upRepeating) {
                upLongFired = false
                upRepeating = false
                return true
            }

            val screenState = upTapScreenOn
            val doubleEnabled = if (screenState) policy.upDoubleEnabled else policy.upOffDoubleEnabled
            val tripleEnabled = screenState && policy.upTripleEnabled

            if (!doubleEnabled && !tripleEnabled) {
                upTapCount = 0
                val trigger = if (screenState) TriggerKey.UP_SINGLE else TriggerKey.UP_OFF_SINGLE
                onTrigger(trigger, KEY_UP)
            } else {
                upTapCount++
                scheduler.postDelayed(TAG_UP_TAP, policy.multiTapWindowMs) {
                    val count = upTapCount
                    upTapCount = 0
                    when (count) {
                        1 -> onTrigger(if (screenState) TriggerKey.UP_SINGLE else TriggerKey.UP_OFF_SINGLE, KEY_UP)
                        2 -> onTrigger(if (screenState) TriggerKey.UP_DOUBLE else TriggerKey.UP_OFF_DOUBLE, KEY_UP)
                        else -> onTrigger(if (screenState) TriggerKey.UP_TRIPLE else TriggerKey.UP_OFF_DOUBLE, KEY_UP)
                    }
                }
            }
            return true
        } else {
            scheduler.cancel(TAG_DOWN_LONG)
            scheduler.cancel(TAG_DOWN_REPEAT)
            if (downLongFired || downRepeating) {
                downLongFired = false
                downRepeating = false
                return true
            }

            val screenState = downTapScreenOn
            val doubleEnabled = if (screenState) policy.downDoubleEnabled else policy.downOffDoubleEnabled
            val tripleEnabled = screenState && policy.downTripleEnabled

            if (!doubleEnabled && !tripleEnabled) {
                downTapCount = 0
                val trigger = if (screenState) TriggerKey.DOWN_SINGLE else TriggerKey.DOWN_OFF_SINGLE
                onTrigger(trigger, KEY_DOWN)
            } else {
                downTapCount++
                scheduler.postDelayed(TAG_DOWN_TAP, policy.multiTapWindowMs) {
                    val count = downTapCount
                    downTapCount = 0
                    when (count) {
                        1 -> onTrigger(if (screenState) TriggerKey.DOWN_SINGLE else TriggerKey.DOWN_OFF_SINGLE, KEY_DOWN)
                        2 -> onTrigger(if (screenState) TriggerKey.DOWN_DOUBLE else TriggerKey.DOWN_OFF_DOUBLE, KEY_DOWN)
                        else -> onTrigger(if (screenState) TriggerKey.DOWN_TRIPLE else TriggerKey.DOWN_OFF_DOUBLE, KEY_DOWN)
                    }
                }
            }
            return true
        }
    }

    private fun scheduleRepeat(keyCode: Int, tag: String) {
        val isHeld = if (keyCode == KEY_UP) isUpDown else isDownDown
        if (!isHeld) return
        onVolumeRepeatStep(keyCode)
        scheduler.postDelayed(tag, REPEAT_INTERVAL_MS) {
            scheduleRepeat(keyCode, tag)
        }
    }

    private fun cancelAllSingleTimers() {
        scheduler.cancel(TAG_UP_LONG)
        scheduler.cancel(TAG_UP_TAP)
        scheduler.cancel(TAG_UP_REPEAT)
        scheduler.cancel(TAG_DOWN_LONG)
        scheduler.cancel(TAG_DOWN_TAP)
        scheduler.cancel(TAG_DOWN_REPEAT)
    }
}
