package com.aura.launcher.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Fetches live information from the internet (search snippets & webpage summaries)
 * so Aura can answer real-time questions and handle "internet se ..." commands.
 */
class WebResearchTool {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun search(query: String): String = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val results = mutableListOf<String>()

        // 1. DuckDuckGo Instant Answer JSON API
        runCatching {
            val apiReq = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", "AuraLauncherAI/1.0")
                .build()
            client.newCall(apiReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val abstractText = json.optString("AbstractText").trim()
                    val answer = json.optString("Answer").trim()
                    if (answer.isNotEmpty()) results.add("Direct Answer: $answer")
                    if (abstractText.isNotEmpty()) results.add("Summary: $abstractText")
                    val topics = json.optJSONArray("RelatedTopics")
                    if (topics != null) {
                        for (i in 0 until minOf(topics.length(), 4)) {
                            val item = topics.optJSONObject(i) ?: continue
                            val text = item.optString("Text").trim()
                            if (text.isNotEmpty()) results.add("- $text")
                        }
                    }
                }
            }
        }

        // 2. Fallback/Enrich via DuckDuckGo HTML Lite snippets
        if (results.size < 2) {
            runCatching {
                val htmlReq = Request.Builder()
                    .url("https://html.duckduckgo.com/html/?q=$encoded")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()
                client.newCall(htmlReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val snippetRegex = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                        val titleRegex = Regex("""class="result__a"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                        val titles = titleRegex.findAll(html).map { cleanHtml(it.groupValues[1]) }.toList()
                        val snippets = snippetRegex.findAll(html).map { cleanHtml(it.groupValues[1]) }.toList()
                        for (i in 0 until minOf(4, snippets.size)) {
                            val title = titles.getOrNull(i).orEmpty()
                            val snippet = snippets[i]
                            if (snippet.isNotBlank()) {
                                results.add("• $title: $snippet")
                            }
                        }
                    }
                }
            }
        }

        if (results.isEmpty()) {
            "No live web snippets could be retrieved for '$query'. Check your internet connection."
        } else {
            results.joinToString("\n")
        }
    }

    suspend fun fetchPageText(url: String): String = withContext(Dispatchers.IO) {
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        runCatching {
            val req = Request.Builder()
                .url(normalized)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use "HTTP ${resp.code} while fetching $normalized"
                val html = resp.body?.string().orEmpty()
                val stripped = html
                    .replace(Regex("<script[^>]*>.*?</script>", RegexOption.DOT_MATCHES_ALL), " ")
                    .replace(Regex("<style[^>]*>.*?</style>", RegexOption.DOT_MATCHES_ALL), " ")
                cleanHtml(stripped).take(3500)
            }
        }.getOrElse { "Failed to fetch URL: ${it.message}" }
    }

    private fun cleanHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
