package com.aura.launcher.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.aura.launcher.model.ContactEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves spoken or typed contact names (including Hindi/Hinglish nicknames like "Bhai", "Papa", "Mummy")
 * against the device's address book.
 */
class ContactsHelper(private val context: Context) {

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun findContacts(query: String): List<ContactEntry> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        val all = mutableListOf<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx)?.trim().orEmpty()
                val number = cursor.getString(numIdx)?.trim().orEmpty()
                if (name.isNotEmpty() && number.isNotEmpty()) {
                    all.add(ContactEntry(cursor.getString(idIdx), name, number))
                }
            }
        }

        val synonyms = expandKinshipAliases(cleanQuery)

        // Score matches: exact > startsWith > word boundary > contains
        return@withContext all
            .distinctBy { "${it.name.lowercase()}_${it.phoneNumber.filter { ch -> ch.isDigit() }}" }
            .mapNotNull { entry ->
                val lowerName = entry.name.lowercase()
                val score = synonyms.maxOfOrNull { term ->
                    when {
                        lowerName == term -> 100
                        lowerName.startsWith(term) -> 85
                        lowerName.split(" ", "_", "-").any { it == term } -> 80
                        lowerName.contains(term) -> 60
                        else -> 0
                    }
                } ?: 0
                if (score > 0) entry to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun expandKinshipAliases(term: String): List<String> {
        return when (term) {
            "bhai", "bhaiya", "bro", "brother" -> listOf(term, "bhai", "bhaiya", "brother", "bro")
            "mummy", "maa", "mom", "mother", "ammi" -> listOf(term, "mummy", "maa", "mom", "mother", "ammi")
            "papa", "dad", "father", "abbu" -> listOf(term, "papa", "dad", "father", "abbu")
            "didi", "behen", "sister", "sis" -> listOf(term, "didi", "behen", "sister", "sis")
            else -> listOf(term)
        }
    }
}
