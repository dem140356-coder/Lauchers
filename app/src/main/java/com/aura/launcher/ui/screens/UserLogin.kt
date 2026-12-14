package com.aura.launcher.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import com.aura.launcher.data.FirebaseSyncManager
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.security.PinVault
import com.aura.launcher.ui.theme.AuraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Accounts live in Firebase under aura_users/<username>. Only a salted hash of the password is stored. */
private object UserAccounts {
    private val http = OkHttpClient()
    private val json = "application/json".toMediaType()

    private fun url(db: String, path: String, secret: String): String {
        val auth = if (secret.length > 20 && !secret.startsWith("AIza")) "?auth=$secret" else ""
        return "${db.trimEnd('/')}/$path.json$auth"
    }

    private fun call(request: Request): String = http.newCall(request).execute().use {
        if (!it.isSuccessful) error("Server error ${it.code}")
        it.body?.string().orEmpty()
    }

    fun clean(name: String) = name.trim().lowercase()
    fun validName(name: String) = clean(name).matches(Regex("[a-z0-9_]{3,20}"))

    suspend fun save(config: AuraConfig, name: String, password: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("password", PinVault.hash(password)).put("deviceId", "").toString()
            call(Request.Builder().url(url(config.firebaseDbUrl, "aura_users/${clean(name)}", config.firebaseApiKey))
                .put(body.toRequestBody(json)).build())
            "User '${clean(name)}' save ho gaya."
        }.getOrElse { "Save nahi hua: ${it.message}" }
    }

    suspend fun delete(config: AuraConfig, name: String): String = withContext(Dispatchers.IO) {
        runCatching {
            call(Request.Builder().url(url(config.firebaseDbUrl, "aura_users/${clean(name)}", config.firebaseApiKey))
                .delete().build())
            "User '${clean(name)}' delete ho gaya."
        }.getOrElse { "Delete nahi hua: ${it.message}" }
    }

    /** null = logged in; otherwise the reason. One account works on one phone only. */
    suspend fun login(db: String, name: String, password: String, deviceId: String, label: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val userUrl = url(db, "aura_users/${clean(name)}", "")
                val body = call(Request.Builder().url(userUrl).build()).trim()
                if (body == "null" || body.isEmpty()) return@runCatching "Username ya password galat hai."
                val user = JSONObject(body)
                if (!PinVault.verify(password, user.optString("password"))) return@runCatching "Username ya password galat hai."
                val bound = user.optString("deviceId")
                if (bound.isNotBlank() && bound != deviceId)
                    return@runCatching "Ye account doosre phone par chal raha hai. Admin se password reset karwayein."
                val device = url(db, "aura_devices/$deviceId", "")
                val old = call(Request.Builder().url(device).build()).trim()
                if (old.startsWith("{") && JSONObject(old).optString("status") == "blocked")
                    return@runCatching "Ye phone block hai."
                call(Request.Builder().url(userUrl)
                    .patch(JSONObject().put("deviceId", deviceId).toString().toRequestBody(json)).build())
                val entry = JSONObject().put("deviceId", deviceId).put("deviceLabel", "$label (${clean(name)})")
                    .put("status", "approved").put("lastSeen", System.currentTimeMillis())
                call(Request.Builder().url(device).patch(entry.toString().toRequestBody(json)).build())
                null
            }.getOrElse { "Login nahi hua. Internet aur server link check karein." }
        }
}

@Composable
fun UserLoginCard(savedDbUrl: String, deviceId: String, deviceLabel: String, onSuccess: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(name, "Username") { name = it }
        Field(password, "Password", secret = true) { password = it }
        if (savedDbUrl.isBlank()) Field(link, "Server link (admin se milega)") { link = it }
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val db = savedDbUrl.ifBlank { FirebaseSyncManager().parsePastedConfig(link)?.databaseUrl.orEmpty() }
                if (!db.startsWith("https://") || !UserAccounts.validName(name) || password.isBlank()) {
                    message = "Username, password aur server link sahi bharein."
                } else {
                    busy = true
                    scope.launch {
                        val problem = UserAccounts.login(db, name, password.trim(), deviceId, deviceLabel)
                        busy = false
                        if (problem == null) onSuccess(db) else message = problem
                    }
                }
            }
        ) { Text(if (busy) "Check ho raha hai..." else "Login") }
        if (message.isNotEmpty()) Text(message, color = AuraColors.Amber, fontSize = 12.sp)
    }
}

@Composable
fun UserAccountsCard(config: AuraConfig) {
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val ready = config.firebaseDbUrl.isNotBlank()

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("User Accounts (ID / Password)", color = Color.White, fontSize = 15.sp)
        if (!ready) Text("Pehle neeche Firebase connect karein.", color = AuraColors.Amber, fontSize = 11.sp)
        Field(name, "Username (a-z, 0-9, _)") { name = it }
        Field(password, "Password (kam az kam 6)") { password = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = ready, onClick = {
                if (!UserAccounts.validName(name) || password.trim().length < 6) message = "Username ya password chhota/galat hai."
                else scope.launch { message = UserAccounts.save(config, name, password.trim()) }
            }) { Text("Save") }
            OutlinedButton(enabled = ready && UserAccounts.validName(name) && password.isNotBlank(), onClick = {
                val text = "Aura AI Login\nUsername: ${UserAccounts.clean(name)}\nPassword: ${password.trim()}\n" +
                    "Server link: ${config.firebaseDbUrl}"
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "User ko bhejein"))
            }) { Text("Share") }
            TextButton(enabled = ready && UserAccounts.validName(name), onClick = {
                scope.launch { message = UserAccounts.delete(config, name) }
            }) { Text("Delete", color = AuraColors.Rose) }
        }
        if (message.isNotEmpty()) Text(message, color = AuraColors.Amber, fontSize = 11.sp)
    }
}

@Composable
private fun Field(value: String, label: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    )
}
