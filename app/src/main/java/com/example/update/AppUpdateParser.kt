package com.example.update

import java.net.URI
import java.util.Locale

data class RemoteAppUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String,
)

object AppUpdateParser {

    const val DEFAULT_UPDATE_REPO = "w64259291-arch/androidd"

    private val GITHUB_SHORTHAND_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val GITHUB_REPO_URL_REGEX = Regex("^https://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\\.git)?(?:/.*)?$")
    private val VERSION_NUMBER_REGEX = Regex("\\d+")

    /**
     * Normalizes user-entered update source into a safe HTTPS URL.
     * Supports:
     * - GitHub shorthand: "usuario/repositorio" -> GitHub Releases latest API
     * - GitHub repo URL: "https://github.com/usuario/repositorio" -> GitHub Releases latest API
     * - Direct HTTPS URL to a JSON manifest or GitHub Releases API endpoint
     */
    fun normalizeFeedUrl(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        if (GITHUB_SHORTHAND_REGEX.matches(trimmed)) {
            return "https://api.github.com/repos/$trimmed/releases/latest"
        }

        val repoMatch = GITHUB_REPO_URL_REGEX.matchEntire(trimmed)
        if (repoMatch != null && !trimmed.contains("/raw/") && !trimmed.endsWith(".json", ignoreCase = true)) {
            val owner = repoMatch.groupValues[1]
            val repo = repoMatch.groupValues[2]
            return "https://api.github.com/repos/$owner/$repo/releases/latest"
        }

        return if (isSafeHttpsUrl(trimmed)) trimmed else null
    }

    fun isSafeHttpsUrl(url: String): Boolean {
        return try {
            val uri = URI(url.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Parses either a GitHub Releases API JSON object or a custom version.json manifest.
     */
    @Suppress("UNCHECKED_CAST")
    fun parseReleaseJson(jsonText: String): RemoteAppUpdate? {
        val root = try {
            MiniJsonReader(jsonText).parseValue() as? Map<String, Any?>
        } catch (_: Exception) {
            return null
        } ?: return null

        // Format 1: GitHub Releases API response
        if (root.containsKey("tag_name") && root.containsKey("assets")) {
            val rawTag = (root["tag_name"] as? String).orEmpty().trim()
            val cleanVersionName = rawTag.removePrefix("v").removePrefix("V").trim()
            val assets = root["assets"] as? List<Any?> ?: return null
            var apkUrl = ""
            for (item in assets) {
                val asset = item as? Map<String, Any?> ?: continue
                val name = (asset["name"] as? String).orEmpty()
                val downloadUrl = (asset["browser_download_url"] as? String).orEmpty().trim()
                if (name.endsWith(".apk", ignoreCase = true) && isSafeHttpsUrl(downloadUrl)) {
                    apkUrl = downloadUrl
                    break
                }
            }
            if (apkUrl.isEmpty() || cleanVersionName.isEmpty()) return null
            val notes = (root["body"] as? String).orEmpty().trim()
            return RemoteAppUpdate(
                versionCode = 0,
                versionName = cleanVersionName,
                apkUrl = apkUrl,
                releaseNotes = notes,
            )
        }

        // Format 2: Custom version.json manifest
        val versionCode = when {
            root.containsKey("versionCode") -> asInt(root["versionCode"])
            root.containsKey("version_code") -> asInt(root["version_code"])
            else -> 0
        }
        val rawVersionName = firstNonBlankString(root, "versionName", "version_name", "version")
            .removePrefix("v")
            .removePrefix("V")
            .trim()

        val apkUrl = firstNonBlankString(root, "apkUrl", "apk_url", "downloadUrl", "url")
        if (!isSafeHttpsUrl(apkUrl)) return null
        if (versionCode <= 0 && rawVersionName.isEmpty()) return null

        val notes = firstNonBlankString(root, "notes", "releaseNotes", "release_notes", "changelog")

        return RemoteAppUpdate(
            versionCode = versionCode.coerceAtLeast(0),
            versionName = rawVersionName.ifEmpty { versionCode.toString() },
            apkUrl = apkUrl,
            releaseNotes = notes,
        )
    }

    /**
     * Returns true if [remote] is strictly newer than the installed build.
     */
    fun isNewerVersion(
        remote: RemoteAppUpdate,
        currentVersionCode: Int,
        currentVersionName: String,
    ): Boolean {
        if (remote.versionCode > 0 && currentVersionCode > 0) {
            if (remote.versionCode != currentVersionCode) {
                return remote.versionCode > currentVersionCode
            }
            return compareVersionNames(remote.versionName, currentVersionName) > 0
        }
        return compareVersionNames(remote.versionName, currentVersionName) > 0
    }

    /**
     * Compares dotted version strings such as "1.2" vs "1.10" or "v1.3" vs "1.2.1".
     */
    fun compareVersionNames(a: String, b: String): Int {
        val partsA = VERSION_NUMBER_REGEX.findAll(a.lowercase(Locale.US))
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
        val partsB = VERSION_NUMBER_REGEX.findAll(b.lowercase(Locale.US))
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun firstNonBlankString(map: Map<String, Any?>, vararg keys: String): String {
        for (key in keys) {
            val value = (map[key] as? String)?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        return ""
    }

    private fun asInt(value: Any?): Int {
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull() ?: 0
            else -> 0
        }
    }
}

private class MiniJsonReader(private val input: String) {
    private var pos = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected character '${input[pos]}' at $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        pos++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') throw IllegalArgumentException("Expected string key at $pos")
            val key = parseString()
            skipWhitespace()
            expect(':')
            val value = parseValue()
            map[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        pos++ // '['
        val list = ArrayList<Any?>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = input[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) throw IllegalArgumentException("Invalid unicode escape")
                            val hex = input.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (peek() == '-') pos++
        while (pos < input.length && input[pos] in '0'..'9') pos++
        var isFloat = false
        if (peek() == '.') {
            isFloat = true
            pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (peek() == 'e' || peek() == 'E') {
            isFloat = true
            pos++
            if (peek() == '+' || peek() == '-') pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        val token = input.substring(start, pos)
        return if (isFloat) token.toDouble() else token.toLong()
    }

    private fun parseLiteral(expected: String, value: Any?): Any? {
        if (!input.startsWith(expected, pos)) {
            throw IllegalArgumentException("Expected '$expected' at $pos")
        }
        pos += expected.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) pos++
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null

    private fun expect(ch: Char) {
        if (peek() != ch) throw IllegalArgumentException("Expected '$ch' at $pos")
        pos++
    }
}
