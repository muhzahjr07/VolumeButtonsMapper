package risk.tech.volumebuttons

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

class CombosAndTimingFragment : BaseVolFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_combos_timing, rootKey)
        setupActionPreference(TriggerKey.COMBO_BOTH_PRESS.prefKey)
        setupActionPreference(TriggerKey.COMBO_BOTH_LONG.prefKey)

        updateSeekBarSummary("timing_long_press_ms") { "${it} ms (Hold threshold)" }
        updateSeekBarSummary("timing_double_tap_ms") { "${it} ms (Multi-tap window)" }
        updateSeekBarSummary("torch_strength_percent") { "${it}% (Android 13+ devices)" }
        updateSeekBarSummary("torch_auto_off_min") { if (it == 0) "Disabled" else "Auto-off after ${it} min" }
        updateSeekBarSummary("doomscroll_duration_ms") { "${it} ms swipe speed" }
        updateSeekBarSummary("doomscroll_distance_pct") { "${it}% of screen height" }
    }

    private fun updateSeekBarSummary(key: String, formatter: (Int) -> String) {
        val pref = findPreference<SeekBarPreference>(key) ?: return
        pref.summary = formatter(pref.value)
        pref.setOnPreferenceChangeListener { p, newValue ->
            val v = (newValue as? Int) ?: return@setOnPreferenceChangeListener true
            p.summary = formatter(v)
            true
        }
    }
}

class ProfilesAndRulesFragment : Fragment() {
    private lateinit var contentContainer: LinearLayout
    private var editingProfileId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener("PROFILE_BINDING_RESULT", this) { _, bundle ->
            val actionId = bundle.getString("ACTION_ID") ?: return@setFragmentResultListener
            val triggerKey = bundle.getString("PREF_KEY") ?: return@setFragmentResultListener
            val targetId = editingProfileId ?: return@setFragmentResultListener
            val config = ConfigRepository.loadConfig(requireContext())
            val updated = config.profiles.map { p ->
                if (p.id == targetId) {
                    val map = p.bindings.toMutableMap()
                    map[triggerKey] = actionId
                    p.copy(bindings = map)
                } else p
            }
            ConfigRepository.saveProfiles(requireContext(), updated)
            render()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val scroll = ScrollView(requireContext()).apply { isFillViewport = true }
        contentContainer = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 48)
        }
        scroll.addView(contentContainer)
        render()
        return scroll
    }

    private fun render() {
        if (!::contentContainer.isInitialized) return
        contentContainer.removeAllViews()
        val ctx = requireContext()
        val config = ConfigRepository.loadConfig(ctx)

        contentContainer.addView(sectionTitle("Active Button Profile"))
        contentContainer.addView(sectionSubtext("Switch manual profiles anytime, or bind a profile to specific apps so it activates automatically when you open them."))

        // Default Profile Card
        val isDefaultActive = config.activeProfileId == MapperConfig.DEFAULT_PROFILE_ID
        contentContainer.addView(
            glassCard(highlighted = isDefaultActive) {
                addView(rowHeader("🎛️ Default Profile", if (isDefaultActive) "ACTIVE ✓" else "Tap to Activate"))
                addView(smallText("Uses your main Volume Up, Volume Down, and Combo settings."))
                setOnClickListener {
                    ConfigRepository.setActiveProfileId(ctx, MapperConfig.DEFAULT_PROFILE_ID)
                    render()
                }
            }
        )

        // Custom / Per-App Profiles
        for (profile in config.profiles) {
            val isActive = config.activeProfileId == profile.id
            val isPerApp = profile.targetPackages.isNotEmpty()
            contentContainer.addView(
                glassCard(highlighted = isActive) {
                    val badge = when {
                        isPerApp -> "AUTO (${profile.targetPackages.size} app${if (profile.targetPackages.size == 1) "" else "s"})"
                        isActive -> "ACTIVE ✓"
                        else -> "Tap to Activate"
                    }
                    addView(rowHeader("${profile.emoji} ${profile.name}", badge))

                    val summaryLines = if (profile.bindings.isEmpty()) {
                        "No overrides set yet — tap Edit Triggers below."
                    } else {
                        profile.bindings.entries.joinToString("\n") { (k, v) ->
                            val tLabel = TriggerKey.fromPrefKey(k)?.label ?: k
                            "• $tLabel → ${ActionCatalog.formatActionLabel(ctx, v, config.macros)}"
                        }
                    }
                    addView(smallText(summaryLines))

                    if (isPerApp) {
                        val pm = ctx.packageManager
                        val names = profile.targetPackages.map { pkg ->
                            try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
                        }
                        addView(smallText("Auto-activates in: ${names.joinToString(", ")}", Color.parseColor("#80CBC4")))
                    }

                    val actionsRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, 16, 0, 0)
                    }
                    actionsRow.addView(compactBtn("Edit Triggers") { showProfileTriggerPicker(profile) })
                    actionsRow.addView(compactBtn("Bind Apps") { showAppMultiPicker(profile.targetPackages) { chosen ->
                        val updated = config.profiles.map { if (it.id == profile.id) it.copy(targetPackages = chosen) else it }
                        ConfigRepository.saveProfiles(ctx, updated)
                        render()
                    } })
                    actionsRow.addView(compactBtn("Delete", Color.parseColor("#FF5252")) {
                        val updated = config.profiles.filter { it.id != profile.id }
                        ConfigRepository.saveProfiles(ctx, updated)
                        if (config.activeProfileId == profile.id) {
                            ConfigRepository.setActiveProfileId(ctx, MapperConfig.DEFAULT_PROFILE_ID)
                        }
                        render()
                    })
                    addView(actionsRow)

                    if (!isPerApp) {
                        setOnClickListener {
                            ConfigRepository.setActiveProfileId(ctx, profile.id)
                            render()
                        }
                    }
                }
            )
        }

        // Add New Profile / Presets buttons
        val addRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 24)
        }
        addRow.addView(primaryBtn("+ New Custom Profile") { showCreateProfileDialog() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 12 })
        addRow.addView(primaryBtn("✨ Load Presets") { showStarterPresetsDialog() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        contentContainer.addView(addRow)

        // Excluded Apps (Blacklist)
        contentContainer.addView(sectionTitle("Excluded Apps (Blacklist)"))
        contentContainer.addView(sectionSubtext("Volume buttons behave completely normally inside excluded apps (great for games, cameras, or media editors)."))

        contentContainer.addView(
            glassCard(highlighted = false) {
                val pm = ctx.packageManager
                val excludedNames = if (config.excludedPackages.isEmpty()) {
                    "No apps excluded yet."
                } else {
                    config.excludedPackages.map { pkg ->
                        try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
                    }.sorted().joinToString(", ")
                }
                addView(rowHeader("🚫 Excluded Apps (${config.excludedPackages.size})", "Manage"))
                addView(smallText(excludedNames))
                setOnClickListener {
                    showAppMultiPicker(config.excludedPackages) { chosen ->
                        ConfigRepository.saveExcludedPackages(ctx, chosen)
                        render()
                    }
                }
            }
        )
    }

    private fun showProfileTriggerPicker(profile: ButtonProfile) {
        val triggers = TriggerKey.entries
        val labels = triggers.map { t ->
            val current = profile.bindings[t.prefKey]
            val suffix = if (current != null) " (${ActionCatalog.formatActionLabel(requireContext(), current)})" else ""
            "${t.label}$suffix"
        }.toTypedArray()

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("${profile.emoji} ${profile.name} — Pick Trigger")
            .setItems(labels) { _, which ->
                val trigger = triggers[which]
                editingProfileId = profile.id
                parentFragmentManager.beginTransaction()
                    .replace(
                        R.id.fragment_container,
                        ActionSelectionFragment.newInstance(
                            prefKey = trigger.prefKey,
                            prefTitle = "${profile.name}: ${trigger.label}",
                            currentValue = profile.bindings[trigger.prefKey] ?: "",
                            resultKey = "PROFILE_BINDING_RESULT"
                        )
                    )
                    .addToBackStack(null)
                    .commit()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCreateProfileDialog() {
        val input = EditText(requireContext()).apply {
            hint = "e.g., Reading Mode, Gaming, Driving"
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Create Button Profile")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val config = ConfigRepository.loadConfig(requireContext())
                    val updated = config.profiles + ButtonProfile(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        emoji = "🧩"
                    )
                    ConfigRepository.saveProfiles(requireContext(), updated)
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showStarterPresetsDialog() {
        val presets = ConfigRepository.getBuiltInStarterProfiles()
        val names = presets.map { "${it.emoji} ${it.name}" }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Add Ready-Made Preset Profile")
            .setItems(names) { _, which ->
                val chosen = presets[which]
                val config = ConfigRepository.loadConfig(requireContext())
                val unique = chosen.copy(id = "${chosen.id}_${System.currentTimeMillis()}")
                ConfigRepository.saveProfiles(requireContext(), config.profiles + unique)
                Toast.makeText(requireContext(), "Added ${chosen.name}!", Toast.LENGTH_SHORT).show()
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAppMultiPicker(currentSelected: Set<String>, onSave: (Set<String>) -> Unit) {
        val pm = requireContext().packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        val labels = apps.map { it.loadLabel(pm).toString() }.toTypedArray()
        val checked = BooleanArray(apps.size) { currentSelected.contains(apps[it].activityInfo.packageName) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Select Apps")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                val selected = mutableSetOf<String>()
                for (i in apps.indices) {
                    if (checked[i]) selected.add(apps[i].activityInfo.packageName)
                }
                onSave(selected)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sectionTitle(text: String) = TextView(requireContext()).apply {
        this.text = text
        textSize = 20f
        setTypeface(null, android.graphics.Typeface.BOLD)
        setTextColor(Color.WHITE)
        setPadding(4, 16, 4, 6)
    }

    private fun sectionSubtext(text: String) = TextView(requireContext()).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.parseColor("#CCFFFFFF"))
        setPadding(4, 0, 4, 18)
    }

    private fun smallText(text: String, color: Int = Color.parseColor("#CCFFFFFF")) = TextView(requireContext()).apply {
        this.text = text
        textSize = 13f
        setTextColor(color)
        setPadding(0, 8, 0, 0)
    }

    private fun rowHeader(title: String, badge: String): LinearLayout {
        val ctx = requireContext()
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(ctx).apply {
                text = title
                textSize = 17f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(ctx).apply {
                text = badge
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.parseColor("#00E676"))
            })
        }
    }

    private fun glassCard(highlighted: Boolean, builder: LinearLayout.() -> Unit): MaterialCardView {
        val ctx = requireContext()
        return MaterialCardView(ctx).apply {
            radius = 48f
            cardElevation = 0f
            setCardBackgroundColor(if (highlighted) Color.parseColor("#3800E676") else Color.parseColor("#26FFFFFF"))
            strokeColor = if (highlighted) Color.parseColor("#00E676") else Color.parseColor("#80FFFFFF")
            strokeWidth = if (highlighted) 5 else 2
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 28
            }
            val inner = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(44, 36, 44, 36)
                builder()
            }
            addView(inner)
        }
    }

    private fun compactBtn(label: String, textColor: Int = Color.WHITE, onClick: () -> Unit) = MaterialButton(requireContext()).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        setTextColor(textColor)
        setBackgroundColor(Color.parseColor("#25FFFFFF"))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = 12
        }
        setOnClickListener { onClick() }
    }

    private fun primaryBtn(label: String, onClick: () -> Unit) = MaterialButton(requireContext()).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.BLACK)
        setBackgroundColor(Color.parseColor("#E0FFFFFF"))
        setOnClickListener { onClick() }
    }
}

class MacrosFragment : Fragment() {
    private lateinit var contentContainer: LinearLayout
    private var editingMacroId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener("MACRO_STEP_RESULT", this) { _, bundle ->
            val actionId = bundle.getString("ACTION_ID") ?: return@setFragmentResultListener
            val targetId = editingMacroId ?: return@setFragmentResultListener
            val config = ConfigRepository.loadConfig(requireContext())
            val updated = config.macros.map { m ->
                if (m.id == targetId) {
                    val delay = if (m.steps.isEmpty()) 0L else 350L
                    m.copy(steps = m.steps + MacroStep(actionId, delay))
                } else m
            }
            ConfigRepository.saveMacros(requireContext(), updated)
            render()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val scroll = ScrollView(requireContext()).apply { isFillViewport = true }
        contentContainer = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 48)
        }
        scroll.addView(contentContainer)
        render()
        return scroll
    }

    private fun render() {
        if (!::contentContainer.isInitialized) return
        contentContainer.removeAllViews()
        val ctx = requireContext()
        val config = ConfigRepository.loadConfig(ctx)

        contentContainer.addView(TextView(ctx).apply {
            text = "⚡ Multi-Action Macros"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(4, 12, 4, 8)
        })
        contentContainer.addView(TextView(ctx).apply {
            text = "Chain multiple actions into a single button press (e.g., DND On → Dim Screen → Lock Screen). Once created, assign any macro from the Action Picker."
            textSize = 13f
            setTextColor(Color.parseColor("#CCFFFFFF"))
            setPadding(4, 0, 4, 24)
        })

        for (macro in config.macros) {
            val card = MaterialCardView(ctx).apply {
                radius = 48f
                cardElevation = 0f
                setCardBackgroundColor(Color.parseColor("#26FFFFFF"))
                strokeColor = Color.parseColor("#80FFFFFF")
                strokeWidth = 2
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 28
                }
            }
            val inner = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(44, 36, 44, 36)
            }
            inner.addView(TextView(ctx).apply {
                text = "⚡ ${macro.name}"
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            val stepsDesc = if (macro.steps.isEmpty()) {
                "No steps yet — add actions below."
            } else {
                macro.steps.mapIndexed { idx, step ->
                    val delayTag = if (step.delayMs > 0) " (+${step.delayMs}ms)" else ""
                    "${idx + 1}. ${ActionCatalog.formatActionLabel(ctx, step.actionId)}$delayTag"
                }.joinToString("\n")
            }
            inner.addView(TextView(ctx).apply {
                text = stepsDesc
                textSize = 13f
                setTextColor(Color.parseColor("#DDFFFFFF"))
                setPadding(0, 10, 0, 14)
            })

            val btnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(MaterialButton(ctx).apply {
                text = "+ Add Step"
                isAllCaps = false
                setTextColor(Color.BLACK)
                setBackgroundColor(Color.parseColor("#E0FFFFFF"))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 12 }
                setOnClickListener {
                    editingMacroId = macro.id
                    parentFragmentManager.beginTransaction()
                        .replace(
                            R.id.fragment_container,
                            ActionSelectionFragment.newInstance(
                                prefKey = "macro_step",
                                prefTitle = "Add Step to ${macro.name}",
                                resultKey = "MACRO_STEP_RESULT",
                                excludeMacros = true
                            )
                        )
                        .addToBackStack(null)
                        .commit()
                }
            })
            if (macro.steps.isNotEmpty()) {
                btnRow.addView(MaterialButton(ctx).apply {
                    text = "Remove Last"
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.parseColor("#30FFFFFF"))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = 12 }
                    setOnClickListener {
                        val updated = config.macros.map { if (it.id == macro.id) it.copy(steps = it.steps.dropLast(1)) else it }
                        ConfigRepository.saveMacros(ctx, updated)
                        render()
                    }
                })
            }
            btnRow.addView(MaterialButton(ctx).apply {
                text = "Delete"
                isAllCaps = false
                setTextColor(Color.parseColor("#FF5252"))
                setBackgroundColor(Color.parseColor("#25FFFFFF"))
                setOnClickListener {
                    val updated = config.macros.filter { it.id != macro.id }
                    ConfigRepository.saveMacros(ctx, updated)
                    render()
                }
            })
            inner.addView(btnRow)
            card.addView(inner)
            contentContainer.addView(card)
        }

        contentContainer.addView(MaterialButton(ctx).apply {
            text = "+ Create New Macro"
            isAllCaps = false
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#E0FFFFFF"))
            setOnClickListener {
                val input = EditText(ctx).apply {
                    hint = "e.g., Night Sleep Mode"
                    setPadding(48, 32, 48, 32)
                }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle("New Macro Name")
                    .setView(input)
                    .setPositiveButton("Create") { _, _ ->
                        val name = input.text.toString().trim()
                        if (name.isNotEmpty()) {
                            val updated = config.macros + MacroAction(UUID.randomUUID().toString(), name, emptyList())
                            ConfigRepository.saveMacros(ctx, updated)
                            render()
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        })
    }
}
