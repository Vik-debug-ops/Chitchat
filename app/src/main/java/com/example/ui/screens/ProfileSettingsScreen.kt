package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.DisposableEffect
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.google.zxing.ResultPoint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UserPrivate
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.example.ui.components.UserAvatar
import com.example.ui.components.parseHexColor
import com.example.ui.theme.AvatarColorPalette

@Composable
fun ProfileSettingsScreen(
    profile: UserPrivate?,
    fallbackEmail: String?,
    fallbackPhoto: String?,
    fallbackName: String,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onSignOut: () -> Unit,
    onApproveWebLink: (String) -> Unit,
    userId: String,
    onUploadPhoto: (Uri) -> Unit,
    onAppLockToggle: (Boolean, (Boolean) -> Unit) -> Unit
) {
    BackHandler { onBack() }
    val context = androidx.compose.ui.platform.LocalContext.current
    var showQrScanner by remember { mutableStateOf(false) }
    var linkedDevices by remember { mutableStateOf<List<LinkedDevice>>(emptyList()) }
    var showLinkedDevices by remember { mutableStateOf(false) }
    var deviceActionError by remember { mutableStateOf<String?>(null) }
    var devicePendingRevoke by remember { mutableStateOf<LinkedDevice?>(null) }
    var showRevokeAllConfirmation by remember { mutableStateOf(false) }
    var isRevokingAllDevices by remember { mutableStateOf(false) }

    DisposableEffect(userId) {
        val registration: ListenerRegistration = FirebaseFirestore.getInstance()
            .collection("web_pairing")
            .whereEqualTo("uid", userId)
            .whereEqualTo("status", "linked")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    deviceActionError = "Could not load linked devices."
                } else {
                    linkedDevices = snapshot?.documents.orEmpty().map { document ->
                        LinkedDevice(
                            id = document.id,
                            label = document.getString("deviceLabel") ?: "Linked device",
                            browser = document.getString("browserLabel") ?: "Web browser",
                            linkedAt = document.getTimestamp("linkedAt")?.toDate()?.let { date ->
                                java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
                                    .format(date)
                            } ?: "Recently linked",
                            lastActiveAt = document.getTimestamp("lastActiveAt")?.toDate()?.let { date ->
                                java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
                                    .format(date)
                            } ?: "Activity not recorded"
                        )
                    }
                }
            }
        onDispose { registration.remove() }
    }
    var showCameraPermissionMessage by remember { mutableStateOf(false) }
    var cameraPermissionPermanentlyDenied by remember { mutableStateOf(false) }
    val cameraPermissionPreferences = remember {
        context.getSharedPreferences("chitchat_permissions", android.content.Context.MODE_PRIVATE)
    }
    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        showQrScanner = granted
        if (!granted) {
            val alreadyRequested = cameraPermissionPreferences.getBoolean("camera_requested", false)
            val activity = context as? Activity
            cameraPermissionPermanentlyDenied = alreadyRequested &&
                activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
            cameraPermissionPreferences.edit().putBoolean("camera_requested", true).apply()
        } else {
            cameraPermissionPermanentlyDenied = false
            cameraPermissionPreferences.edit().putBoolean("camera_requested", true).apply()
        }
        showCameraPermissionMessage = !granted
    }

    var displayName by remember(profile?.displayName) {
        mutableStateOf(profile?.displayName?.takeIf { it.isNotBlank() } ?: fallbackName)
    }
    var about by remember(profile?.about) {
        mutableStateOf(profile?.about ?: "Hey there! I am using ChitChat.")
    }
    var selectedColor by remember(profile?.avatarColor) {
        mutableStateOf(profile?.avatarColor ?: "#008069")
    }
    var lastSeenVisibility by remember(profile?.lastSeenVisibility) {
        mutableStateOf(profile?.lastSeenVisibility ?: "CONTACTS")
    }
    var readReceiptsEnabled by remember(profile?.readReceiptsEnabled) {
        mutableStateOf(profile?.readReceiptsEnabled ?: true)
    }
    var disappearingMessagesEnabled by remember(profile?.disappearingMessagesEnabled) {
        mutableStateOf(profile?.disappearingMessagesEnabled ?: false)
    }
    var appLockEnabled by remember(profile?.appLockEnabled) {
        mutableStateOf(profile?.appLockEnabled ?: false)
    }
    fun savePrivacyPreference(field: String, value: Any) {
        val firestore = FirebaseFirestore.getInstance()
        firestore.collection("users").document(userId)
            .update(field, value)
            .addOnFailureListener {
                deviceActionError = "Could not save privacy preference. Try again."
            }
        if (field == "readReceiptsEnabled") {
            firestore.collection("user_receipt_preferences").document(userId)
                .set(
                    mapOf(
                        "userId" to userId,
                        "readReceiptsEnabled" to value,
                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )
                )
                .addOnFailureListener {
                    deviceActionError = "Could not sync read-receipt preference. Try again."
                }
        }
        if (field == "lastSeenVisibility") {
            firestore.collection("user_presence").document(userId)
                .update(
                    mapOf(
                        "lastSeenVisibility" to value,
                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )
                )
                .addOnFailureListener {
                    deviceActionError = "Could not sync last-seen preference. Try again."
                }
        }
    }
    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val profilePhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedPhotoUri = uri
            onUploadPhoto(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text("Profile", style = MaterialTheme.typography.titleLarge)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Your profile",
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(16.dp))
                    UserAvatar(
                        name = displayName.ifBlank { fallbackName },
                        colorHex = selectedColor,
                        photoUrl = selectedPhotoUri?.toString() ?: profile?.photoUrl ?: fallbackPhoto,
                        size = 104.dp
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        displayName.ifBlank { fallbackName },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { profilePhotoPicker.launch("image/*") },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(if (isBusy) "Uploading photo..." else "Change profile photo")
                    }
                    Text(
                        "JPG, PNG or WEBP • up to 5 MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Link a device by QR code",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Scan on your laptop or tablet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                            ) {
                                showQrScanner = true
                            } else {
                                cameraPermission.launch(Manifest.permission.CAMERA)
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Scan QR code") }
                }
            }
            Spacer(Modifier.height(24.dp))

            Text(
                text = "Avatar accent color",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Start)
            )
            Spacer(Modifier.height(10.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(AvatarColorPalette) { hex ->
                    val isSelected = hex.equals(selectedColor, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hex))
                            .then(
                                if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                                else Modifier
                            )
                            .clickable { selectedColor = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White)
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            OutlinedTextField(
                value = displayName,
                onValueChange = { if (it.length <= 80) displayName = it },
                label = { Text("Display name") },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input")
            )
            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = about,
                onValueChange = { if (it.length <= 200) about = it },
                label = { Text("About") },
                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                supportingText = { Text("${about.length}/200") },
                maxLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_about_input")
            )

            val shownEmail = profile?.email ?: fallbackEmail
            if (!shownEmail.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Email,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Account email (private)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(shownEmail, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showLinkedDevices = !showLinkedDevices }
                    .height(60.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Linked devices", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Browsers connected to your account",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        linkedDevices.size.toString(),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = if (showLinkedDevices) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (showLinkedDevices) "Hide linked devices" else "Show linked devices",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (showLinkedDevices) {
            Spacer(Modifier.height(10.dp))
            if (linkedDevices.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("No linked web devices", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Scan the QR code above to link a browser.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                linkedDevices.forEach { device ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        "WEB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(device.label, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    device.browser,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Linked ${device.linkedAt}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Last active ${device.lastActiveAt}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    deviceActionError = null
                                    devicePendingRevoke = device
                                }
                            ) {
                                Text("Revoke", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            if (linkedDevices.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showRevokeAllConfirmation = true },
                    enabled = !isRevokingAllDevices,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(
                        if (isRevokingAllDevices) "Signing out devices..." else "Log out of all devices",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            deviceActionError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            }

            Text(
                "PRIVACY",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clickable {
                                lastSeenVisibility = when (lastSeenVisibility) {
                                    "EVERYONE" -> "CONTACTS"
                                    "CONTACTS" -> "NOBODY"
                                    else -> "EVERYONE"
                                }
                                savePrivacyPreference("lastSeenVisibility", lastSeenVisibility)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Last seen & online", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Who can see your activity",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            when (lastSeenVisibility) {
                                "EVERYONE" -> "Everyone"
                                "NOBODY" -> "Nobody"
                                else -> "My contacts"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Read receipts", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Let others see when you've read",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = readReceiptsEnabled,
                            onCheckedChange = {
                                readReceiptsEnabled = it
                                savePrivacyPreference("readReceiptsEnabled", it)
                            }
                        )
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Disappearing messages", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (disappearingMessagesEnabled) "Enabled for new conversations" else "Off",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = disappearingMessagesEnabled,
                            onCheckedChange = {
                                disappearingMessagesEnabled = it
                                savePrivacyPreference("disappearingMessagesEnabled", it)
                            }
                        )
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("App lock", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Require fingerprint or face unlock when reopening ChitChat",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = appLockEnabled,
                            onCheckedChange = { requested ->
                                onAppLockToggle(requested) { authenticated ->
                                    if (authenticated) {
                                        appLockEnabled = requested
                                        savePrivacyPreference("appLockEnabled", requested)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { onSave(displayName, about, selectedColor) },
                enabled = displayName.isNotBlank() && !isBusy,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_profile_button")
            ) {
                Text("Save profile")
            }

            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Sign out", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    devicePendingRevoke?.let { device ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { devicePendingRevoke = null },
            title = { Text("Revoke linked device?") },
            text = { Text("${device.label} will be signed out of ChitChat Web.") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        devicePendingRevoke = null
                        deviceActionError = null
                        FirebaseFirestore.getInstance().collection("web_pairing").document(device.id)
                            .update(mapOf("status" to "revoked", "revokedAt" to FieldValue.serverTimestamp()))
                            .addOnFailureListener {
                                deviceActionError = "Could not revoke this device. Try again."
                            }
                    }
                ) { Text("Revoke", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { devicePendingRevoke = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRevokeAllConfirmation) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRevokeAllConfirmation = false },
            title = { Text("Log out of all devices?") },
            text = {
                Text("All ${linkedDevices.size} linked web devices will be signed out. You can link them again by scanning a QR code.")
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showRevokeAllConfirmation = false
                        isRevokingAllDevices = true
                        deviceActionError = null
                        val firestore = FirebaseFirestore.getInstance()
                        val batch = firestore.batch()
                        linkedDevices.forEach { device ->
                            batch.update(
                                firestore.collection("web_pairing").document(device.id),
                                mapOf("status" to "revoked", "revokedAt" to FieldValue.serverTimestamp())
                            )
                        }
                        batch.commit()
                            .addOnSuccessListener { isRevokingAllDevices = false }
                            .addOnFailureListener {
                                isRevokingAllDevices = false
                                deviceActionError = "Could not sign out all devices. Try again."
                            }
                    },
                    enabled = !isRevokingAllDevices
                ) { Text("Log out all", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showRevokeAllConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showQrScanner) {
        CompactQrScannerDialog(
            onDismiss = { showQrScanner = false },
            onScanned = { value ->
                showQrScanner = false
                onApproveWebLink(value)
            }
        )
    }

    if (showCameraPermissionMessage) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCameraPermissionMessage = false },
            title = { Text("Camera permission needed") },
            text = {
                Text(
                    if (cameraPermissionPermanentlyDenied) {
                        "Camera access is blocked for ChitChat. Open app settings and allow Camera to scan a QR code."
                    } else {
                        "Allow camera access to scan the ChitChat Web QR code."
                    }
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showCameraPermissionMessage = false
                        if (cameraPermissionPermanentlyDenied) {
                            val settingsIntent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(settingsIntent)
                        } else {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    }
                ) {
                    Text(if (cameraPermissionPermanentlyDenied) "Open app settings" else "Allow camera")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showCameraPermissionMessage = false }
                ) {
                    Text("Not now")
                }
            }
        )
    }
}

@Composable
private fun CompactQrScannerDialog(
    onDismiss: () -> Unit,
    onScanned: (String) -> Unit
) {
    var scannerView by remember { mutableStateOf<DecoratedBarcodeView?>(null) }
    var hasScanned by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }

    DisposableEffect(scannerView) {
        scannerView?.resume()
        onDispose { scannerView?.pause() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 360.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Scan QR code", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Point your camera at the ChitChat Web QR code",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .size(208.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .align(Alignment.CenterHorizontally)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            DecoratedBarcodeView(context).apply {
                                scannerView = this
                                decodeContinuous(object : BarcodeCallback {
                                    override fun barcodeResult(result: BarcodeResult?) {
                                        val value = result?.text?.takeIf { it.isNotBlank() } ?: return
                                        if (!hasScanned) {
                                            hasScanned = true
                                            pause()
                                            post { onScanned(value) }
                                        }
                                    }

                                    override fun possibleResultPoints(resultPoints: List<ResultPoint>?) = Unit
                                })
                            }
                        },
                        update = { view ->
                            if (scannerView !== view) scannerView = view
                        }
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val corner = 30.dp.toPx()
                        val stroke = 4.dp.toPx()
                        val mint = Color(0xFFD9F2E6)
                        val width = size.width
                        val height = size.height
                        // Top-left
                        drawLine(mint, Offset(0f, corner), Offset(0f, 0f), stroke, cap = StrokeCap.Round)
                        drawLine(mint, Offset(0f, 0f), Offset(corner, 0f), stroke, cap = StrokeCap.Round)
                        // Top-right
                        drawLine(mint, Offset(width - corner, 0f), Offset(width, 0f), stroke, cap = StrokeCap.Round)
                        drawLine(mint, Offset(width, 0f), Offset(width, corner), stroke, cap = StrokeCap.Round)
                        // Bottom-left
                        drawLine(mint, Offset(0f, height - corner), Offset(0f, height), stroke, cap = StrokeCap.Round)
                        drawLine(mint, Offset(0f, height), Offset(corner, height), stroke, cap = StrokeCap.Round)
                        // Bottom-right
                        drawLine(mint, Offset(width - corner, height), Offset(width, height), stroke, cap = StrokeCap.Round)
                        drawLine(mint, Offset(width, height - corner), Offset(width, height), stroke, cap = StrokeCap.Round)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp).clip(CircleShape).clickable {
                        torchEnabled = !torchEnabled
                        if (torchEnabled) scannerView?.setTorchOn() else scannerView?.setTorchOff()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = if (torchEnabled) "Turn torch off" else "Turn torch on",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Torch", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text("Keep the code inside the frame. Linking starts automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) { Text("Cancel") }
            }
        }
    }
}

private data class LinkedDevice(
    val id: String,
    val label: String,
    val browser: String,
    val linkedAt: String,
    val lastActiveAt: String
)
