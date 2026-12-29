package app.gameport.core.sync

/** Takes what identifies a person out of text that goes into a problem report. */
object ReportRedactor {
    private val steamId = Regex("""\b7656119\d{10}\b""")
    private val email = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    // Only the ranges a device's own network address falls in (its Wi-Fi or local address): a build number or a firmware version can look just like an
    // address (a Pico's own display string is four dot-separated numbers), and redacting every such number loses real diagnostic data for nothing.
    // One number, 0 to 255: a build or a version number often exceeds that in one place, which a plain \d{1,3} would still accept.
    private const val OCTET = """(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)"""
    private val ipv4 = Regex("""\b(?:10\.$OCTET\.$OCTET\.$OCTET|172\.(?:1[6-9]|2\d|3[01])\.$OCTET\.$OCTET|192\.168\.$OCTET\.$OCTET|169\.254\.$OCTET\.$OCTET)\b""")
    private val mac = Regex("""\b(?:[0-9A-Fa-f]{2}[:\-]){5}[0-9A-Fa-f]{2}\b""")

    // A Steam ticket is a long run of hexadecimal digits and carries the account number and the public address: any run that long is a secret of one kind or another.
    private val longHex = Regex("""\b[0-9A-Fa-f]{64,}\b""")
    // The account number as the Steam client writes it in hexadecimal (0x0110000100000000 and up), and in the "[U:1:n]" form.
    private val steamIdHex = Regex("""\b0x0*110000[0-9A-Fa-f]{9,10}\b""", RegexOption.IGNORE_CASE)
    private val steamIdBracket = Regex("""\[U:\d:\d+(?::\d+)?]""")
    // The value of a key that holds a secret, in JSON or as key=value: the name stays, the value goes.
    private val secretJson = Regex("""("(?:[A-Za-z_]*(?:ticket|token|password|passwd|secret|DeviceKey|apikey|api_key|authorization)[A-Za-z_]*)"\s*:\s*")([^"]{4,})(")""", RegexOption.IGNORE_CASE)
    private val secretPair = Regex("""\b((?:[A-Za-z_]*(?:ticket|token|password|passwd|secret|apikey|api_key)[A-Za-z_]*)=)([^\s&,;]{8,})""", RegexOption.IGNORE_CASE)

    // Stricter forms, for text the game wrote itself (its own log files), where anything can appear: addresses of the internet, credentials in any form, identifiers, names, networks.
    private val publicIpv4 = Regex("""(?<![\w.])(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(?:\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}(?![\w.])""")
    private val ipv6 = Regex("""(?<![\w:])(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}(?![\w:])""")
    private val clockLike = Regex("""\d{1,2}(?::\d{1,2}){1,3}""")
    private val bearer = Regex("""\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=\-]{8,}""", RegexOption.IGNORE_CASE)
    private val authorization = Regex("""(\bauthorization\s*[:=]\s*)(?:(?:Bearer|Basic|Token|Digest)\s+)?\S+""", RegexOption.IGNORE_CASE)
    private val jwt = Regex("""\beyJ[A-Za-z0-9_\-]{5,}\.[A-Za-z0-9_\-]{5,}(?:\.[A-Za-z0-9_\-]*)?""")
    // The same with a header written another way (a space after the brace gives "eyA"): three parts, the first one checked to be JSON so that dotted names (`eyeTracking.manager.start`) stay.
    private val jwtOther = Regex("""\b(ey[A-Za-z0-9_\-]{6,})\.[A-Za-z0-9_\-]{5,}\.[A-Za-z0-9_\-]*""")
    private val secretColon = Regex("""\b((?:[A-Za-z_]*(?:ticket|token|password|passwd|secret|apikey|api_key)[A-Za-z_]*)\s*[:=]\s*"?)([^\s",;&]{6,})""", RegexOption.IGNORE_CASE)
    private val secretWord = Regex("""\b(token|ticket|password|secret)\s+([A-Za-z0-9_\-./+=]{12,})""", RegexOption.IGNORE_CASE)
    private val queryParam = Regex("""([?&;](?:auth|sig|signature|key|session|sessionid|session_id|sid|code|access_token|refresh_token|token|ticket|apikey|api_key|password|pass)=)[^&\s"']+""", RegexOption.IGNORE_CASE)
    private val whoLine = Regex("""user|\bid\b|_id\b|account|player|\buid\b""", RegexOption.IGNORE_CASE)
    private val opaqueId = Regex("""\b[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}\b|\b[0-9A-Fa-f]{32}\b|\b\d{16,}\b""")
    private val nameField = Regex("""\b((?:nick(?:name)?|display_?name|user_?name|player_?name|account_?name|profile_?name|persona(?:_?name)?|name)\s*[=:]\s*)("[^"]*"|[^\s,;]+)""", RegexOption.IGNORE_CASE)
    private val ssid = Regex("""\b((?:b?ssid|wifi[_ ]?name)\s*[=:]\s*)("[^"]*"|[^\s,;]+)""", RegexOption.IGNORE_CASE)
    private val userFolder = Regex("""(/Users/|/home/)[^/\s]+|([A-Za-z]:\\Users\\)[^\\\s]+""")

    /** What the system and the games put in their own words: a name that is one of them would hide the words, not the person. */
    private val commonWords = setOf("true", "false", "null", "none", "default", "unknown", "android", "system", "game", "user", "debug", "error", "info")

    /** A file name with one of these endings is a file, not the end of an address (`android.hardware.graphics.common@1.2.so`). */
    private val fileEndings = listOf(".so", ".jar", ".apk", ".dex", ".odex", ".vdex", ".art", ".oat", ".prof", ".bin", ".json", ".xml", ".txt", ".cfg", ".idmap")

    /** The name the device gives itself, as a word to hide: null when it is only the [model], which says nothing of a person and belongs in a report. */
    fun deviceName(name: String?, model: String): String? = name?.takeUnless { it.trim().equals(model.trim(), ignoreCase = true) }

    /**
     * [names] are words to hide wherever they appear as a word (the account's display name): inside another word they are left, as `rue` is in
     * `true`. Names under three letters are ignored: they would hide too much, and so are the words the system uses itself.
     */
    fun clean(text: String, names: Collection<String> = emptyList(), strict: Boolean = false): String {
        var out = text
            .replace(steamId, "[steamid]")
            .replace(email) { match -> if (isFile(text, match)) match.value else "[email]" }
            .replace(mac, "[mac]")
            .replace(secretJson) { it.groupValues[1] + "[secret]" + it.groupValues[3] }
            .replace(secretPair) { it.groupValues[1] + "[secret]" }
            // A Steam session is one of these, and a game is given it: hidden wherever it shows.
            .replace(jwt, "[secret]")
            .replace(jwtOther) { match -> if (isJson(match.groupValues[1])) "[secret]" else match.value }
            .replace(longHex, "[hex]")
            .replace(steamIdHex, "[steamid]")
            .replace(steamIdBracket, "[steamid]")
            .replace(ipv4) { match -> if (match.value.startsWith("0.") || match.value == "127.0.0.1") match.value else "[ip]" }
            .replace(userFolder) { match -> (match.groupValues[1].ifEmpty { match.groupValues[2] }) + "[user]" }
        if (strict) out = strictly(out)
        names.map { it.trim() }.filter { it.length >= 3 && it.lowercase() !in commonWords }.distinct().forEach { name ->
            out = out.replace(Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE), "[name]")
        }
        return out
    }

    /**
     * What only a game's own log needs: it can hold anything. Every address of the internet, any form of credential (bearer, authorization, JWT, a token after a colon or a space, a secret
     * in a link), an identifier on a line that speaks of a user, an account or a player, a nickname or a name field, and the name of a Wi-Fi network.
     */
    private fun strictly(text: String): String {
        var out = text
            .replace(bearer) { it.groupValues[1] + " [secret]" }
            .replace(authorization) { it.groupValues[1] + "[secret]" }
            .replace(queryParam) { it.groupValues[1] + "[secret]" }
            .replace(secretColon) { it.groupValues[1] + "[secret]" }
            .replace(secretWord) { it.groupValues[1] + " [secret]" }
            .replace(ssid) { it.groupValues[1] + "[network]" }
            .replace(nameField) { it.groupValues[1] + "[name]" }
            .replace(publicIpv4) { match -> if (match.value.startsWith("0.") || match.value == "127.0.0.1") match.value else "[ip]" }
            .replace(ipv6) { match -> if (clockLike.matches(match.value) || match.value.none { it.isLetterOrDigit() }) match.value else "[ip]" }
        if (whoLine.containsMatchIn(out)) out = out.lineSequence().joinToString("\n") { line -> if (whoLine.containsMatchIn(line)) line.replace(opaqueId, "[id]") else line }
        return out
    }

    /** Whether [part], base64 for links, is the start of a JSON object. */
    private fun isJson(part: String): Boolean = runCatching {
        val whole = part.take(part.length / 4 * 4)
        val text = String(java.util.Base64.getUrlDecoder().decode(whole), Charsets.UTF_8)
        text.startsWith("{") && text.drop(1).trimStart().startsWith("\"")
    }.getOrDefault(false)

    /** Whether a match of the address pattern is a file or a path of the system: it follows a folder's slash, or ends like a file name. */
    private fun isFile(text: String, match: MatchResult): Boolean {
        val before = text.getOrNull(match.range.first - 1)
        return before == '/' || fileEndings.any { match.value.endsWith(it, ignoreCase = true) }
    }
}
