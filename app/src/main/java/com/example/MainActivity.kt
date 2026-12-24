package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.ui.ChitChatApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.ChitChatTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChitChatTheme {
                val firebaseAuth = remember { FirebaseAuth.getInstance() }
                var currentUser by remember {
                    mutableStateOf<FirebaseUser?>(firebaseAuth.currentUser)
                }

                DisposableEffect(firebaseAuth) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    firebaseAuth.addAuthStateListener(listener)
                    onDispose { firebaseAuth.removeAuthStateListener(listener) }
                }

                val user = currentUser
                if (user == null) {
                    AuthScreen(onAuthSuccess = { currentUser = firebaseAuth.currentUser })
                } else {
                    key(user.uid) {
                        ChitChatApp(
                            currentUser = user,
                            onSignedOut = { currentUser = null }
                        )
                    }
                }
            }
        }
    }
}
