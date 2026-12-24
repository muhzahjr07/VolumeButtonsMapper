package risk.tech.volumebuttons

import java.util.concurrent.CopyOnWriteArrayList

enum class TriggerKey(val prefKey: String, val label: String, val defaultAction: String) {
    UP_SINGLE("up_single", "Vol Up • Single Press", "normal"),
    UP_DOUBLE("up_double", "Vol Up • Double Press", "none"),
    UP_TRIPLE("up_triple", "Vol Up • Triple Press", "none"),
    UP_LONG("up_long", "Vol Up • Long Press", "power"),
    UP_OFF_SINGLE("up_off", "Vol Up (Screen OFF) • Single Press", "none"),
    UP_OFF_DOUBLE("up_off_double", "Vol Up (Screen OFF) • Double Press", "none"),
    UP_OFF_LONG("up_off_long", "Vol Up (Screen OFF) • Long Press", "none"),

    DOWN_SINGLE("down_single", "Vol Down • Single Press", "normal"),
    DOWN_DOUBLE("down_double", "Vol Down • Double Press", "none"),
    DOWN_TRIPLE("down_triple", "Vol Down • Triple Press", "none"),
    DOWN_LONG("down_long", "Vol Down • Long Press", "none"),
    DOWN_OFF_SINGLE("down_off", "Vol Down (Screen OFF) • Single Press", "none"),
    DOWN_OFF_DOUBLE("down_off_double", "Vol Down (Screen OFF) • Double Press", "none"),
    DOWN_OFF_LONG("down_off_long", "Vol Down (Screen OFF) • Long Press", "none"),

    COMBO_BOTH_PRESS("combo_both_press", "Vol Up + Down • Simultaneous Press", "none"),
    COMBO_BOTH_LONG("combo_both_long", "Vol Up + Down • Simultaneous Long Press", "none");

    companion object {
        fun fromPrefKey(key: String): TriggerKey? = entries.firstOrNull { it.prefKey == key }
    }
}

data class MacroStep(
    val actionId: String,
    val delayMs: Long = 0L
)

data class MacroAction(
    val id: String,
    val name: String,
    val steps: List<MacroStep>
)

data class ButtonProfile(
    val id: String,
    val name: String,
    val emoji: String = "🎛️",
    val bindings: Map<String, String> = emptyMap(),
    val targetPackages: Set<String> = emptySet()
)

data class ActionMetadata(
    val id: String,
    val title: String,
    val emoji: String,
    val category: String,
    val description: String
)

data class MapperConfig(
    val masterToggle: Boolean = false,
    val bypassVolumeDialog: Boolean = false,
    val bypassInCall: Boolean = true,
    val bypassCamera: Boolean = true,
    val bypassAlarm: Boolean = true,
    val pocketDetection: Boolean = true,
    val mediaConditionalEnabled: Boolean = false,
    val upDoubleEnable: Boolean = false,
    val upTripleEnable: Boolean = false,
    val upOffDoubleEnable: Boolean = false,
    val downDoubleEnable: Boolean = false,
    val downTripleEnable: Boolean = false,
    val downOffDoubleEnable: Boolean = false,
    val comboEnable: Boolean = false,
    val longPressMs: Long = 500L,
    val multiTapWindowMs: Long = 300L,
    val vibrateEnable: Boolean = false,
    val vibrateIntensity: Int = 50,
    val torchStrengthPercent: Int = 100,
    val torchAutoOffMinutes: Int = 0,
    val doomscrollDurationMs: Long = 250L,
    val doomscrollDistancePercent: Int = 60,
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val globalBindings: Map<String, String> = emptyMap(),
    val excludedPackages: Set<String> = emptySet(),
    val profiles: List<ButtonProfile> = emptyList(),
    val macros: List<MacroAction> = emptyList()
) {
    companion object {
        const val DEFAULT_PROFILE_ID = "default"
    }
}

data class KeyTestEvent(
    val triggerLabel: String,
    val actionLabel: String,
    val profileName: String,
    val bypassedReason: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

object KeyTestEventBus {
    private val listeners = CopyOnWriteArrayList<(KeyTestEvent) -> Unit>()

    fun addListener(listener: (KeyTestEvent) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (KeyTestEvent) -> Unit) {
        listeners.remove(listener)
    }

    fun emit(event: KeyTestEvent) {
        listeners.forEach { it(event) }
    }
}
