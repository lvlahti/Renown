package io.nekohasekai.sagernet

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Log
import android.view.View
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupRepo
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.outbound.types.Hysteria
import io.nekohasekai.sagernet.outbound.types.Trojan
import io.nekohasekai.sagernet.outbound.types.Vless
import io.nekohasekai.sagernet.outbound.types.WireGuard
import io.nekohasekai.sagernet.renown.desktop.ServerTableConfig
import io.nekohasekai.sagernet.ui.ConfigurationFragment
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Instrumentation regression test with 12 proxy profiles verifying that the desktop server table
 * ALWAYS displays exactly one profile per vertical row (never horizontally side-by-side) across:
 * - Portrait Normal mode
 * - Portrait Compact mode
 * - Landscape Normal mode
 * - Landscape Compact mode
 *
 * Also verifies:
 * - Table header columns and row columns align horizontally within 2px tolerance.
 * - Visible columns match identically between the sticky header and every visible row.
 * - Compact mode reduces row height density without changing the number of profiles per row.
 * - Vertical scrolling cleanly traverses all 12 profiles.
 */
@RunWith(AndroidJUnit4::class)
class ServerTableLayoutTest {

    private lateinit var device: UiDevice
    private var testGroupId: Long = 0L

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
        context.getSharedPreferences("first_start", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("prompts_shown", true).apply()
        seedTwelveProfiles()
    }

    @Test
    fun verifyTwelveProfilesStackVerticallyAndAlignWithHeaderAcrossModes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        DataStore.compactProfileRows = false
        ServerTableConfig.resetColumnMask()

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            // 1. Portrait Normal mode
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            waitUi(1400)
            val portraitNormalHeight = assertVerticalSingleColumnTable(scenario, "Portrait-Normal")

            // 2. Portrait Compact mode (must shrink row height, NOT put profiles side-by-side!)
            scenario.onActivity { act ->
                DataStore.compactProfileRows = true
                val cfg = act.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                cfg?.currentList()?.let {
                    it.syncTableHeader()
                    it.switchLayout()
                }
            }
            waitUi(1000)
            val portraitCompactHeight = assertVerticalSingleColumnTable(scenario, "Portrait-Compact")
            assertTrue(
                "Compact row height ($portraitCompactHeight px) must be denser than normal row height ($portraitNormalHeight px)",
                portraitCompactHeight < portraitNormalHeight,
            )

            // 3. Landscape Compact mode (historically triggered columns() = 2 or 3!)
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            waitUi(1400)
            assertVerticalSingleColumnTable(scenario, "Landscape-Compact")

            // 4. Landscape Normal mode (wide HorizontalScrollView table with all 9 columns!)
            scenario.onActivity { act ->
                DataStore.compactProfileRows = false
                val cfg = act.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
                cfg?.currentList()?.let {
                    it.syncTableHeader()
                    it.switchLayout()
                }
            }
            waitUi(1000)
            assertVerticalSingleColumnTable(scenario, "Landscape-Normal")

            // 5. Verify scrolling vertically reaches the bottom (12th profile), has compact bottom padding, and stays strictly vertical
            var expandedListHeight = 0
            scenario.onActivity { act ->
                val list = findServerRecycler(act)
                expandedListHeight = list.height
                val maxAllowedBottomPadPx = (24 * act.resources.displayMetrics.density).toInt()
                assertTrue(
                    "[Landscape-Normal] Bottom padding (${list.paddingBottom}px) must not reserve legacy FAB space (max $maxAllowedBottomPadPx px)",
                    list.paddingBottom <= maxAllowedBottomPadPx,
                )
                val itemCount = list.adapter?.itemCount ?: 0
                assertTrue("Expected at least 12 profiles in table, got $itemCount", itemCount >= PROFILE_COUNT)
                list.scrollToPosition(itemCount - 1)
            }
            waitUi(700)
            assertVerticalSingleColumnTable(scenario, "Landscape-Normal-ScrolledBottom")
            scenario.onActivity { act ->
                val list = findServerRecycler(act)
                val lm = list.layoutManager as LinearLayoutManager
                val itemCount = list.adapter?.itemCount ?: 0
                assertEquals(
                    "[Landscape-Normal-ScrolledBottom] Last profile must be visible after scrolling to bottom",
                    itemCount - 1,
                    lm.findLastVisibleItemPosition(),
                )
            }

            // 6. Verify monitoring panel collapse/expand interaction frees vertical table space and keeps alignment intact
            scenario.onActivity { act ->
                act.findViewById<View>(R.id.monitor_toggle_btn).performClick()
            }
            waitUi(700)
            scenario.onActivity { act ->
                val list = findServerRecycler(act)
                val monitorBody = act.findViewById<View>(R.id.monitor_content_body)
                assertFalse("Monitoring panel body must hide when collapsed", monitorBody.isVisible)
                assertTrue(
                    "Collapsing monitoring panel must give server table more vertical height (before=$expandedListHeight, after=${list.height})",
                    list.height > expandedListHeight,
                )
            }
            assertVerticalSingleColumnTable(scenario, "Landscape-Normal-MonitorCollapsed")

            // Restore monitoring panel expanded state for subsequent tests
            scenario.onActivity { act ->
                act.findViewById<View>(R.id.monitor_toggle_btn).performClick()
            }
            waitUi(500)
        }

        // Restore default row density for subsequent tests
        DataStore.compactProfileRows = false
    }

    private fun assertVerticalSingleColumnTable(
        scenario: ActivityScenario<MainActivity>,
        modeLabel: String,
    ): Int {
        var measuredRowHeight = 0
        scenario.onActivity { act ->
            val list = findServerRecycler(act)
            val header = findTableHeader(act)

            val lm = list.layoutManager
            assertNotNull("[$modeLabel] LayoutManager must be set", lm)
            assertTrue(
                "[$modeLabel] LayoutManager must be LinearLayoutManager, was ${lm?.javaClass?.name}",
                lm is LinearLayoutManager,
            )
            assertFalse(
                "[$modeLabel] LayoutManager must NOT be GridLayoutManager",
                lm is GridLayoutManager,
            )
            assertEquals(
                "[$modeLabel] LayoutManager must be VERTICAL",
                RecyclerView.VERTICAL,
                (lm as LinearLayoutManager).orientation,
            )

            val adapterCount = list.adapter?.itemCount ?: 0
            assertTrue("[$modeLabel] Must have >= $PROFILE_COUNT profiles, got $adapterCount", adapterCount >= PROFILE_COUNT)

            val children = (0 until list.childCount)
                .map { list.getChildAt(it) }
                .sortedBy { list.getChildAdapterPosition(it) }
            assertTrue("[$modeLabel] Expected at least 2 visible rows to verify vertical stacking, got ${children.size}", children.size >= 2)

            measuredRowHeight = children.first().height
            assertTrue("[$modeLabel] Row height must be positive, got $measuredRowHeight", measuredRowHeight > 0)

            // Assert strict vertical stacking: zero horizontal side-by-side profiles!
            for (i in 0 until children.size - 1) {
                val curr = children[i]
                val next = children[i + 1]
                val currPos = list.getChildAdapterPosition(curr)
                val nextPos = list.getChildAdapterPosition(next)
                Log.i(
                    TAG,
                    "[$modeLabel] row[$currPos]=(l=${curr.left},t=${curr.top},r=${curr.right},b=${curr.bottom},w=${curr.width},h=${curr.height}) " +
                        "next[$nextPos]=(l=${next.left},t=${next.top},r=${next.right},b=${next.bottom},w=${next.width},h=${next.height})",
                )
                assertTrue(
                    "[$modeLabel] Row $nextPos (top=${next.top}) MUST be vertically below Row $currPos (bottom=${curr.bottom}) — never side-by-side!",
                    next.top >= curr.bottom - 1,
                )
                assertEquals(
                    "[$modeLabel] Row $currPos and Row $nextPos must have identical left X coordinate",
                    curr.left,
                    next.left,
                )
                assertEquals(
                    "[$modeLabel] Row $currPos and Row $nextPos must have identical full table width",
                    curr.width,
                    next.width,
                )
                assertEquals(
                    "[$modeLabel] Row $currPos width must match RecyclerView content width",
                    list.width - list.paddingLeft - list.paddingRight,
                    curr.width,
                )
            }

            // Assert header and row column visibility & horizontal alignment match pixel-for-pixel (<= 2px tolerance)
            val columnPairs = listOf(
                "status" to (R.id.hdr_status to R.id.col_status_cell),
                "type" to (R.id.hdr_type to R.id.profile_type),
                "name" to (R.id.hdr_name to R.id.profile_name),
                "address" to (R.id.hdr_address to R.id.profile_address),
                "port" to (R.id.hdr_port to R.id.col_port),
                "latency" to (R.id.hdr_latency to R.id.result_line),
                "exit" to (R.id.hdr_exit to R.id.profile_exit_ip),
                "speed" to (R.id.hdr_speed to R.id.col_speed),
                "traffic" to (R.id.hdr_traffic to R.id.traffic_text),
            )
            val firstRow = children.first()
            val hdrLoc = IntArray(2)
            val cellLoc = IntArray(2)
            for ((colName, ids) in columnPairs) {
                val hdrView = header.findViewById<View>(ids.first)
                val cellView = firstRow.findViewById<View>(ids.second)
                assertNotNull("[$modeLabel] Header view missing for $colName", hdrView)
                assertNotNull("[$modeLabel] Row cell view missing for $colName", cellView)
                assertEquals(
                    "[$modeLabel] Column '$colName' visibility mismatch between header (${hdrView.isVisible}) and row (${cellView.isVisible})",
                    hdrView.isVisible,
                    cellView.isVisible,
                )
                if (hdrView.isVisible) {
                    hdrView.getLocationOnScreen(hdrLoc)
                    cellView.getLocationOnScreen(cellLoc)
                    val deltaX = abs(hdrLoc[0] - cellLoc[0])
                    val deltaW = abs(hdrView.width - cellView.width)
                    assertTrue(
                        "[$modeLabel] Column '$colName' X misalignment: headerX=${hdrLoc[0]}, cellX=${cellLoc[0]} (delta=$deltaX px)",
                        deltaX <= 2,
                    )
                    assertTrue(
                        "[$modeLabel] Column '$colName' width mismatch: headerW=${hdrView.width}, cellW=${cellView.width} (delta=$deltaW px)",
                        deltaW <= 2,
                    )
                }
            }
        }
        return measuredRowHeight
    }

    private fun findServerRecycler(act: MainActivity): RecyclerView {
        val cfg = act.supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ConfigurationFragment
        assertNotNull("ConfigurationFragment must be mounted in MainActivity", cfg)
        val listFragment = cfg!!.currentList()
        assertNotNull("Current ProfileListFragment must be attached", listFragment)
        return listFragment!!.list
    }

    private fun findTableHeader(act: MainActivity): View {
        val cfg = act.supportFragmentManager.findFragmentById(R.id.fragment_holder) as ConfigurationFragment
        val listFragment = cfg.currentList()!!
        val header = listFragment.requireView().findViewById<View>(R.id.server_table_header)
        assertNotNull("Sticky server_table_header must exist", header)
        return header
    }

    private fun seedTwelveProfiles() = runBlocking {
        val group = GroupRepo.all().firstOrNull() ?: GroupRepo.add(ProxyGroup(name = "Default"))
        testGroupId = group.id
        GroupRepo.setCurrent(group.id)
        val existing = SagerDatabase.proxyDao.getByGroup(group.id)
        val needed = (PROFILE_COUNT - existing.size).coerceAtLeast(0)
        val baseIndex = existing.size
        for (i in 0 until needed) {
            val idx = baseIndex + i + 1
            val outbound = when (idx % 4) {
                0 -> Vless().apply {
                    name = "Row-%02d-VLESS-DE".format(idx)
                    server = "vless-$idx.example.net"
                    serverPort = 443
                    uuid = "11111111-2222-3333-4444-5555555555%02d".format(idx % 99)
                }
                1 -> Trojan().apply {
                    name = "Row-%02d-Trojan-NL".format(idx)
                    server = "trojan-$idx.example.net"
                    serverPort = 8443
                    password = "pw-$idx"
                }
                2 -> Hysteria().apply {
                    name = "Row-%02d-HY2-FI".format(idx)
                    server = "hy2-$idx.example.net"
                    serverPort = 4433
                }
                else -> WireGuard().apply {
                    name = "Row-%02d-WG-SE".format(idx)
                    server = "wg-$idx.example.net"
                    serverPort = 51820
                }
            }
            val entity = ProfileManager.createProfile(group.id, outbound)
            entity.latency = 25 + idx * 7
            entity.latencyAt = System.currentTimeMillis() / 1000L
            entity.dlSpeed = "${100 + idx * 5} Mbps"
            entity.ulSpeed = "${40 + idx * 2} Mbps"
            entity.testCountry = listOf("DE", "NL", "FI", "SE")[idx % 4]
            entity.ipOut = "198.51.100.${10 + idx}"
            entity.rx = idx * 12_000_000L
            entity.tx = idx * 3_000_000L
            SagerDatabase.proxyDao.updateProxy(entity)
        }
        val all = SagerDatabase.proxyDao.getByGroup(group.id)
        if (all.isNotEmpty() && DataStore.selectedProxy <= 0L) {
            DataStore.selectedProxy = all.first().id
        }
    }

    private fun waitUi(ms: Long) {
        device.waitForIdle(3_000)
        Thread.sleep(ms)
    }

    companion object {
        private const val TAG = "ServerTableLayoutTest"
        private const val PROFILE_COUNT = 12
    }
}
