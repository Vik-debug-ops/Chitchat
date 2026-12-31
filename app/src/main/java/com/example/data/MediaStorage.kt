package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class UploadedMedia(
    val path: String,
    val name: String,
    val mimeType: String,
    val size: Long
)

object MediaStorage {
    private const val SUPABASE_URL = "https://ndwmkmyhlozirclcuule.supabase.co"
    private const val SUPABASE_KEY = "sb_publishable_lIW163RzKnd70VEKp6MNOg_VOTSKyYT"
    private const val GATEWAY = "$SUPABASE_URL/functions/v1/chitchat-media-gateway"
    private const val BUCKET = "chitchat-media"

    suspend fun upload(
        context: Context,
        uri: Uri,
        chatId: String,
        firebaseToken: String
    ): UploadedMedia = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = queryName(context, uri) ?: uri.lastPathSegment ?: "attachment"
        val mime = resolver.getType(uri) ?: when (name.substringAfterLast('.', "").lowercase()) {
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "3gp", "3gpp" -> "audio/3gpp"
            else -> "application/octet-stream"
        }
        val size = querySize(context, uri)
            ?: throw IllegalArgumentException("This file provider does not report its size. Save the file on your device and select it again.")
        require(size in 1..(50L * 1024 * 1024)) {
            "File size must be between 1 byte and 50 MB"
        }

        val request = JSONObject()
            .put("action", "create-upload")
            .put("chatId", chatId)
            .put("filename", name)
            .put("contentType", mime)
            .put("size", size)

        val created = postGateway(request, firebaseToken)
        val path = created.getString("path")
        val signedUrl = created.getString("signedUrl")

        val connection = URL(signedUrl).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PUT"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(size)
            connection.setRequestProperty("Content-Type", mime)
            connection.setRequestProperty("apikey", SUPABASE_KEY)
            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not read selected file")
            input.use { source ->
                connection.outputStream.use { sink -> source.copyTo(sink) }
            }
            if (connection.responseCode !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }
                throw IllegalStateException("Upload failed: ${connection.responseCode} ${detail.orEmpty()}")
            }
        } finally {
            connection.disconnect()
        }
        UploadedMedia(path, name, mime, size)
    }

    suspend fun approveWebLogin(sessionId: String, firebaseToken: String) = withContext(Dispatchers.IO) {
        require(sessionId.matches(Regex("^[a-f0-9]{64}$"))) { "Invalid web login QR" }
        val connection = URL("https://ndwmkmyhlozirclcuule.supabase.co/functions/v1/chitchat-web-login").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $firebaseToken")
            connection.setRequestProperty("apikey", SUPABASE_KEY)
            val body = JSONObject().put("action", "approve-session").put("sessionId", sessionId)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Web login approval failed: HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun uploadStatusMedia(
        context: Context,
        uri: Uri,
        firebaseToken: String
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val isImage = mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")
        val isVideo = mime in setOf("video/mp4", "video/quicktime", "video/3gpp")
        require(isImage || isVideo) { "Choose a JPG, PNG, WEBP image or MP4/MOV video" }
        val name = queryName(context, uri) ?: "status-media"
        val size = querySize(context, uri)
            ?: throw IllegalArgumentException("Could not read the selected file size")
        require(size in 1..(30L * 1024 * 1024)) { "Status media must be 30 MB or smaller" }

        val created = postGateway(
            JSONObject().put("action", "create-status-upload")
                .put("filename", name).put("contentType", mime).put("size", size),
            firebaseToken
        )
        val connection = URL(created.getString("signedUrl")).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PUT"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(size)
            connection.setRequestProperty("Content-Type", mime)
            connection.setRequestProperty("apikey", SUPABASE_KEY)
            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not read selected media")
            input.use { source -> connection.outputStream.use { sink -> source.copyTo(sink) } }
            if (connection.responseCode !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }
                throw IllegalStateException("Status upload failed: HTTP ${connection.responseCode} ${detail.orEmpty()}")
            }
        } finally {
            connection.disconnect()
        }
        created.getString("publicUrl") to if (isVideo) "VIDEO" else "IMAGE"
    }

    suspend fun uploadProfilePhoto(
        context: Context,
        uri: Uri,
        firebaseToken: String
    ): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        require(mime in setOf("image/jpeg", "image/png", "image/webp")) {
            "Choose a JPG, PNG or WEBP image"
        }
        val name = queryName(context, uri) ?: "profile-photo"
        val size = querySize(context, uri)
            ?: throw IllegalArgumentException("Could not read the selected image size")
        require(size in 1..(5L * 1024 * 1024)) {
            "Profile photo must be 5 MB or smaller"
        }

        val created = postGateway(
            JSONObject()
                .put("action", "create-profile-upload")
                .put("filename", name)
                .put("contentType", mime)
                .put("size", size),
            firebaseToken
        )
        val signedUrl = created.getString("signedUrl")
        val connection = URL(signedUrl).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PUT"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(size)
            connection.setRequestProperty("Content-Type", mime)
            connection.setRequestProperty("apikey", SUPABASE_KEY)
            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not read selected image")
            input.use { source ->
                connection.outputStream.use { sink -> source.copyTo(sink) }
            }
            if (connection.responseCode !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }
                throw IllegalStateException("Profile photo upload failed: HTTP ${connection.responseCode} ${detail.orEmpty()}")
            }
        } finally {
            connection.disconnect()
        }
        created.getString("publicUrl")
    }

    suspend fun downloadUrl(path: String, chatId: String, firebaseToken: String): String =
        withContext(Dispatchers.IO) {
            val response = postGateway(
                JSONObject().put("action", "create-download")
                    .put("chatId", chatId).put("path", path),
                firebaseToken
            )
            response.getString("signedUrl")
        }

    suspend fun deleteUploadedMedia(path: String, chatId: String, firebaseToken: String) {
        withContext(Dispatchers.IO) {
            postGateway(
                JSONObject()
                    .put("action", "delete-upload")
                    .put("chatId", chatId)
                    .put("path", path),
                firebaseToken
            )
        }
    }

    private fun postGateway(body: JSONObject, firebaseToken: String): JSONObject {
        val connection = URL(GATEWAY).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $firebaseToken")
            connection.setRequestProperty("apikey", SUPABASE_KEY)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Media service failed: HTTP $code")
            }
            return JSONObject(raw)
        } finally {
            connection.disconnect()
        }
    }

    private fun querySize(context: Context, uri: Uri): Long? {
        val fromDescriptor = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()?.takeIf { it >= 0L }
        if (fromDescriptor != null) return fromDescriptor

        return context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
            } else null
        }
    }

    private fun queryName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.take(120)
    }
}
