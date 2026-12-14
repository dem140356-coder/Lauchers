package com.aura.launcher.ai

import com.aura.launcher.control.ControlRouter
import com.aura.launcher.control.DeviceAction
import com.aura.launcher.model.AuraConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BrainResponse(
    val replyText: String,
    val actionTrace: List<String> = emptyList()
)

/**
 * Offline Hinglish + English natural-language command engine.
 * Works instantaneously with zero API key, and serves as a reliable fallback for Cloud LLMs.
 */
class OfflineCommandEngine(
    private val controlRouter: ControlRouter,
    private val webResearchTool: WebResearchTool
) {

    private fun parseTimerSeconds(lower: String): Int? {
        if (!(lower.contains("yaad") || lower.contains("remind") || lower.contains("timer"))) return null
        val m = Regex("""(\d+)\s*(second|sec|minute|min|mins|ghante|ghanta|hours|hour|hr)""").find(lower) ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: return null
        return when (m.groupValues[2]) {
            "second", "sec" -> n
            "minute", "min", "mins" -> n * 60
            else -> n * 3600
        }
    }

    suspend fun handle(input: String, config: AuraConfig): BrainResponse {
        val whole = input.trim()
        // "setting open karo aur usme app management open karo" is ONE destination, not two commands.
        val pieces = if (IntentParser.settingsPage(whole) != null) listOf(whole) else IntentParser.splitCompound(whole)
        if (pieces.size > 1) {
            val replies = mutableListOf<String>()
            val trace = mutableListOf<String>()
            for ((i, piece) in pieces.withIndex()) {
                val r = handleSingle(piece, config, previous = pieces.take(i))
                replies.add(r.replyText.lineSequence().firstOrNull().orEmpty())
                trace.addAll(r.actionTrace)
                kotlinx.coroutines.delay(900L)
            }
            return BrainResponse(replies.joinToString("\n"), trace)
        }
        return handleSingle(input.trim(), config, emptyList())
    }

    private suspend fun handleSingle(raw: String, config: AuraConfig, previous: List<String>): BrainResponse {
        val lower = raw.lowercase()
        val trace = mutableListOf<String>()

        // 1. Greetings & Identity
        if (lower in listOf("hi", "hello", "hey", "namaste", "salam", "assalamualaikum", "aura")) {
            return BrainResponse(
                "Ji ${config.userName}! Main ${config.assistantName} hoon. Boliye, call karna hai, app kholna hai, ya internet se kuch pata karna hai?"
            )
        }

        if (lower.contains("time kya") || lower.contains("what time") || lower == "time") {
            val timeStr = SimpleDateFormat("hh:mm a, EEEE dd MMM", Locale.getDefault()).format(Date())
            return BrainResponse("${config.userName}, abhi $timeStr ho rahe hain.")
        }

        if (lower.contains("theme") || lower.contains("rang badlo") || lower.contains("colour badlo") || lower.contains("color badlo")) {
            val named = com.aura.launcher.ui.theme.HudThemes.all.firstOrNull { t ->
                t.label.lowercase().split(" ").any { it.length > 3 && lower.contains(it) }
            }
            val t = named?.also { com.aura.launcher.ui.theme.HudThemeState.set(it) }
                ?: com.aura.launcher.ui.theme.HudThemeState.next()
            return BrainResponse("Theme ab '${t.label}' hai, ${config.userName}.")
        }

        // 1a. Uninstall and Android settings pages: handled on the phone, never searched on the internet.
        IntentParser.uninstallTarget(raw)?.let { target ->
            val res = controlRouter.execute(DeviceAction.UninstallApp(target), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }
        IntentParser.settingsPage(raw)?.let { page ->
            val res = controlRouter.execute(DeviceAction.OpenSettings(page), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }
        IntentParser.insideTarget(raw)?.let { item ->
            kotlinx.coroutines.delay(700L)
            var res = controlRouter.execute(DeviceAction.TapText(item), config)
            var scrolls = 0
            while (!res.success && scrolls < 4) {
                controlRouter.execute(DeviceAction.Scroll(down = true), config)
                kotlinx.coroutines.delay(600L)
                res = controlRouter.execute(DeviceAction.TapText(item), config)
                scrolls++
            }
            return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
        }

        // 1a-2. Everyday things that never need the internet.
        IntentParser.calculate(raw)?.let { return BrainResponse(it) }
        val quick: DeviceAction? = IntentParser.mediaKey(raw)?.let { DeviceAction.MediaKey(it) } ?: when {
            lower.contains("battery") -> DeviceAction.BatteryInfo
            lower.contains("recent") -> DeviceAction.SystemAction("recents")
            lower.contains("quick settings") -> DeviceAction.SystemAction("quick_settings")
            lower.contains("notification panel") -> DeviceAction.SystemAction("notifications")
            else -> null
        }
        if (quick != null) {
            val res = controlRouter.execute(quick, config)
            return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
        }
        if (lower.contains("date kya") || lower.contains("aaj ki date") || lower.contains("tarikh") || lower.contains("aaj kaun sa din")) {
            return BrainResponse("Aaj " + SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(Date()) + " hai.")
        }

        // 1b. Reminder / timer works offline too: "30 minute baad dawai yaad dilana", "5 min timer"
        parseTimerSeconds(lower)?.let { secs ->
            val res = controlRouter.execute(DeviceAction.SetTimer(secs, raw.take(40)), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 2. Call contact / phone number (Hinglish & English patterns)
        extractCallTarget(raw)?.let { target ->
            val res = controlRouter.execute(DeviceAction.CallContact(target), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 3. WhatsApp message
        extractWhatsApp(raw)?.let { (contact, msg) ->
            val res = controlRouter.execute(DeviceAction.SendWhatsApp(contact, msg), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 4. Flashlight / Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val enable = when {
                lower.contains("off") || lower.contains("band") || lower.contains("bujha") -> false
                lower.contains("on") || lower.contains("jala") || lower.contains("chalu") -> true
                else -> null
            }
            val res = controlRouter.execute(DeviceAction.ToggleFlashlight(enable), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 5. Wi-Fi & Bluetooth
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            val enable = !(lower.contains("off") || lower.contains("band"))
            val res = controlRouter.execute(DeviceAction.ToggleWifi(enable), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }
        if (lower.contains("bluetooth")) {
            val enable = !(lower.contains("off") || lower.contains("band"))
            val res = controlRouter.execute(DeviceAction.ToggleBluetooth(enable), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 6. Volume control
        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz")) {
            val dir = when {
                lower.contains("mute") || lower.contains("silent") || lower.contains("band") -> "mute"
                lower.contains("max") || lower.contains("full") -> "max"
                lower.contains("down") || lower.contains("kam") || lower.contains("low") -> "down"
                else -> "up"
            }
            val res = controlRouter.execute(DeviceAction.SetVolume(dir), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 7. YouTube play / search
        extractYouTubeQuery(raw)?.let { query ->
            val res = controlRouter.execute(DeviceAction.PlayYouTube(query), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 8. Alarm ("5 baje ka alarm laga do am ka", "alarm 6:30 pm")
        if (lower.contains("alarm")) {
            val parsed = extractAlarm(lower)
            if (parsed != null) {
                if (parsed.third) {
                    return BrainResponse("${config.userName}, ${parsed.first}:${"%02d".format(parsed.second)} baje ka alarm AM (subah) ka lagau ya PM (shaam/raat) ka?")
                }
                val res = controlRouter.execute(DeviceAction.SetAlarm(parsed.first, parsed.second), config)
                trace.add("[${res.engineUsed}] ${res.message}")
                return BrainResponse(res.message, trace)
            }
        }

        // 8b. Google search: "google par X search karo", "search karo X"
        val gq = extractGoogleQuery(raw)
        if (gq != null) {
            if (gq.isEmpty()) {
                return BrainResponse("${config.userName}, Google par kya search karun? Bolo.")
            }
            val res = controlRouter.execute(DeviceAction.SearchWebIntent(gq), config)
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse("Google par '$gq' search kar diya.", trace)
        }

        // 9. Notifications & Screen reader
        if (lower.contains("notification") || lower.contains("notifications")) {
            val res = controlRouter.execute(DeviceAction.ReadNotifications, config)
            trace.add("[${res.engineUsed}] ${res.message}")
            val reply = if (!res.data.isNullOrBlank()) "${res.message}\n\n${res.data}" else res.message
            return BrainResponse(reply, trace)
        }
        if (lower.contains("screen padh") || lower.contains("read screen") || lower.contains("screen par kya")) {
            val res = controlRouter.execute(DeviceAction.ReadScreen, config)
            trace.add("[${res.engineUsed}] ${res.message}")
            val reply = if (!res.data.isNullOrBlank()) "${res.message}\n\n${res.data}" else res.message
            return BrainResponse(reply, trace)
        }

        // 10. System navigation & Accessibility UI actions
        when {
            // "unlock phone" contains "lock phone": it must be caught first, or the phone gets locked.
            lower.contains("unlock") -> {
                return BrainResponse("${config.userName}, unlock ke liye Owner ki awaaz aur AI mode chahiye.")
            }
            lower.contains("lock my phone") ||
                lower.contains("lock phone") ||
                lower.contains("phone lock") ||
                lower.contains("mobile lock") ||
                lower.contains("lock screen") ||
                lower.contains("screen lock") ||
                lower.contains("phone band") ||
                lower.contains("screen band") ||
                lower.contains("taala lagao") ||
                lower == "lock" -> {
                val res = controlRouter.execute(DeviceAction.SystemAction("lock"), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower == "back" || lower.contains("back jao") || lower.contains("peeche") -> {
                val res = controlRouter.execute(DeviceAction.SystemAction("back"), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower == "home" || lower.contains("home jao") -> {
                val res = controlRouter.execute(DeviceAction.SystemAction("home"), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.contains("screenshot") -> {
                val res = controlRouter.execute(DeviceAction.SystemAction("screenshot"), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.contains("scroll down") || lower.contains("niche scroll") -> {
                val res = controlRouter.execute(DeviceAction.Scroll(down = true), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.contains("scroll up") || lower.contains("upar scroll") -> {
                val res = controlRouter.execute(DeviceAction.Scroll(down = false), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.startsWith("tap ") || lower.startsWith("click ") -> {
                val target = raw.substringAfter(" ").trim()
                val res = controlRouter.execute(DeviceAction.TapText(target), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.startsWith("type ") || lower.startsWith("likho ") -> {
                val txt = raw.substringAfter(" ").trim()
                val res = controlRouter.execute(DeviceAction.TypeText(txt), config)
                return BrainResponse(res.message, listOf("[${res.engineUsed}] ${res.message}"))
            }
            lower.startsWith("shell ") || lower.startsWith("cmd ") -> {
                val cmd = raw.substringAfter(" ").trim()
                val res = controlRouter.execute(DeviceAction.RunShell(cmd), config)
                val reply = if (!res.data.isNullOrBlank()) "${res.message}\n${res.data}" else res.message
                return BrainResponse(reply, listOf("[${res.engineUsed}] ${res.message}"))
            }
        }

        // 11. Open App ("open instagram", "whatsapp kholo", "chrome chalao")
        extractAppToOpen(raw)?.let { appName ->
            val res = controlRouter.execute(DeviceAction.OpenApp(appName), config)
            if (!res.success && res.message.startsWith("Could not find installed app")) {
                // Not on the phone: do it on the internet instead.
                val web = controlRouter.execute(DeviceAction.SearchWebIntent(appName), config)
                if (web.success) return BrainResponse("'$appName' phone me nahi mila, isliye internet par khol diya.", trace)
            }
            trace.add("[${res.engineUsed}] ${res.message}")
            return BrainResponse(res.message, trace)
        }

        // 12. The internet is used only when the user asks for it.
        if (!IntentParser.wantsWebSearch(raw) && !IntentParser.isQuestion(raw)) {
            return BrainResponse(
                "${config.userName}, ye command samajh nahi aayi. Internet par dhundhna ho to bolo 'net pe search karo ...'."
            )
        }
        val searchQuery = IntentParser.searchQuery(raw).ifEmpty { raw }
        trace.add("[Web] Searching internet for: $searchQuery")
        val webResult = webResearchTool.search(searchQuery)
        return BrainResponse(
            replyText = "Internet se yeh mila (${config.userName}):\n\n$webResult",
            actionTrace = trace
        )
    }

    private fun extractCallTarget(raw: String): String? {
        val lower = raw.lowercase()
        val hasCallKeyword = Regex("\\b(call|phone lagao|phone laga|dial|ring)\\b").containsMatchIn(lower)
        if (!hasCallKeyword) return null

        // "bhai ko call karo", "call bhai", "mummy ko phone lagao"
        val cleaned = raw
            .replace(Regex("(?i)\\b(please|plz|zara|abhi|karo|kardo|kar|do|lagao|laga|ring|dial|call|phone|ko|to|the)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifBlank { null }
    }

    private fun extractWhatsApp(raw: String): Pair<String, String>? {
        val lower = raw.lowercase()
        if (!lower.contains("whatsapp")) return null

        // Pattern: "whatsapp par bhai ko message bhejo hello" or "whatsapp ali hi there"
        val afterWa = raw.replace(Regex("(?i).*whatsapp\\s*(par|pe|on|to)?\\s*"), "").trim()
        val splitKeywords = listOf("message bhejo", "msg bhejo", "bhejo", "send", "message", "msg", "ko bolna", "ko likho")
        for (kw in splitKeywords) {
            val idx = afterWa.lowercase().indexOf(kw)
            if (idx > 0) {
                val contact = afterWa.substring(0, idx)
                    .replace(Regex("(?i)\\b(ko|to)\\b"), "")
                    .trim()
                val msg = afterWa.substring(idx + kw.length).trim()
                if (contact.isNotEmpty()) return contact to msg.ifEmpty { "Hi" }
            }
        }
        return null
    }

    private fun extractYouTubeQuery(raw: String): String? {
        val lower = raw.lowercase()
        if (!lower.contains("youtube") && !lower.contains("yt ")) return null
        if (lower.trim() in listOf("open youtube", "youtube", "youtube kholo")) return null
        val q = raw
            .replace(Regex("(?i)\\b(youtube|yt|par|pe|on|play|chalao|search|karo|video|song|open)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return q.ifBlank { null }
    }

    /** Returns (hour24, minute, needsAmPm). needsAmPm=true when 1..11 was said with no AM/PM hint. */
    private fun extractAlarm(lower: String): Triple<Int, Int, Boolean>? {
        val match = Regex("(\\d{1,2})(?:[:.](\\d{2}))?").find(lower.replace("a.m", "am").replace("p.m", "pm")) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        if (hour > 23 || minute > 59) return null
        val l = lower.replace("a.m", "am").replace("p.m", "pm")
        val isAm = Regex("\\b(am|subah|savere|morning|sawere)\\b").containsMatchIn(l)
        val isPm = Regex("\\b(pm|shaam|sham|raat|dopahar|evening|night|afternoon)\\b").containsMatchIn(l)
        if (hour >= 13) return Triple(hour, minute, false)
        return when {
            isPm && !isAm -> Triple(if (hour < 12) hour + 12 else hour, minute, false)
            isAm && !isPm -> Triple(if (hour == 12) 0 else hour, minute, false)
            hour == 0 -> Triple(0, minute, false)
            else -> Triple(hour, minute, hour in 1..11)
        }
    }

    /** null = not a search command, "" = search wanted but no query given. */
    private fun extractGoogleQuery(raw: String): String? {
        val lower = raw.lowercase()
        // "google pay kholo" is an app, not a search.
        if (!IntentParser.wantsWebSearch(raw) || !Regex("\\b(search|google|khoj)").containsMatchIn(lower)) return null
        if (lower.contains("youtube") || lower.contains("yt ")) return null
        val isOpenOnly = Regex("^(open |launch )?\\s*google( kholo| open| chalao| khol do)?\\s*$").matches(lower.trim())
        if (isOpenOnly) return null
        val q = raw
            .replace(Regex("(?i)\\b(google|search|khoj|karo|kardo|kar do|kar|par|pe|me|mein|on|for|ko|ke liye|kholo|khol|do|open|chalao|please|plz|zara|aur|and|phir|fir|then|internet|se)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return q
    }

    private fun extractAppToOpen(raw: String): String? {
        val lower = raw.lowercase()
        val hasOpen = listOf("open ", "launch ", "start ", "kholo", "chalao", "khol do").any { lower.contains(it) }
        if (!hasOpen) return null
        val app = raw
            .replace(Regex("(?i)\\b(open|launch|start|app|kholo|chalao|khol|do|karo|please)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return app.ifBlank { null }
    }
}
