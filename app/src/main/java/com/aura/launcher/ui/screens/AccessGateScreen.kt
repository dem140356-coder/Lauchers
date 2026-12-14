package com.aura.launcher.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.launcher.model.RemoteAccessStatus
import com.aura.launcher.ui.theme.AuraColors

/**
 * Security Gate shown on unapproved devices. Prevents unauthorized usage until
 * the Owner approves the device via Approval Key, Remote Registry, or Owner PIN.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AccessGateScreen(
    deviceId: String,
    deviceLabel: String,
    remoteStatus: RemoteAccessStatus,
    ownerElsewhere: Boolean,
    onSubmitApprovalKey: (String) -> Boolean,
    onOwnerUnlock: (String, (Boolean, String) -> Unit) -> Unit,
    onRefreshRemote: () -> Unit,
    userLogin: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var showOwnerPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf("") }
    // Admin login is hidden: only revealed by long-pressing the lock icon, and never on a phone
    // when another phone is already the registered Owner.
    var ownerOptionRevealed by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF04060E), Color(0xFF0B1124), Color(0xFF04060E))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = AuraColors.CardGlass,
            border = BorderStroke(1.dp, AuraColors.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Locked",
                    tint = AuraColors.Cyan,
                    modifier = Modifier
                        .size(48.dp)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { if (!ownerElsewhere) ownerOptionRevealed = true }
                        )
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Owner Approval Required",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Yeh app protected hai. Bina Owner ki permission approval ke isey use nahi kiya ja sakta.",
                    color = AuraColors.TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                userLogin()
                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, AuraColors.Cyan.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("YOUR DEVICE ID", color = AuraColors.TextSecondary, fontSize = 10.sp)
                            Text(deviceId, color = AuraColors.Cyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(deviceLabel, color = AuraColors.TextSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("Device ID", deviceId))
                            feedback = "Device ID copied!"
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = AuraColors.Cyan)
                        }
                    }
                }

                if (remoteStatus == RemoteAccessStatus.BLOCKED) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "This device has been blocked by the Owner.",
                        color = AuraColors.Rose,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        val msg = "Aura AI Access Request\nDevice: $deviceLabel\nDevice ID: $deviceId\nPlease send my Approval Key."
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, msg)
                        }
                        context.startActivity(Intent.createChooser(share, "Send Request to Owner"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Violet),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Send Request to Owner", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text("Enter Owner Approval Key") },
                    placeholder = { Text("AURA-XXXX-XXXX-XXXX") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AuraColors.Cyan,
                        unfocusedBorderColor = AuraColors.CardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (!onSubmitApprovalKey(keyInput)) {
                                feedback = "Invalid Approval Key for Device $deviceId."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraColors.Cyan, contentColor = Color.Black),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Activate", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            onRefreshRemote()
                            feedback = "Checked remote approval status."
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Check Remote", color = AuraColors.TextPrimary, fontSize = 12.sp)
                    }
                }

                if (feedback.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(feedback, color = AuraColors.Amber, fontSize = 12.sp, textAlign = TextAlign.Center)
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (ownerOptionRevealed && !ownerElsewhere) {
                    TextButton(onClick = { pinInput = ""; pinError = ""; showOwnerPinDialog = true }) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = AuraColors.TextSecondary, modifier = Modifier.size(16.dp))
                        Text("  I am Owner (Admin PIN)", color = AuraColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showOwnerPinDialog && !ownerElsewhere) {
        AlertDialog(
            onDismissRequest = { showOwnerPinDialog = false },
            containerColor = Color(0xFF0E1528),
            title = { Text("Owner Admin Unlock", color = Color.White) },
            text = {
                Column {
                    Text(
                        "Enter Master Admin PIN to unlock this device as Owner.",
                        color = AuraColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it },
                        label = { Text("Admin PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AuraColors.Cyan,
                            unfocusedBorderColor = AuraColors.CardBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    if (pinError.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(pinError, color = AuraColors.Rose, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onOwnerUnlock(pinInput) { ok, msg ->
                        if (ok) {
                            showOwnerPinDialog = false
                        } else {
                            pinError = msg
                        }
                    }
                }) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOwnerPinDialog = false }) {
                    Text("Cancel", color = AuraColors.TextSecondary)
                }
            }
        )
    }
}
