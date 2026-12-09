package io.nekohasekai.sagernet.renown.route

import io.nekohasekai.sagernet.outbound.json.JsonArray
import io.nekohasekai.sagernet.outbound.json.JsonInput
import io.nekohasekai.sagernet.outbound.json.JsonObject
import io.nekohasekai.sagernet.route.RuleSetCatalog
import io.nekohasekai.sagernet.route.RuleSets

/**
 * Validates and compiles Throne Desktop raw routing JSON profiles for safe execution on Android sing-box.
 *
 * Unlike legacy silent-fallback behavior, incompatible raw profiles produce explicit, actionable
 * error diagnostics rather than silently routing traffic through another profile or directly.
 */
object RawRouteValidator {

    /** Known sing-box route actions supported by Renown's Android core. */
    private val SUPPORTED_ACTIONS = setOf(
        "", // implicit "route"
        "route",
        "route-options",
        "hijack-dns",
        "reject",
        "sniff",
        "resolve",
    )

    /** Desktop-only match/option keys that cannot execute on Android sing-box. */
    private val UNSUPPORTED_KEYS = mapOf(
        "process_path" to "Desktop filesystem process_path matching is unavailable on Android (use package_name instead)",
        "process_path_regex" to "Desktop filesystem process_path_regex matching is unavailable on Android (use package_name_regex instead)",
        "tls_spoof" to "Raw-socket tls_spoof is unsupported on Android",
        "tls_spoof_method" to "Raw-socket tls_spoof_method is unsupported on Android",
        "preferred_by" to "Auxiliary desktop VPN endpoint preferred_by rules are unsupported on Android",
    )

    /** Outbound tags always available in Renown's generated sing-box config. */
    private val BUILTIN_OUTBOUNDS = setOf("proxy", "direct", "block", "dns-out", "warp-bypass")

    sealed class ValidationResult {
        data class Executable(
            val rules: JsonArray,
            val finalTag: String?,
            val ruleSets: Map<String, String>,
            val directSites: List<String>,
            val proxySites: List<String>,
            val warnings: List<String>,
        ) : ValidationResult()

        data class Incompatible(
            val errors: List<String>,
        ) : ValidationResult() {
            fun summary(profileName: String): String {
                val label = profileName.ifBlank { "Raw routing profile" }
                return buildString {
                    append("Cannot execute routing profile \"")
                    append(label)
                    append("\" on Android (fallback blocked to prevent unintended direct routing):\n")
                    errors.forEachIndexed { idx, err ->
                        if (idx > 0) append('\n')
                        append("• ").append(err)
                    }
                }
            }
        }
    }

    /**
     * Validate [rawJson] (either a sing-box `route` JSON object `{ "rules": [...], "final": ... }`
     * or a JSON array of sing-box route rule objects `[...]`).
     */
    fun validate(
        rawJson: String,
        defaultFinalTag: String = "proxy",
        catalog: RuleSetCatalog? = null,
        rulesetMirror: Int = 0,
    ): ValidationResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult.Incompatible(listOf("Raw routing configuration is empty."))
        }
        val parsed = JsonInput.parseValue(trimmed)
            ?: return ValidationResult.Incompatible(listOf("Raw routing configuration is not valid JSON."))

        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        val explicitRuleSets = LinkedHashMap<String, String>()
        val referencedTags = LinkedHashSet<String>()
        val directSites = ArrayList<String>()
        val proxySites = ArrayList<String>()

        val rawRules: JsonArray
        var finalTag: String? = defaultFinalTag

        when (parsed) {
            is JsonArray -> {
                rawRules = parsed
            }
            is JsonObject -> {
                val rulesVal = parsed["rules"]
                if (rulesVal == null) {
                    return ValidationResult.Incompatible(
                        listOf("Raw routing object must contain a \"rules\" array.")
                    )
                }
                if (rulesVal !is JsonArray) {
                    return ValidationResult.Incompatible(
                        listOf("\"rules\" must be a JSON array of sing-box routing rules.")
                    )
                }
                rawRules = rulesVal
                val explicitFinal = parsed.string("final").trim()
                if (explicitFinal.isNotEmpty()) {
                    if (explicitFinal !in BUILTIN_OUTBOUNDS) {
                        errors.add("Unsupported \"final\" outbound \"$explicitFinal\" (supported: ${BUILTIN_OUTBOUNDS.joinToString(", ")}).")
                    } else {
                        finalTag = explicitFinal
                    }
                }
                val declaredSets = parsed["rule_set"]
                if (declaredSets is JsonArray) {
                    for ((idx, item) in declaredSets.withIndex()) {
                        if (item !is JsonObject) {
                            errors.add("rule_set[${idx + 1}] must be a JSON object.")
                            continue
                        }
                        val tag = item.string("tag").trim()
                        val type = item.string("type").trim()
                        val url = item.string("url").trim()
                        if (tag.isEmpty()) {
                            errors.add("rule_set[${idx + 1}] is missing a \"tag\".")
                        } else if (type == "local") {
                            errors.add("rule_set \"$tag\" uses desktop \"local\" path which does not exist on Android.")
                        } else if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                            explicitRuleSets[tag] = RuleSets.mirrorLink(url, rulesetMirror)
                        } else {
                            errors.add("rule_set \"$tag\" must provide an http(s):// \"url\".")
                        }
                    }
                }
            }
            else -> {
                return ValidationResult.Incompatible(
                    listOf("Raw routing configuration must be a JSON object or JSON array of rules.")
                )
            }
        }

        val compiledRules = JsonArray()
        for ((index, entry) in rawRules.withIndex()) {
            val label = "Rule #${index + 1}"
            if (entry !is JsonObject) {
                errors.add("$label must be a JSON object.")
                continue
            }
            val ruleCopy = JsonObject()
            for ((k, v) in entry) {
                ruleCopy[k] = v
            }

            // Check for desktop-only unsupported keys
            for ((badKey, reason) in UNSUPPORTED_KEYS) {
                if (ruleCopy.contains(badKey)) {
                    errors.add("$label uses unsupported key \"$badKey\": $reason.")
                }
            }

            val action = ruleCopy.string("action").trim()
            if (action == "bypass") {
                // Match desktop->Android conversion: bypass becomes route
                ruleCopy["action"] = "route"
                warnings.add("$label: Linux-only action \"bypass\" normalized to \"route\".")
            } else if (action !in SUPPORTED_ACTIONS) {
                errors.add("$label uses unsupported action \"$action\".")
            }

            val effectiveAction = ruleCopy.string("action").ifEmpty { "route" }
            val outbound = ruleCopy.string("outbound").trim()
            if (effectiveAction == "route") {
                if (outbound.isEmpty()) {
                    errors.add("$label has action \"route\" without an \"outbound\" tag.")
                } else if (outbound == "block") {
                    // Normalize legacy block outbound to sing-box 1.11+ reject action
                    ruleCopy["action"] = "reject"
                    ruleCopy.remove("outbound")
                } else if (outbound !in BUILTIN_OUTBOUNDS) {
                    errors.add("$label references unknown outbound \"$outbound\" (desktop profile-name outbounds cannot be resolved without mapping).")
                }
            }

            // Collect rule_set references (string or array of strings)
            val rsValue = ruleCopy["rule_set"]
            val ruleSetTags = ArrayList<String>()
            when (rsValue) {
                is String -> if (rsValue.isNotBlank()) ruleSetTags.add(rsValue.trim())
                is JsonArray -> {
                    for (item in rsValue) {
                        if (item is String && item.isNotBlank()) ruleSetTags.add(item.trim())
                    }
                }
            }
            if (ruleSetTags.isNotEmpty()) {
                val normalizedArray = JsonArray()
                for (rawRef in ruleSetTags) {
                    if (rawRef.startsWith("http://", ignoreCase = true) || rawRef.startsWith("https://", ignoreCase = true)) {
                        val tag = RuleSets.tagFor(rawRef)
                        explicitRuleSets.putIfAbsent(tag, RuleSets.mirrorLink(rawRef, rulesetMirror))
                        normalizedArray.add(tag)
                        referencedTags.add(tag)
                    } else {
                        normalizedArray.add(rawRef)
                        referencedTags.add(rawRef)
                        if (outbound == "direct" && rawRef.startsWith("geosite-")) {
                            directSites.add("ruleset:$rawRef")
                        } else if (outbound == "proxy" && rawRef.startsWith("geosite-")) {
                            proxySites.add("ruleset:$rawRef")
                        }
                    }
                }
                ruleCopy["rule_set"] = normalizedArray
            }

            // Track domain rules for DNS routing alignment
            if (effectiveAction == "route" && (outbound == "direct" || outbound == "proxy")) {
                val targetSites = if (outbound == "direct") directSites else proxySites
                collectStringOrArray(ruleCopy["domain"]) { targetSites.add("domain:$it") }
                collectStringOrArray(ruleCopy["domain_suffix"]) { targetSites.add("suffix:$it") }
                collectStringOrArray(ruleCopy["domain_keyword"]) { targetSites.add("keyword:$it") }
                collectStringOrArray(ruleCopy["domain_regex"]) { targetSites.add("regex:$it") }
            }

            compiledRules.add(ruleCopy)
        }

        // Resolve any referenced rule-set tags not already explicitly declared
        val resolvedRuleSets = LinkedHashMap<String, String>(explicitRuleSets)
        for (tag in referencedTags) {
            if (resolvedRuleSets.containsKey(tag)) continue
            val catalogUrl = catalog?.urlOf(tag)
            if (!catalogUrl.isNullOrEmpty()) {
                resolvedRuleSets[tag] = RuleSets.mirrorLink(catalogUrl, rulesetMirror)
            } else if (tag.startsWith("geoip-") || tag.startsWith("geosite-")) {
                // Standard sing-box rule-set naming fallback when catalog is not passed in unit tests
                val repoPath = if (tag.startsWith("geoip-")) "geoip" else "geosite"
                val defaultUrl = "https://raw.githubusercontent.com/SagerNet/sing-$repoPath/rule-set/$tag.srs"
                resolvedRuleSets[tag] = RuleSets.mirrorLink(defaultUrl, rulesetMirror)
            } else {
                errors.add("Unknown rule_set tag \"$tag\" (not declared in rule_set[] and not found in official rule-set catalog).")
            }
        }

        if (errors.isNotEmpty()) {
            return ValidationResult.Incompatible(errors)
        }

        return ValidationResult.Executable(
            rules = compiledRules,
            finalTag = finalTag,
            ruleSets = resolvedRuleSets,
            directSites = directSites,
            proxySites = proxySites,
            warnings = warnings,
        )
    }

    private fun collectStringOrArray(value: Any?, consumer: (String) -> Unit) {
        when (value) {
            is String -> if (value.isNotBlank()) consumer(value.trim())
            is JsonArray -> {
                for (entry in value) {
                    if (entry is String && entry.isNotBlank()) consumer(entry.trim())
                }
            }
        }
    }
}
