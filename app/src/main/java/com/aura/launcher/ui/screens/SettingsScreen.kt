package com.aura.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.model.AiProvider
import com.aura.launcher.model.AuraConfig
import com.aura.launcher.voice.GuestVoice
import com.aura.launcher.ui.theme.AuraColors

/**
 * Allows customizing User Name (shown on launcher), Assistant Name, AI Provider, API Key,
 * Voice TTS, and Background Service behavior.
 */
@Composable
fun SettingsScreen(
    config: AuraConfig,
    voiceEnrollStatus: String,
    onEnrollVoice: () -> Unit,
    onTestVoice: () -> Unit,
    onClearVoice: () -> Unit,
    onUpdateConfig: ((AuraConfig) -> AuraConfig) -> Unit,
    onBack: () -> Unit,
    guestVoices: List<GuestVoice> = emptyList(),
    phonePinSaved: Boolean = false,
    onAddGuestVoice: (String) -> Unit = {},
    onRemoveGuestVoice: (String) -> Unit = {},
    onSavePhonePin: (String) -> Unit = {},
    onClearPhonePin: () -> Unit = {}
) {
    var guestName by remember { mutableStateOf("") }
    var phonePin by remember { mutableStateOf("") }
    var userName by remember(config.userName) { mutableStateOf(config.userName) }
    var assistantName by remember(config.assistantName) { mutableStateOf(config.assistantName) }
    var apiKey by remember(config.apiKey) { mutableStateOf(config.apiKey) }
    var customModel by remember(config.customModel) { mutableStateOf(config.customModel) }
    var selectedProvider by remember(config.aiProvider) { mutableStateOf(config.aiProvider) }
    var savedBanner by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF005070E))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = "Personalize & AI Brain",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        com.aura.launcher.ui.components.HudThemePickerCard()

        LauncherToggleCard()

        // Identity Section
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Launcher Identity", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)

                OutlinedTextField(
                    value = userName,
                    onValueChange = { userName = it },
                    label = { Text("Your Name (shown when phone opens)") },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = assistantName,
                    onValueChange = { assistantName = it },
                    label = { Text("Assistant Name") },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // AI Provider Section
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("AI Brain Provider", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Choose Gemini, OpenAI, or Groq with your API key, or run Offline Smart Engine.",
                    color = AuraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                AiProvider.entries.forEach { provider ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedProvider = provider }
                            .padding(vertical = 2.dp)
                    ) {
                        RadioButton(
                            selected = selectedProvider == provider,
                            onClick = { selectedProvider = provider },
                            colors = RadioButtonDefaults.colors(selectedColor = AuraColors.Cyan)
                        )
                        Column {
                            Text(provider.displayName, color = AuraColors.TextPrimary, fontSize = 13.sp)
                            Text("Default: ${provider.defaultModel}", color = AuraColors.TextSecondary, fontSize = 10.sp)
                        }
                    }
                }

                if (selectedProvider != AiProvider.OFFLINE_ONLY) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("${selectedProvider.displayName} API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Custom Model (optional)") },
                        placeholder = { Text(selectedProvider.defaultModel) },
                        singleLine = true,
                        colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Behavior Toggles
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow(
                    title = "Voice Reply (Text-to-Speech)",
                    subtitle = "Aura speaks replies aloud like a human",
                    checked = config.ttsEnabled,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(ttsEnabled = checked) } }
                )
                ToggleRow(
                    title = "Continuous Talk Mode (Hands-Free)",
                    subtitle = "Automatically listens again after Aura finishes speaking",
                    checked = config.continuousTalkMode,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(continuousTalkMode = checked) } }
                )
                ToggleRow(
                    title = "Always-On Wake Word (\"${config.assistantName}\")",
                    subtitle = "Naam bolte hi lockscreen par bhi khul kar kaam kare",
                    checked = config.wakeWordEnabled,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(wakeWordEnabled = checked) } }
                )
                ToggleRow(
                    title = "Background Persistent Service",
                    subtitle = "Keep Aura ready in notification bar & after reboot",
                    checked = config.backgroundServiceEnabled,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(backgroundServiceEnabled = checked) } }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Owner Voice-Only Recognition (Voiceprint Biometric)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Owner Voice-Only Lock (Sirf Meri Awaaz)",
                    color = AuraColors.Cyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (config.ownerVoiceprintCsv.isNotBlank()) "Voiceprint Enrolled: READY"
                    else "Not Enrolled — Tap Enroll My Voice and speak for 2.2s",
                    color = if (config.ownerVoiceprintCsv.isNotBlank()) AuraColors.Emerald else AuraColors.Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                ToggleRow(
                    title = "Verify My Voice Before Commands",
                    subtitle = "Sirf aapki awaaz match hone par hi voice assistant chale",
                    checked = config.ownerVoiceLockEnabled,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(ownerVoiceLockEnabled = checked) } }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onEnrollVoice,
                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Enroll Voice", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onTestVoice,
                        enabled = config.ownerVoiceprintCsv.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Test Match", fontSize = 12.sp, color = AuraColors.Cyan)
                    }
                    if (config.ownerVoiceprintCsv.isNotBlank()) {
                        OutlinedButton(onClick = onClearVoice) {
                            Text("Reset", fontSize = 11.sp, color = AuraColors.Rose)
                        }
                    }
                }
                Text(
                    "Strictness: ${(config.voiceMatchThreshold * 100).toInt()}%",
                    color = AuraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Slider(
                    value = config.voiceMatchThreshold,
                    onValueChange = { v -> onUpdateConfig { it.copy(voiceMatchThreshold = v) } },
                    valueRange = 0.70f..0.95f,
                    colors = SliderDefaults.colors(thumbColor = AuraColors.Cyan, activeTrackColor = AuraColors.Cyan)
                )
                if (voiceEnrollStatus.isNotBlank()) {
                    Text(voiceEnrollStatus, color = AuraColors.Emerald, fontSize = 11.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Extra voices Aura may obey (Owner decides who)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Doosre Logon Ki Awaaz (Guests)", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Yahan jinki awaaz add karoge, Aura unki bhi sunega. Guest call/WhatsApp/unlock jaise sensitive kaam nahi kar sakta. Anjaan awaaz ignore hoti hai.",
                    color = AuraColors.TextSecondary,
                    fontSize = 11.sp
                )
                OutlinedTextField(
                    value = guestName,
                    onValueChange = { guestName = it },
                    label = { Text("Naam (e.g. Bhai)") },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onAddGuestVoice(guestName); guestName = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Is vyakti ki awaaz add karo (2.5s)", fontSize = 12.sp)
                }
                guestVoices.forEach { g ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(g.name, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { onRemoveGuestVoice(g.id) }) {
                            Text("Hatao", fontSize = 11.sp, color = AuraColors.Rose)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Voice unlock of the phone itself
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Voice Se Phone Unlock", color = AuraColors.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "\"Aura, mobile unlock karo\" sirf Owner ki verified awaaz par chalega. Iske liye Shizuku ya Root enable hona chahiye. PIN Android Keystore se encrypt hokar save hota hai.",
                    color = AuraColors.TextSecondary,
                    fontSize = 11.sp
                )
                Text(
                    if (phonePinSaved) "Phone PIN: SAVED" else "Phone PIN: not saved (swipe-lock ho to bhi chalega)",
                    color = if (phonePinSaved) AuraColors.Emerald else AuraColors.Amber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = phonePin,
                    onValueChange = { phonePin = it },
                    label = { Text("Phone screen-lock PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSavePhonePin(phonePin); phonePin = "" },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                        modifier = Modifier.weight(1f)
                    ) { Text("PIN save karo", fontSize = 12.sp) }
                    if (phonePinSaved) {
                        OutlinedButton(onClick = onClearPhonePin) {
                            Text("Hatao", fontSize = 11.sp, color = AuraColors.Rose)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                onUpdateConfig {
                    it.copy(
                        userName = userName,
                        assistantName = assistantName,
                        aiProvider = selectedProvider,
                        apiKey = apiKey,
                        customModel = customModel
                    )
                }
                savedBanner = true
            },
            colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(
                text = if (savedBanner) "Saved!" else "Save Settings",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = AuraColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = AuraColors.TextSecondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = AuraColors.Cyan)
        )
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AuraColors.Cyan,
    unfocusedBorderColor = AuraColors.CardBorder,
    focusedTextColor = AuraColors.TextPrimary,
    unfocusedTextColor = AuraColors.TextPrimary,
    focusedLabelColor = AuraColors.Cyan,
    unfocusedLabelColor = AuraColors.TextSecondary
)
