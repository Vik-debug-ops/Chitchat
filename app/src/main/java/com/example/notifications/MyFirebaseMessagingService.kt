package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.security.MessageDigest

class MyFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val MESSAGE_CHANNEL_ID = "chitchat_messages"
        private const val CALL_CHANNEL_ID = "chitchat_calls"

        fun saveToken(context: Context, token: String) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
            val tokenId = MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val tokenData = hashMapOf(
                "token" to token,
                "platform" to "android",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            FirebaseFirestore.getInstance()
                .collection("users").document(uid)
                .collection("fcmTokens").document(tokenId)
                .set(tokenData)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        saveToken(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data["type"] == "incoming_call") {
            val caller = data["callerName"]?.takeIf { it.isNotBlank() } ?: "ChitChat user"
            val callType = if (data["callType"] == "VIDEO") "Video" else "Voice"
            showNotification(
                title = "$callType call",
                body = "$caller is calling you",
                channelId = CALL_CHANNEL_ID,
                notificationId = data["callId"]?.hashCode() ?: System.currentTimeMillis().toInt(),
                callId = data["callId"]
            )
            return
        }

        val title = data["title"] ?: message.notification?.title ?: "New Message"
        val body = data["body"] ?: message.notification?.body
            ?: "You have received a new message."
        showNotification(title, body, MESSAGE_CHANNEL_ID, System.currentTimeMillis().toInt())
    }

    private fun showNotification(
        title: String,
        body: String,
        channelId: String,
        notificationId: Int,
        callId: String? = null
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        createNotificationChannels()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            callId?.let { putExtra("incoming_call_id", it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val isCall = channelId == CALL_CHANNEL_ID
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (isCall) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (isCall) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        NotificationManagerCompat.from(this).notify(notificationId, notification)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(MESSAGE_CHANNEL_ID, "Chat Messages", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Notifications for new ChitChat messages" }
        )
        manager.createNotificationChannel(
            NotificationChannel(CALL_CHANNEL_ID, "Incoming Calls", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Alerts for incoming ChitChat voice and video calls" }
        )
    }
}
