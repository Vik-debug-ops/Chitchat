package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.notifications.MyFirebaseMessagingService
import com.example.ui.ChitChatApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.ChitChatTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : FragmentActivity() {

    private val incomingCallIdState = mutableStateOf<String?>(null)
    private var appUnlocked = false
    private var appLockPromptShowing = false

    private fun appLockPreferences() =
        getSharedPreferences("chitchat_app_lock", MODE_PRIVATE)

    private fun authenticateBiometric(onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
        val availability = BiometricManager.from(this).canAuthenticate(authenticators)
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            val message = when (availability) {
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "Set up a fingerprint or face unlock in Android settings first."
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "This device does not have supported biometric hardware."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "Biometric hardware is temporarily unavailable."
                else -> "Biometric unlock is not available on this device."
            }
            onFailure(message)
            return
        }

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFailure(errString.toString())
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock ChitChat")
            .setSubtitle("Confirm your identity to continue")
            .setNegativeButtonText("Cancel")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(promptInfo)
    }

    private fun requestAppLock(enabled: Boolean, onResult: (Boolean) -> Unit) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid.isNullOrBlank()) {
            onResult(false)
            return
        }
        val key = "app_lock_enabled_$uid"
        if (!enabled) {
            appLockPreferences().edit().putBoolean(key, false).apply()
            appUnlocked = true
            onResult(true)
            return
        }
        if (appLockPromptShowing) {
            onResult(false)
            return
        }
        appLockPromptShowing = true
        authenticateBiometric(
            onSuccess = {
                appLockPromptShowing = false
                appUnlocked = true
                appLockPreferences().edit().putBoolean(key, true).apply()
                onResult(true)
            },
            onFailure = { message ->
                appLockPromptShowing = false
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                onResult(false)
            }
        )
    }

    private fun updatePresence(isOnline: Boolean) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("public_profiles").document(uid)
            .update(
                mapOf(
                    "online" to isOnline,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnFailureListener { error ->
                Log.w("ChitChat", "Presence update failed", error)
            }
    }

    override fun onResume() {
        super.onResume()
        updatePresence(true)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val enabled = appLockPreferences().getBoolean("app_lock_enabled_$uid", false)
        if (enabled && !appUnlocked && !appLockPromptShowing) {
            appLockPromptShowing = true
            authenticateBiometric(
                onSuccess = {
                    appLockPromptShowing = false
                    appUnlocked = true
                },
                onFailure = {
                    appLockPromptShowing = false
                    finish()
                }
            )
        }
    }

    override fun onStop() {
        updatePresence(false)
        super.onStop()
        if (!isChangingConfigurations) appUnlocked = false
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingCallIdState.value = intent.getStringExtra("incoming_call_id")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingCallIdState.value = intent?.getStringExtra("incoming_call_id")

        setContent {
            ChitChatTheme {
                val firebaseAuth = remember { FirebaseAuth.getInstance() }
                var currentUser by remember { mutableStateOf<FirebaseUser?>(firebaseAuth.currentUser) }

                val notificationPermissionLauncher =
                    rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        Log.d("ChitChat", "Notification permission granted: $granted")
                    }

                LaunchedEffect(currentUser?.uid) {
                    if (currentUser != null && Build.VERSION.SDK_INT >= 33) {
                        val permission = Manifest.permission.POST_NOTIFICATIONS
                        if (ContextCompat.checkSelfPermission(this@MainActivity, permission) != PackageManager.PERMISSION_GRANTED) {
                            notificationPermissionLauncher.launch(permission)
                        }
                    }
                }

                DisposableEffect(firebaseAuth) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                        if (auth.currentUser == null) appUnlocked = false
                    }
                    firebaseAuth.addAuthStateListener(listener)
                    onDispose { firebaseAuth.removeAuthStateListener(listener) }
                }

                val user = currentUser
                LaunchedEffect(user?.uid) {
                    if (user != null) {
                        FirebaseMessaging.getInstance().token
                            .addOnSuccessListener { token ->
                                MyFirebaseMessagingService.saveToken(this@MainActivity, token)
                            }
                            .addOnFailureListener { error ->
                                Log.e("ChitChat", "FCM token registration failed", error)
                            }
                    }
                }

                if (user == null) {
                    AuthScreen(onAuthSuccess = { currentUser = firebaseAuth.currentUser })
                } else {
                    key(user.uid) {
                        ChitChatApp(
                            currentUser = user,
                            incomingCallId = incomingCallIdState.value,
                            onIncomingCallHandled = { incomingCallIdState.value = null },
                            onSignedOut = { currentUser = null },
                            onAppLockToggle = { enabled, result -> requestAppLock(enabled, result) }
                        )
                    }
                }
            }
        }
    }
}
