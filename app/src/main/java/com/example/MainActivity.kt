
package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {

    private val incomingCallIdState = mutableStateOf<String?>(null)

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

                val firebaseAuth = remember {
                    FirebaseAuth.getInstance()
                }

                var currentUser by remember {
                    mutableStateOf<FirebaseUser?>(firebaseAuth.currentUser)
                }

                val notificationPermissionLauncher =
                    rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        Log.d("ChitChat", "Notification permission granted: $granted")
                    }

                LaunchedEffect(currentUser?.uid) {
                    if (currentUser != null && Build.VERSION.SDK_INT >= 33) {
                        val permission = Manifest.permission.POST_NOTIFICATIONS

                        if (ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                permission
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(permission)
                        }
                    }
                }

                DisposableEffect(firebaseAuth) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }

                    firebaseAuth.addAuthStateListener(listener)

                    onDispose {
                        firebaseAuth.removeAuthStateListener(listener)
                    }
                }

                val user = currentUser

                LaunchedEffect(user?.uid) {
                    if (user != null) {
                        FirebaseMessaging.getInstance().token
                            .addOnSuccessListener { token ->
                                MyFirebaseMessagingService.saveToken(
                                    this@MainActivity,
                                    token
                                )
                            }
                            .addOnFailureListener { error ->
                                Log.e(
                                    "ChitChat",
                                    "FCM token registration failed",
                                    error
                                )
                            }
                    }
                }

                if (user == null) {
                    AuthScreen(
                        onAuthSuccess = {
                            currentUser = firebaseAuth.currentUser
                        }
                    )
                } else {
                    key(user.uid) {
                        ChitChatApp(
                            currentUser = user,
                            incomingCallId = incomingCallIdState.value,
                            onIncomingCallHandled = { incomingCallIdState.value = null },
                            onSignedOut = {
                                currentUser = null
                            }
                        )
                    }
                }
            }
        }
    }
}
