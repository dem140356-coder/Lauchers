package com.aura.launcher.ai

import com.aura.launcher.model.AiProvider
import com.aura.launcher.model.AuraConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LlmStepResponse(
    val toolCalls: List<ToolCall> = emptyList(),
    val finalReply: String = "",
    /** false = the model wants to see the result of its actions (fresh screen) and continue. */
    val done: Boolean = true
) {
    data class ToolCall(val tool: String, val args: JSONObject)
}

/**
 * Multi-provider LLM client (Google Gemini, OpenAI, Groq) that returns structured
 * JSON tool-calling plans so Aura can act autonomously on the device and web.
 */
class AiApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun requestPlan(
        config: AuraConfig,
        systemPrompt: String,
        conversationTurns: List<Pair<String, String>>
    ): Result<LlmStepResponse> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("API key is empty"))
        }
        val model = config.customModel.ifBlank { config.aiProvider.defaultModel }

        runCatching {
            val rawText = when (config.aiProvider) {
                AiProvider.GEMINI -> withModelFallback(config, model) {
                    callGemini(config.apiKey, it, systemPrompt, conversationTurns)
                }
                AiProvider.OPENAI -> callOpenAiCompatible(
                    url = "https://api.openai.com/v1/chat/completions",
                    apiKey = config.apiKey,
                    model = model,
                    systemPrompt = systemPrompt,
                    turns = conversationTurns
                )
                AiProvider.GROQ -> callOpenAiCompatible(
                    url = "https://api.groq.com/openai/v1/chat/completions",
                    apiKey = config.apiKey,
                    model = model,
                    systemPrompt = systemPrompt,
                    turns = conversationTurns
                )
                AiProvider.OFFLINE_ONLY -> throw IllegalStateException("Offline mode selected")
            }
            parseLlmJson(rawText)
        }
    }

    /** A retired model answers 404: try the other Flash models unless the user picked one by hand. */
    private fun <T> withModelFallback(config: AuraConfig, model: String, call: (String) -> T): T {
        val others = if (config.customModel.isBlank()) listOf("gemini-3.8-flash", "gemini-2.5-flash") else emptyList()
        var failure: Throwable? = null
        for (m in listOf(model) + others) {
            val result = runCatching { call(m) }
            if (result.isSuccess) return result.getOrThrow()
            failure = result.exceptionOrNull()
            if (listOf("404", "429", "500", "503").none { failure?.message?.contains(it) == true }) break
        }
        throw failure!!
    }

    /**
     * Speech-to-text through Gemini (inline WAV audio). Only used for utterances whose speaker was already
     * verified on-device, so strangers' audio never leaves the phone.
     */
    suspend fun transcribeAudio(config: AuraConfig, wav: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        if (config.aiProvider != AiProvider.GEMINI || config.apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Gemini API key required for voice transcription"))
        }
        runCatching {
            val model = config.customModel.ifBlank { config.aiProvider.defaultModel }
            val prompt = "Transcribe this short voice command exactly as spoken. The speaker mixes Hindi and English (Hinglish): " +
                "write Hindi words in Roman letters (e.g. \"mobile lock karo\", \"claude open karo\"). " +
                "The assistant is called \"${config.assistantName}\"; spell that name exactly like this. " +
                "Output ONLY the transcript, nothing else. If there is no clear human speech, output exactly: NO_SPEECH"
            val parts = JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", "audio/wav")
                            .put("data", android.util.Base64.encodeToString(wav, android.util.Base64.NO_WRAP))
                    )
                )
            val payload = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", JSONObject().put("temperature", 0.0))
            withModelFallback(config, model) { m ->
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent"
                val req = Request.Builder().url(url).header("x-goog-api-key", config.apiKey.trim())
                    .post(payload.toString().toRequestBody(jsonMediaType)).build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Gemini audio HTTP ${resp.code}")
                    JSONObject(body).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                        .getString("text").trim()
                }
            }
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        turns: List<Pair<String, String>>
    ): String {
        val contents = JSONArray()
        for ((role, text) in turns) {
            val geminiRole = if (role == "assistant") "model" else "user"
            contents.put(
                JSONObject().apply {
                    put("role", geminiRole)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            })
            put("contents", contents)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.4)
                put("responseMimeType", "application/json")
                // Flash-Lite: no long "thinking", so voice commands answer quickly.
                if (model.startsWith("gemini-3") && model.contains("lite"))
                    put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val req = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(friendlyHttpError("Gemini", resp.code, body))
            val json = JSONObject(body)
            return json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        }
    }

    private fun callOpenAiCompatible(
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        turns: List<Pair<String, String>>
    ): String {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            for ((role, text) in turns) {
                put(JSONObject().put("role", role).put("content", text))
            }
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.4)
            put("response_format", JSONObject().put("type", "json_object"))
        }

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(friendlyHttpError("AI", resp.code, body))
            val json = JSONObject(body)
            return json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    /** Short Hinglish reason instead of a raw JSON dump (never contains the key). */
    private fun friendlyHttpError(who: String, code: Int, body: String): String {
        val hint = when (code) {
            400 -> "request ya API key galat hai (key dobara paste karo)"
            401, 403 -> "API key valid nahi ya is model ki permission nahi (Settings me key check karo)"
            404 -> "model ka naam galat hai (Settings me Custom Model khaali chhodo)"
            429 -> "quota/limit khatam, thodi der baad try karo"
            in 500..599 -> "server abhi busy hai"
            else -> "error"
        }
        val msg = runCatching { JSONObject(body).getJSONObject("error").optString("message") }.getOrDefault("")
            .take(90)
        return "$who HTTP $code: $hint" + if (msg.isNotBlank()) " [$msg]" else ""
    }

    private fun parseLlmJson(rawText: String): LlmStepResponse {
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val obj = runCatching { JSONObject(cleaned) }.getOrNull()
            ?: runCatching {
                // Model wrapped the JSON in extra text -> take the outermost {...}
                val start = cleaned.indexOf('{')
                val end = cleaned.lastIndexOf('}')
                if (start >= 0 && end > start) JSONObject(cleaned.substring(start, end + 1)) else null
            }.getOrNull()
            ?: return LlmStepResponse(finalReply = rawText.trim())

        val reply = obj.optString("reply", "").trim()
        val actionsArr = obj.optJSONArray("actions") ?: JSONArray()
        val calls = mutableListOf<LlmStepResponse.ToolCall>()
        for (i in 0 until actionsArr.length()) {
            val item = actionsArr.optJSONObject(i) ?: continue
            val tool = item.optString("tool").trim()
            val args = item.optJSONObject("args") ?: JSONObject()
            if (tool.isNotEmpty()) {
                calls.add(LlmStepResponse.ToolCall(tool, args))
            }
        }
        return LlmStepResponse(toolCalls = calls, finalReply = reply, done = obj.optBoolean("done", true))
    }
}
