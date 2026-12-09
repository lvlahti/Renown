package io.nekohasekai.sagernet.renown.route

import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.route.OutboundIds
import io.nekohasekai.sagernet.route.RouteProfile
import io.nekohasekai.sagernet.route.RouteRule
import io.nekohasekai.sagernet.route.RuleType

/**
 * Official Throne Desktop / throneproj/routeprofiles routing presets built directly into Renown.
 *
 * Rules preserve exact upstream semantics from https://github.com/throneproj/routeprofiles/tree/profile
 * so users can activate "Bypass Iran", "Bypass China", "Bypass Russia", "Default", or any official
 * proxy preset immediately in one tap without manual downloads or configuration.
 */
object OfficialRoutePresets {

    private const val UPSTREAM_PROFILE_BASE =
        "https://raw.githubusercontent.com/throneproj/routeprofiles/profile"

    enum class Category {
        BYPASS,
        PROXY_BLOCKED,
        DEFAULT,
    }

    data class PresetSpec(
        val id: String,
        val displayName: String,
        val shortLabel: String,
        val description: String,
        val category: Category,
        val defaultOutboundId: Long,
        val remoteUrl: String,
        val rulesBuilder: () -> MutableList<RouteRule>,
    )

    const val ID_DEFAULT = "default"
    const val ID_BYPASS_IRAN = "bypass_iran"
    const val ID_BYPASS_CHINA = "bypass_china"
    const val ID_BYPASS_RUSSIA = "bypass_russia"
    const val ID_PROXY_CHINA_BLOCKED = "proxy_china_blocked"
    const val ID_PROXY_RUSSIA_BLOCKED = "proxy_russia_blocked"
    const val ID_PROXY_ANTIZAPRET = "proxy_antizapret"
    const val ID_PROXY_REFILTER = "proxy_refilter"

    val ALL: List<PresetSpec> = listOf(
        PresetSpec(
            id = ID_DEFAULT,
            displayName = "Default",
            shortLabel = "Default",
            description = "Route all traffic through the selected proxy (DNS hijacked)",
            category = Category.DEFAULT,
            defaultOutboundId = OutboundIds.PROXY,
            remoteUrl = "",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                )
            },
        ),
        PresetSpec(
            id = ID_BYPASS_IRAN,
            displayName = "Bypass Iran",
            shortLabel = "Bypass Iran",
            description = "Direct domestic Iran IPs/domains (geoip-ir, geosite-ir) and private LAN; proxy international traffic",
            category = Category.BYPASS,
            defaultOutboundId = OutboundIds.PROXY,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Bypass_Iran",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    privateDirectRule(),
                    ruleSetRouteRule(
                        ruleName = "Bypass Iran (geoip-ir, geosite-ir)",
                        outboundId = OutboundIds.DIRECT,
                        ruleSets = listOf("geoip-ir", "geosite-ir"),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_BYPASS_CHINA,
            displayName = "Bypass China",
            shortLabel = "Bypass China",
            description = "Proxy anticensorship; direct domestic China IPs/domains (geoip-cn, geosite-cn, geosite-geolocation-cn)",
            category = Category.BYPASS,
            defaultOutboundId = OutboundIds.PROXY,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Bypass_China",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    privateDirectRule(),
                    ruleSetRouteRule(
                        ruleName = "Proxy Anticensorship",
                        outboundId = OutboundIds.PROXY,
                        ruleSets = listOf("geosite-category-anticensorship"),
                    ),
                    ruleSetRouteRule(
                        ruleName = "Bypass China (geoip-cn, geosite-cn)",
                        outboundId = OutboundIds.DIRECT,
                        ruleSets = listOf("geoip-cn", "geosite-cn", "geosite-geolocation-cn"),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_BYPASS_RUSSIA,
            displayName = "Bypass Russia",
            shortLabel = "Bypass Russia",
            description = "Direct domestic Russia IPs/domains (geoip-ru, geosite-ru, category-ru, available-only-inside)",
            category = Category.BYPASS,
            defaultOutboundId = OutboundIds.PROXY,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Bypass_Russia",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    privateDirectRule(),
                    ruleSetRouteRule(
                        ruleName = "Bypass Russia (geoip-ru, geosite-ru)",
                        outboundId = OutboundIds.DIRECT,
                        ruleSets = listOf(
                            "geoip-ru",
                            "geosite-ru",
                            "geosite-category-ru",
                            "geosite-ru-available-only-inside",
                        ),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_PROXY_CHINA_BLOCKED,
            displayName = "Proxy China Blocked",
            shortLabel = "CN Blocked",
            description = "Direct by default; proxy blocked China domains (geosite-gfw, geosite-greatfire)",
            category = Category.PROXY_BLOCKED,
            defaultOutboundId = OutboundIds.DIRECT,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Proxy_China_Blocked",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    ruleSetRouteRule(
                        ruleName = "Proxy China Blocked",
                        outboundId = OutboundIds.PROXY,
                        ruleSets = listOf("geosite-gfw", "geosite-greatfire"),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_PROXY_RUSSIA_BLOCKED,
            displayName = "Proxy Russia Blocked",
            shortLabel = "RU Blocked",
            description = "Direct by default; proxy blocked Russia destinations (geoip-ru-blocked, geosite-ru-blocked)",
            category = Category.PROXY_BLOCKED,
            defaultOutboundId = OutboundIds.DIRECT,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Proxy_Russia_Blocked",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    ruleSetRouteRule(
                        ruleName = "Proxy Russia Blocked",
                        outboundId = OutboundIds.PROXY,
                        ruleSets = listOf("geoip-ru-blocked", "geosite-ru-blocked"),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_PROXY_ANTIZAPRET,
            displayName = "Proxy Antizapret",
            shortLabel = "Antizapret",
            description = "Direct by default; proxy destinations in Antizapret rule-set",
            category = Category.PROXY_BLOCKED,
            defaultOutboundId = OutboundIds.DIRECT,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Proxy_Antizapret",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    ruleSetRouteRule(
                        ruleName = "Proxy Antizapret",
                        outboundId = OutboundIds.PROXY,
                        ruleSets = listOf(
                            "https://github.com/savely-krasovsky/antizapret-sing-box/releases/latest/download/antizapret.srs"
                        ),
                    ),
                )
            },
        ),
        PresetSpec(
            id = ID_PROXY_REFILTER,
            displayName = "Proxy Refilter",
            shortLabel = "Refilter",
            description = "Direct by default; proxy destinations in Re-filter domain & IP lists",
            category = Category.PROXY_BLOCKED,
            defaultOutboundId = OutboundIds.DIRECT,
            remoteUrl = "$UPSTREAM_PROFILE_BASE/Proxy_Refilter",
            rulesBuilder = {
                mutableListOf(
                    dnsHijackRule(),
                    ruleSetRouteRule(
                        ruleName = "Proxy Refilter",
                        outboundId = OutboundIds.PROXY,
                        ruleSets = listOf(
                            "https://github.com/1andrevich/Re-filter-lists/releases/latest/download/ruleset-domain-refilter_domains.srs",
                            "https://github.com/1andrevich/Re-filter-lists/releases/latest/download/ruleset-ip-refilter_ipsum.srs",
                        ),
                    ),
                )
            },
        ),
    )

    fun byId(id: String): PresetSpec? = ALL.firstOrNull { it.id == id }

    /** Build an in-memory [RouteProfile] representing [spec] with exact upstream rules. */
    fun buildProfile(spec: PresetSpec): RouteProfile = RouteProfile().apply {
        name = spec.displayName
        default_outbound_id = spec.defaultOutboundId
        if (spec.remoteUrl.isNotEmpty()) {
            is_remote = true
            remote_url = spec.remoteUrl
            auto_update = true
        }
        rules = spec.rulesBuilder()
    }

    /** True when [profile] corresponds to [spec] (matched by remote URL or canonical name). */
    fun matches(profile: RouteProfile?, spec: PresetSpec): Boolean {
        if (profile == null) return false
        if (spec.remoteUrl.isNotEmpty() && profile.remote_url.equals(spec.remoteUrl, ignoreCase = true)) {
            return true
        }
        return profile.name.trim().equals(spec.displayName, ignoreCase = true)
    }

    /** Identifies which official preset [profile] matches, or null for custom user profiles. */
    fun identify(profile: RouteProfile?): PresetSpec? =
        if (profile == null) null else ALL.firstOrNull { matches(profile, it) }

    fun isBypassIran(profile: RouteProfile?): Boolean =
        byId(ID_BYPASS_IRAN)?.let { matches(profile, it) } == true

    /**
     * Find an existing saved profile for [presetId] or create and persist it immediately with the
     * official upstream rules, then select it as `DataStore.currentRouteId`.
     * Never requires a network round-trip before activation.
     */
    fun activate(presetId: String): RouteProfile {
        val spec = byId(presetId) ?: ALL.first()
        val existing = RouteManager.all().firstOrNull { !it.is_raw && matches(it, spec) }
        val profile = if (existing != null) {
            // Ensure an empty placeholder profile gets populated with official rules.
            if (existing.rules.isEmpty() && spec.id != ID_DEFAULT) {
                existing.rules = spec.rulesBuilder()
                existing.default_outbound_id = spec.defaultOutboundId
                RouteManager.save(existing)
            }
            existing
        } else {
            val created = buildProfile(spec)
            RouteManager.save(created)
            created
        }
        DataStore.currentRouteId = profile.id
        return profile
    }

    /**
     * Toggle Bypass Iran directly from the main interface:
     * - If Bypass Iran is already active, switches back to Default.
     * - Otherwise immediately activates Bypass Iran.
     */
    fun toggleBypassIran(): RouteProfile {
        val current = RouteManager.get(DataStore.currentRouteId)
        return if (isBypassIran(current)) {
            activate(ID_DEFAULT)
        } else {
            activate(ID_BYPASS_IRAN)
        }
    }

    private fun dnsHijackRule() = RouteRule().apply {
        name = "Route DNS"
        type = RuleType.CUSTOM.id
        protocol = "dns"
        action = "hijack-dns"
    }

    private fun privateDirectRule() = RouteRule().apply {
        name = "Bypass Private LAN"
        type = RuleType.CUSTOM.id
        ip_is_private = true
        action = "route"
        outbound_id = OutboundIds.DIRECT
    }

    private fun ruleSetRouteRule(
        ruleName: String,
        outboundId: Long,
        ruleSets: List<String>,
    ) = RouteRule().apply {
        name = ruleName
        type = RuleType.CUSTOM.id
        action = "route"
        outbound_id = outboundId
        rule_set = ArrayList(ruleSets)
    }
}
