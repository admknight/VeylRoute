package com.admknight.veylroute

import org.json.JSONObject

/**
 * Connection Assist: reads the Tor Project's circumvention-settings answer
 * (POST https://bridges.torproject.org/moat/circumvention/settings) and keeps only
 * bridge lines that pass the app's own strict validator. Anything else is dropped.
 * Snowflake needs no lines here: the app already ships its public configuration.
 */
internal object BridgeAssist {
    const val ENDPOINT = "https://bridges.torproject.org/moat/circumvention/settings"
    const val MAX_LINES = 32

    data class Result(val lines: List<String>, val recommended: List<String>)

    fun requestBody(country: String?): String =
        if (country == null) "{}" else JSONObject().put("country", country.lowercase(java.util.Locale.ROOT)).toString()

    fun parse(json: String): Result {
        require(json.length <= 512 * 1024) { "Bridge answer is too large." }
        val root = JSONObject(json)
        require(!root.has("errors")) { "The bridge service returned an error." }
        val settings = root.optJSONArray("settings") ?: return Result(emptyList(), emptyList())
        val lines = linkedSetOf<String>()
        val types = mutableListOf<String>()
        for (i in 0 until settings.length()) {
            val bridges = settings.optJSONObject(i)?.optJSONObject("bridges") ?: continue
            val type = bridges.optString("type")
            if (type.isNotEmpty() && type !in types) types.add(type)
            val strings = bridges.optJSONArray("bridge_strings") ?: continue
            for (j in 0 until strings.length()) {
                val candidate = strings.optString(j)
                // One line at a time, so a single bad entry never discards the good ones.
                runCatching { BridgePolicy.parse(candidate) }.getOrNull()?.let { lines.addAll(it) }
                if (lines.size >= MAX_LINES) break
            }
        }
        return Result(lines.take(MAX_LINES), types)
    }

    /** Connection method to use with the fetched lines. */
    fun mode(result: Result): String {
        val kinds = result.lines.map { it.substringBefore(' ') }.toSet()
        return when {
            kinds.size == 1 && result.recommended.firstOrNull() in kinds -> kinds.single()
            else -> BridgePolicy.AUTO
        }
    }
}
