package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.ui.settings.AppearanceSettingsFragment
import io.nekohasekai.sagernet.ui.settings.CoreSettingsFragment
import io.nekohasekai.sagernet.ui.settings.DiagnosticsFragment
import io.nekohasekai.sagernet.ui.settings.DnsAdvancedSettingsFragment
import io.nekohasekai.sagernet.ui.settings.DnsSettingsFragment
import io.nekohasekai.sagernet.ui.settings.GeneralSettingsFragment
import io.nekohasekai.sagernet.ui.settings.InboundSettingsFragment
import io.nekohasekai.sagernet.ui.settings.PresetSettingsFragment
import io.nekohasekai.sagernet.ui.settings.RoutingSettingsFragment
import io.nekohasekai.sagernet.ui.settings.SettingsScreenFragment
import io.nekohasekai.sagernet.ui.settings.SubscriptionSettingsFragment
import io.nekohasekai.sagernet.ui.settings.TestingSettingsFragment
import io.nekohasekai.sagernet.ui.settings.TunSettingsFragment
import io.nekohasekai.sagernet.ui.settings.WarpSettingsFragment
import io.nekohasekai.sagernet.ui.settings.XrayGeoSettingsFragment
import io.nekohasekai.sagernet.widget.applyListInsets

/**
 * Throne Desktop-organized Settings workstation for Renown.
 *
 * Mirrors the exact desktop Settings hierarchy:
 *  - Basic Settings (General, Appearance, Connection, Testing, Subscriptions, Core & Logs, Diagnostics, Backup)
 *  - Routing Settings (Routing, DNS, DNS Advanced, Exit / WARP, Xray Geo)
 *  - Tun Settings
 *  - Preset Settings (Multiplex, TLS Fragment/Tricks/uTLS)
 *  - Integration (Core APIs & All Settings / Reset)
 */
class SettingsFragment : ToolbarFragment(R.layout.layout_settings_desktop),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    companion object {
        const val TAB_BASIC = 0
        const val TAB_ROUTING = 1
        const val TAB_TUN = 2
        const val TAB_PRESETS = 3
        const val TAB_INTEGRATION = 4

        private const val ARG_SCREEN = "screen"
        private const val ARG_SCREEN_TITLE = "screenTitle"
        private const val ARG_DESKTOP_TAB = "desktopTab"
        private const val STATE_PRIMARY = "state_primary"
        private const val STATE_SUB = "state_sub"

        fun forDesktopTab(tabIndex: Int) = SettingsFragment().apply {
            arguments = Bundle().apply { putInt(ARG_DESKTOP_TAB, tabIndex) }
        }

        fun forScreen(fragmentClass: String, title: CharSequence) = SettingsFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_SCREEN, fragmentClass)
                putCharSequence(ARG_SCREEN_TITLE, title)
            }
        }
    }

    private data class SubTabSpec(
        val label: String,
        val fragmentClass: Class<out Fragment>? = null,
        val action: (() -> Unit)? = null,
    )

    private lateinit var primaryTabViews: List<TextView>
    private lateinit var subTabScroll: View
    private lateinit var subTabDivider: View
    private lateinit var subTabContainer: LinearLayout

    private var activePrimary = TAB_BASIC
    private var activeSub = 0

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (childFragmentManager.backStackEntryCount > 0) {
                childFragmentManager.popBackStack()
            }
        }
    }

    private val backStackListener = FragmentManager.OnBackStackChangedListener {
        backCallback.isEnabled = childFragmentManager.backStackEntryCount > 0
    }

    private val listInsets = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
            (f as? PreferenceFragmentCompat)?.listView?.applyListInsets()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.registerFragmentLifecycleCallbacks(listInsets, false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PRIMARY, activePrimary)
        outState.putInt(STATE_SUB, activeSub)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        childFragmentManager.addOnBackStackChangedListener(backStackListener)

        primaryTabViews = listOf(
            view.findViewById(R.id.tab_settings_basic),
            view.findViewById(R.id.tab_settings_routing),
            view.findViewById(R.id.tab_settings_tun),
            view.findViewById(R.id.tab_settings_presets),
            view.findViewById(R.id.tab_settings_integration),
        )
        subTabScroll = view.findViewById(R.id.settings_sub_tabs_scroll)
        subTabDivider = view.findViewById(R.id.settings_sub_divider)
        subTabContainer = view.findViewById(R.id.settings_sub_tabs)

        primaryTabViews.forEachIndexed { idx, tv ->
            tv.setOnClickListener { selectPrimaryTab(idx, subIndex = 0) }
        }

        val initialScreen = arguments?.getString(ARG_SCREEN)
        if (savedInstanceState != null) {
            activePrimary = savedInstanceState.getInt(STATE_PRIMARY, TAB_BASIC)
            activeSub = savedInstanceState.getInt(STATE_SUB, 0)
            renderTabChrome()
        } else if (initialScreen != null) {
            val mapped = mapFragmentToTabs(initialScreen)
            if (mapped != null) {
                selectPrimaryTab(mapped.first, mapped.second)
            } else {
                selectPrimaryTab(TAB_BASIC, 0)
                openScreen(initialScreen, arguments?.getCharSequence(ARG_SCREEN_TITLE), Bundle())
            }
        } else {
            val startTab = arguments?.getInt(ARG_DESKTOP_TAB, TAB_BASIC) ?: TAB_BASIC
            selectPrimaryTab(startTab, 0)
        }
    }

    override fun onDestroyView() {
        childFragmentManager.removeOnBackStackChangedListener(backStackListener)
        super.onDestroyView()
    }

    private fun subTabsFor(primary: Int): List<SubTabSpec> = when (primary) {
        TAB_BASIC -> listOf(
            SubTabSpec("General", GeneralSettingsFragment::class.java),
            SubTabSpec("Appearance", AppearanceSettingsFragment::class.java),
            SubTabSpec("Connection", InboundSettingsFragment::class.java),
            SubTabSpec("Testing", TestingSettingsFragment::class.java),
            SubTabSpec("Subscriptions", SubscriptionSettingsFragment::class.java),
            SubTabSpec("Core & Logs", CoreSettingsFragment::class.java),
            SubTabSpec("Diagnostics", DiagnosticsFragment::class.java),
            SubTabSpec("Backup", BackupFragment::class.java),
        )
        TAB_ROUTING -> listOf(
            SubTabSpec("Routing", RoutingSettingsFragment::class.java),
            SubTabSpec("DNS", DnsSettingsFragment::class.java),
            SubTabSpec("DNS Advanced", DnsAdvancedSettingsFragment::class.java),
            SubTabSpec("Exit / WARP", WarpSettingsFragment::class.java),
            SubTabSpec("Xray Geo", XrayGeoSettingsFragment::class.java),
        )
        TAB_TUN -> listOf(
            SubTabSpec("Tun Settings", TunSettingsFragment::class.java),
        )
        TAB_PRESETS -> listOf(
            SubTabSpec("Multiplex & TLS", PresetSettingsFragment::class.java),
        )
        TAB_INTEGRATION -> listOf(
            SubTabSpec("Core APIs", CoreSettingsFragment::class.java),
            SubTabSpec("All / Reset", SettingsPreferenceFragment::class.java),
        )
        else -> emptyList()
    }

    private fun mapFragmentToTabs(className: String): Pair<Int, Int>? = when (className) {
        GeneralSettingsFragment::class.java.name -> TAB_BASIC to 0
        AppearanceSettingsFragment::class.java.name -> TAB_BASIC to 1
        InboundSettingsFragment::class.java.name -> TAB_BASIC to 2
        TestingSettingsFragment::class.java.name -> TAB_BASIC to 3
        SubscriptionSettingsFragment::class.java.name -> TAB_BASIC to 4
        CoreSettingsFragment::class.java.name -> TAB_BASIC to 5
        DiagnosticsFragment::class.java.name -> TAB_BASIC to 6
        RoutingSettingsFragment::class.java.name -> TAB_ROUTING to 0
        DnsSettingsFragment::class.java.name -> TAB_ROUTING to 1
        DnsAdvancedSettingsFragment::class.java.name -> TAB_ROUTING to 2
        WarpSettingsFragment::class.java.name -> TAB_ROUTING to 3
        XrayGeoSettingsFragment::class.java.name -> TAB_ROUTING to 4
        TunSettingsFragment::class.java.name -> TAB_TUN to 0
        PresetSettingsFragment::class.java.name -> TAB_PRESETS to 0
        else -> null
    }

    private fun selectPrimaryTab(primary: Int, subIndex: Int) {
        activePrimary = primary.coerceIn(0, primaryTabViews.lastIndex)
        val subs = subTabsFor(activePrimary)
        activeSub = subIndex.coerceIn(0, (subs.size - 1).coerceAtLeast(0))
        renderTabChrome()
        loadActiveSubTab()
    }

    private fun renderTabChrome() {
        primaryTabViews.forEachIndexed { idx, tv ->
            tv.setBackgroundResource(
                if (idx == activePrimary) R.drawable.bg_desktop_pill_active else R.drawable.bg_desktop_pill
            )
        }
        val subs = subTabsFor(activePrimary)
        val showSubBar = subs.size > 1
        subTabScroll.isVisible = showSubBar
        subTabDivider.isVisible = showSubBar
        subTabContainer.removeAllViews()
        if (!showSubBar) return

        val ctx = requireContext()
        val padH = dp2px(10)
        val heightPx = dp2px(26)
        val marginEnd = dp2px(4)
        subs.forEachIndexed { idx, spec ->
            val tv = TextView(ctx).apply {
                text = spec.label
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(ctx.getColorAttr(R.attr.throneTextPrimary))
                setBackgroundResource(
                    if (idx == activeSub && spec.fragmentClass != null) {
                        R.drawable.bg_desktop_pill_active
                    } else {
                        R.drawable.bg_desktop_pill
                    }
                )
                setPadding(padH, 0, padH, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    heightPx,
                ).apply { this.marginEnd = marginEnd }
                setOnClickListener {
                    if (spec.action != null) {
                        spec.action.invoke()
                    } else {
                        activeSub = idx
                        renderTabChrome()
                        loadActiveSubTab()
                    }
                }
            }
            subTabContainer.addView(tv)
        }
    }

    private fun loadActiveSubTab() {
        val spec = subTabsFor(activePrimary).getOrNull(activeSub) ?: return
        val cls = spec.fragmentClass ?: return
        // Pop any nested sub-fragment backstack cleanly before switching desktop tabs
        if (childFragmentManager.backStackEntryCount > 0) {
            childFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        val fragment = childFragmentManager.fragmentFactory.instantiate(requireContext().classLoader, cls.name)
        fragment.arguments = Bundle().apply {
            putCharSequence(SettingsScreenFragment.ARG_TITLE, spec.label)
        }
        childFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.settings, fragment)
            .commitAllowingStateLoss()
    }

    override fun onPreferenceStartFragment(caller: PreferenceFragmentCompat, pref: Preference): Boolean {
        val name = pref.fragment ?: return false
        val mapped = mapFragmentToTabs(name)
        if (mapped != null) {
            selectPrimaryTab(mapped.first, mapped.second)
            return true
        }
        openScreen(name, pref.title, pref.extras)
        return true
    }

    private fun openScreen(name: String, title: CharSequence?, extras: Bundle) {
        val fragment = childFragmentManager.fragmentFactory.instantiate(requireContext().classLoader, name)
        fragment.arguments = Bundle(extras).apply {
            putCharSequence(SettingsScreenFragment.ARG_TITLE, title)
        }
        childFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.settings, fragment)
            .addToBackStack(null)
            .commitAllowingStateLoss()
    }
}
