package risk.tech.volumebuttons

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ActionSelectionFragment : Fragment() {
    private var prefKey: String = ""
    private var prefTitle: String = ""
    private var resultKey: String = ""
    private var currentActionId: String = ""
    private var excludeMacros: Boolean = false

    companion object {
        fun newInstance(
            prefKey: String,
            prefTitle: String,
            currentValue: String? = null,
            resultKey: String = "",
            excludeMacros: Boolean = false
        ): ActionSelectionFragment {
            return ActionSelectionFragment().apply {
                arguments = Bundle().apply {
                    putString("PREF_KEY", prefKey)
                    putString("PREF_TITLE", prefTitle)
                    putString("CURRENT_VAL", currentValue)
                    putString("RESULT_KEY", resultKey)
                    putBoolean("EXCLUDE_MACROS", excludeMacros)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefKey = arguments?.getString("PREF_KEY") ?: ""
        prefTitle = arguments?.getString("PREF_TITLE") ?: "Select Action"
        resultKey = arguments?.getString("RESULT_KEY") ?: ""
        excludeMacros = arguments?.getBoolean("EXCLUDE_MACROS", false) ?: false
        currentActionId = arguments?.getString("CURRENT_VAL") ?: run {
            if (prefKey.isNotEmpty()) {
                val defaultVal = TriggerKey.fromPrefKey(prefKey)?.defaultAction ?: "normal"
                PreferenceManager.getDefaultSharedPreferences(requireContext()).getString(prefKey, defaultVal) ?: defaultVal
            } else ""
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_action_selection, container, false)
        view.findViewById<TextView>(R.id.text_title).text = prefTitle

        val searchInput = view.findViewById<EditText>(R.id.edit_search_action)
        val containerActions = view.findViewById<LinearLayout>(R.id.container_actions)

        fun renderActions(query: String) {
            containerActions.removeAllViews()
            val q = query.trim().lowercase()
            val config = ConfigRepository.loadConfig(requireContext())

            // Custom Macro Section
            if (!excludeMacros && config.macros.isNotEmpty()) {
                val matchingMacros = config.macros.filter {
                    q.isEmpty() || it.name.lowercase().contains(q) || "macro".contains(q)
                }
                if (matchingMacros.isNotEmpty()) {
                    addHeader(containerActions, "⚡ Your Macros")
                    for (macro in matchingMacros) {
                        val id = "macro:${macro.id}"
                        addActionCard(
                            inflater,
                            containerActions,
                            title = "⚡ ${macro.name}",
                            subtitle = "${macro.steps.size} steps",
                            isSelected = currentActionId == id
                        ) { selectAction(id) }
                    }
                }
            }

            // Built-in Actions by Category
            val filtered = ActionCatalog.allActions.filter { meta ->
                q.isEmpty() ||
                    meta.title.lowercase().contains(q) ||
                    meta.description.lowercase().contains(q) ||
                    meta.category.lowercase().contains(q)
            }
            val grouped = filtered.groupBy { it.category }
            for ((category, list) in grouped) {
                addHeader(containerActions, category)
                for (meta in list) {
                    addActionCard(
                        inflater,
                        containerActions,
                        title = "${meta.emoji} ${meta.title}",
                        subtitle = meta.description,
                        isSelected = currentActionId == meta.id
                    ) { selectAction(meta.id) }
                }
            }

            // Special Pickers
            if (q.isEmpty() || "custom app launch".contains(q)) {
                addHeader(containerActions, "Custom Shortcuts")
                addActionCard(
                    inflater,
                    containerActions,
                    title = "📱 Launch Any Installed App...",
                    subtitle = if (currentActionId.startsWith("app:")) ActionCatalog.formatActionLabel(requireContext(), currentActionId) else "Pick any app on your device",
                    isSelected = currentActionId.startsWith("app:")
                ) { showCustomAppPicker() }

                addActionCard(
                    inflater,
                    containerActions,
                    title = "🔗 Open Custom URL / Deep Link...",
                    subtitle = if (currentActionId.startsWith("url:")) currentActionId.substring(4) else "Launch any website or app URI",
                    isSelected = currentActionId.startsWith("url:")
                ) { showCustomUrlDialog() }
            }
        }

        renderActions("")

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderActions(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        return view
    }

    private fun selectAction(actionId: String) {
        if (resultKey.isNotEmpty()) {
            parentFragmentManager.setFragmentResult(
                resultKey,
                bundleOf("ACTION_ID" to actionId, "PREF_KEY" to prefKey)
            )
        } else if (prefKey.isNotEmpty()) {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .edit().putString(prefKey, actionId).apply()
        }
        parentFragmentManager.popBackStack()
    }

    private fun addHeader(container: LinearLayout, title: String) {
        val titleView = TextView(requireContext()).apply {
            text = title
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(requireContext(), R.color.colorAccent))
            setPadding(16, 22, 16, 8)
            isAllCaps = true
        }
        container.addView(titleView)
    }

    private fun addActionCard(
        inflater: LayoutInflater,
        container: LinearLayout,
        title: String,
        subtitle: String,
        isSelected: Boolean,
        onClick: () -> Unit
    ) {
        val card = inflater.inflate(R.layout.item_action_card, container, false) as MaterialCardView
        card.findViewById<TextView>(R.id.text_action_name).text = if (isSelected) "$title  ✓" else title
        card.findViewById<TextView>(R.id.text_action_desc).text = subtitle
        if (isSelected) {
            card.strokeColor = Color.parseColor("#00E676")
            card.strokeWidth = 5
            card.setCardBackgroundColor(Color.parseColor("#3D00E676"))
        } else {
            card.strokeColor = Color.parseColor("#80FFFFFF")
            card.strokeWidth = 2
            card.setCardBackgroundColor(Color.parseColor("#26FFFFFF"))
        }
        card.setOnClickListener { onClick() }
        container.addView(card)
    }

    private fun showCustomUrlDialog() {
        val input = EditText(requireContext()).apply {
            hint = "https://example.com or myapp://action"
            setText(if (currentActionId.startsWith("url:")) currentActionId.substring(4) else "")
            setPadding(48, 32, 48, 32)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Custom URL / Deep Link")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isNotEmpty()) {
                    selectAction("url:$url")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCustomAppPicker() {
        val pm = requireContext().packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val appsList = pm.queryIntentActivities(intent, 0).sortedBy { it.loadLabel(pm).toString().lowercase() }

        val adapter = object : ArrayAdapter<android.content.pm.ResolveInfo>(
            requireContext(),
            android.R.layout.select_dialog_item,
            android.R.id.text1,
            appsList
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val textView = view.findViewById<TextView>(android.R.id.text1)
                val appInfo = getItem(position)
                textView.text = appInfo?.loadLabel(pm)
                textView.setTextColor(Color.BLACK)
                val icon = appInfo?.loadIcon(pm)
                if (icon != null) {
                    val size = (32 * context.resources.displayMetrics.density).toInt()
                    icon.setBounds(0, 0, size, size)
                    textView.setCompoundDrawables(icon, null, null, null)
                    textView.compoundDrawablePadding = (16 * context.resources.displayMetrics.density).toInt()
                }
                return view
            }
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Select App")
            .setAdapter(adapter) { _, which ->
                val pkg = appsList[which].activityInfo.packageName
                selectAction("app:$pkg")
            }
            .show()
    }
}
