package com.aura.launcher.voice

import android.content.Context
import com.aura.launcher.model.AuraConfig
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A person (other than the Owner) whose voice Aura is allowed to obey. */
data class GuestVoice(val id: String, val name: String, val csv: String)

/** Result of matching one utterance against every enrolled voice. */
data class SpeakerMatch(val isOwner: Boolean, val name: String, val similarity: Float)

/**
 * Multi-speaker registry: the Owner voiceprint stays in AuraConfig (ownerVoiceprintCsv),
 * extra people ("guests") are stored here so the Owner can add as many voices as they like.
 */
class GuestVoiceStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("aura_guest_voices", Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<GuestVoice> {
        val arr = runCatching { JSONArray(prefs.getString("guests", "[]")) }.getOrDefault(JSONArray())
        val out = mutableListOf<GuestVoice>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val csv = o.optString("csv")
            if (csv.isNotBlank()) out.add(GuestVoice(o.optString("id"), o.optString("name", "Guest"), csv))
        }
        return out
    }

    @Synchronized
    fun add(name: String, csv: String): GuestVoice {
        val guest = GuestVoice(UUID.randomUUID().toString().take(8), name.trim().ifBlank { "Guest" }.take(24), csv)
        save(list() + guest)
        return guest
    }

    @Synchronized
    fun remove(id: String) {
        save(list().filterNot { it.id == id })
    }

    private fun save(items: List<GuestVoice>) {
        val arr = JSONArray()
        items.take(12).forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("csv", it.csv))
        }
        prefs.edit().putString("guests", arr.toString()).apply()
    }
}

object SpeakerRegistry {

    fun hasAnyVoice(config: AuraConfig, guests: List<GuestVoice>): Boolean =
        SpeakerVerifier.parseVector(config.ownerVoiceprintCsv) != null || guests.isNotEmpty()

    /** Returns the best matching enrolled voice, or null when nobody enrolled matches (stranger). */
    fun match(
        config: AuraConfig,
        guests: List<GuestVoice>,
        embedding: FloatArray,
        verifier: SpeakerVerifier
    ): SpeakerMatch? {
        var best: SpeakerMatch? = null
        val threshold = config.voiceMatchThreshold

        SpeakerVerifier.parseVector(config.ownerVoiceprintCsv)?.let { owner ->
            val sim = verifier.cosineSimilarity(owner, embedding)
            if (sim >= threshold) best = SpeakerMatch(true, config.userName, sim)
        }
        for (g in guests) {
            val vec = SpeakerVerifier.parseVector(g.csv) ?: continue
            val sim = verifier.cosineSimilarity(vec, embedding)
            // A guest only wins over the owner when clearly closer, so the owner is never downgraded by a near-tie.
            val current = best
            if (sim >= threshold && (current == null || (!current.isOwner && sim > current.similarity) || sim > current.similarity + 0.03f)) {
                best = SpeakerMatch(false, g.name, sim)
            }
        }
        return best
    }
}
