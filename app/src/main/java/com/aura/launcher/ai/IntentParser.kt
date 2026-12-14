package com.aura.launcher.ai

/** Pure text understanding (no Android classes), so it can be tested on its own. */
object IntentParser {

    // ---- wake word ----------------------------------------------------------------------------

    private fun wakeRegex(assistantName: String): Regex {
        val base = assistantName.trim().lowercase().ifEmpty { "aura" }
        val names = if (base == "aura") listOf("aura", "ora", "aora", "aurora", "auraa", "orra", "oora", "aira", "ऑरा", "औरा", "ओरा") else listOf(base)
        val alt = names.joinToString("|") { Regex.escape(it) }
        // Whole word only: "restaurant" or "aurat" must never wake the phone.
        return Regex("(?i)(?<![\\p{L}\\p{N}])(?:(?:hey|hi|ok|okay|hello|are|arre)\\s+)?(?:$alt)(?![\\p{L}\\p{N}])")
    }

    fun containsWakeWord(text: String, assistantName: String): Boolean =
        wakeRegex(assistantName).containsMatchIn(text)

    /** The command spoken around the name: "Aura torch jalao" and "torch jalao Aura" both work. */
    fun commandAfterWake(text: String, assistantName: String): String {
        val m = wakeRegex(assistantName).find(text) ?: return ""
        val after = text.substring(m.range.last + 1).trim(' ', ',', '.', '!', '?')
        return after.ifEmpty { text.substring(0, m.range.first).trim(' ', ',', '.', '!', '?') }
    }

    // ---- lock the phone -----------------------------------------------------------------------
    // Whole sentence only, so "unlock" or "lock kaise kare" never locks the phone.
    private val LOCK = Regex(
        "(?i)^(please )?((mera |apna )?(phone|mobile|screen|फोन|मोबाइल) (ko )?)?(lock|लॉक)" +
            "( (ho ?ja(o|iye)?|kar ?(do|de|lo)?|karo|हो जाओ?|कर दो|करो))?( please)?$|^lock (my |the )?(phone|mobile|screen)$"
    )

    fun isLockCommand(text: String): Boolean = LOCK.matches(text.trim().trim('.', '!', '?', ',', '।').trim())

    // ---- web search only when asked -------------------------------------------------------------

    private val SEARCH_WORDS = Regex(
        "(?i)\\b(search|srch|google (par|pe|me|mein|karo|kar)|internet (se|par|pe|me|mein)|net (se|par|pe|me|mein)|" +
            "online (dekho|dhundo|check|pata)|web (par|pe|se)|khoj|khojo|news|khabar|weather|mausam)\\b"
    )

    fun wantsWebSearch(text: String): Boolean = SEARCH_WORDS.containsMatchIn(text)

    /** The words to look up, with the "search karo" style filler removed. */
    fun searchQuery(text: String): String = text
        .replace(
            Regex("(?i)\\b(google|internet|net|online|web|search|srch|khojo|khoj|dhundo|karke|karo|kardo|kar|do|par|pe|me|mein|se|on|for|ko|ke liye|kholo|khol|open|chalao|batao|bolo|please|plz|zara|aur|and|phir|fir)\\b"),
            " "
        )
        .replace(Regex("\\s+"), " ")
        .trim()

    // ---- questions, media keys, small sums (all work without the internet) ------------------------

    private val QUESTION = Regex("(?i)\\b(kya|kaun|kon|kab|kahan|kaha|kaise|kitna|kitne|kitni|kyun|kyu|what|who|when|where|how|why|price|rate|score|bhav|news|khabar|latest|taaza|result|match|qeemat|kimat|batao|ke baare|ke bare|aaj ka|aaj ki)\\b")

    fun isQuestion(text: String): Boolean = QUESTION.containsMatchIn(text)

    /** "next" / "previous" / "pause" / "play" for whatever is playing, else null. */
    fun mediaKey(text: String): String? {
        val t = text.lowercase().trim()
        val media = Regex("\\b(gaana|gana|song|music|video|track)\\b").containsMatchIn(t)
        return when {
            Regex("\\b(next|agla|agli)\\b").containsMatchIn(t) && media -> "next"
            Regex("\\b(previous|pichla|pichhla|pichli)\\b").containsMatchIn(t) && media -> "previous"
            Regex("\\b(pause|roko|rok do|stop)\\b").containsMatchIn(t) && (media || t == "pause") -> "pause"
            Regex("\\b(resume|play karo|chalu karo)\\b").containsMatchIn(t) && (media || t == "resume") -> "play"
            else -> null
        }
    }

    /** "25 guna 4", "100 plus 50 kitna hota hai" -> "25 × 4 = 100". Only one operation, else null. */
    fun calculate(text: String): String? {
        val t = text.lowercase()
            .replace(Regex("\\b(plus|jama|jod)\\b"), "+")
            .replace(Regex("\\b(minus|ghata)\\b"), "-")
            .replace(Regex("\\b(into|guna|times|multiply by)\\b|×|(?<=\\d)\\s*x\\s*(?=\\d)"), "*")
            .replace(Regex("\\b(divided by|divide by|bhaag|bhag)\\b|÷"), "/")
        val m = Regex("^\\s*(?:calculate\\s+)?(\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*(\\d+(?:\\.\\d+)?)\\s*(?:=|kitna.*|kya.*|\\?)?\\s*$").find(t) ?: return null
        val (a, op, b) = m.destructured
        val x = a.toDouble()
        val y = b.toDouble()
        val r = when (op) {
            "+" -> x + y
            "-" -> x - y
            "*" -> x * y
            else -> if (y == 0.0) return "Zero se divide nahi hota." else x / y
        }
        fun show(d: Double) = if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else "%.4f".format(java.util.Locale.US, d).trimEnd('0').trimEnd('.')
        val sign = mapOf("*" to "×", "/" to "÷")[op] ?: op
        return "${show(x)} $sign ${show(y)} = ${show(r)}"
    }

    // ---- uninstall -----------------------------------------------------------------------------

    private val UNINSTALL = Regex(
        "(?i)\\b(un ?install|delete (this |the )?app|app (ko )?(delete|remove|hata)|remove (this |the )?app)\\b"
    )

    private val CURRENT_APP_WORDS = setOf("", "es", "isse", "esko", "ye", "yeh", "is", "isko", "ise", "this", "current", "wala", "wali", "vala")

    /**
     * null = not an uninstall command; "" = "ye app" (the app used last); otherwise the app name.
     * Questions such as "app uninstall kaise karte hain" are not commands.
     */
    fun uninstallTarget(text: String): String? {
        if (!UNINSTALL.containsMatchIn(text)) return null
        if (Regex("(?i)\\b(kaise|kaisey|how to|how do|kyun|why|mat|don't|dont|nahi|nahin)\\b").containsMatchIn(text)) return null
        if (wantsWebSearch(text)) return null
        val rest = text.lowercase()
            .replace(Regex("\\b(un ?install|delete|remove|hata(o| do| de)?|app|application|karo|kardo|kerdo|krdo|kero|ker do|kar do|kar|ker|kr|do|de|please|plz|ko|the|my|mera|meri|phone|mobile|se|from)\\b"), " ")
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .split(Regex("\\s+"))
            .filter { it !in CURRENT_APP_WORDS }
        return rest.joinToString(" ")
    }

    // ---- Android settings pages -----------------------------------------------------------------

    /** Spoken phrase -> settings page key. More specific pages come first. */
    private val SETTINGS_PAGES: List<Pair<Regex, String>> = listOf(
        "app (management|manager|manage|info)|manage (apps?|applications?)|apps? settings?" to "apps",
        "developer( options?)?" to "developer",
        "accessibility" to "accessibility",
        "wi ?-?fi" to "wifi",
        "bluetooth" to "bluetooth",
        "display|brightness" to "display",
        "sound|ringtone|vibration" to "sound",
        "battery" to "battery",
        "storage" to "storage",
        "location|gps" to "location",
        "security|fingerprint|screen ?lock" to "security",
        "date|time zone" to "date",
        "language|keyboard" to "language",
        "about( phone)?|software info" to "about",
        "notifications?" to "notifications",
        "mobile (data|network)|data usage|sim" to "network",
        "hotspot|tethering" to "hotspot",
        "airplane|flight mode" to "airplane",
        "nfc" to "nfc"
    ).map { Regex("(?i)\\b(?:${it.first})\\b") to it.second }

    private val OPEN_WORDS = Regex("(?i)\\b(open|kholo|khol|kholna|jao|jaao|le chalo|dikhao|launch)\\b")
    private val SETTINGS_WORD = Regex("(?i)\\bsettings?\\b")

    /**
     * "setting open karo aur usme app management open karo" -> "apps".
     * "settings kholo" -> "main". null = not a settings command.
     */
    fun settingsPage(text: String): String? {
        if (!OPEN_WORDS.containsMatchIn(text) || wantsWebSearch(text)) return null
        val hasSettings = SETTINGS_WORD.containsMatchIn(text)
        val page = SETTINGS_PAGES.firstOrNull { it.first.containsMatchIn(text) }?.second
        if (page == "apps" && (hasSettings || Regex("(?i)app (management|manager)|manage (apps?|applications?)").containsMatchIn(text))) return "apps"
        if (!hasSettings) return null
        if (page != null) return page
        // Anything else after "settings" is left to the step-by-step agent.
        val extra = text.lowercase()
            .replace(SETTINGS_WORD, " ")
            .replace(OPEN_WORDS, " ")
            .replace(Regex("\\b(karo|kar do|kardo|kerdo|krdo|ker do|please|plz|phone|mobile|ki|ka|ke|the|do|de|zara|app)\\b"), " ")
            .trim()
        return if (extra.isEmpty()) "main" else null
    }

    // ---- compound commands ----------------------------------------------------------------------

    private val ACTION_WORDS = Regex(
        "(?i)\\b(search|kholo|khol|open|chalao|call|alarm|play|torch|flashlight|lock|wifi|bluetooth|volume|screenshot|message|whatsapp|yaad|timer|google|youtube|uninstall|back|home|scroll)\\b"
    )

    /** "torch jalao aur youtube kholo" -> two commands. */
    fun splitCompound(raw: String): List<String> {
        val hard = Regex("(?i)\\s+(?:aur phir|aur fir|and then|uske baad|phir|fir|then)\\s+")
        return raw.split(hard).flatMap { part ->
            val soft = Regex("(?i)\\s+(?:aur|and)\\s+").find(part) ?: return@flatMap listOf(part)
            val left = part.substring(0, soft.range.first)
            val right = part.substring(soft.range.last + 1)
            if (ACTION_WORDS.containsMatchIn(left) && ACTION_WORDS.containsMatchIn(right)) listOf(left, right)
            else listOf(part)
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** "usme display open karo" -> "display": tap that item on the screen that is already open. */
    fun insideTarget(text: String): String? {
        val m = Regex("(?i)^\\s*(?:us ?me(?:in)?|uske andar|is ?me(?:in)?|andar)\\s+(.+)$").find(text) ?: return null
        val t = m.groupValues[1]
            .replace(Regex("(?i)\\b(open|kholo|khol|karo|kardo|kar do|do|de|par|pe|click|tap|jao|wala|option|please)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return t.ifEmpty { null }
    }
}
