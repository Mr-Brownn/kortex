package io.kortex.agents.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import io.kortex.tool.v2.ToolError
import io.kortex.tool.v2.ToolResult
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class LocationResult(val lat: Double, val lon: Double, val accuracy: Float?)

interface ContentPickerBridge {
    suspend fun pickContent(mimeType: String): Uri?
}

interface LocationBridge {
    suspend fun currentLocation(preferFine: Boolean = true): LocationResult?
}

interface CameraBridge {
    suspend fun captureImage(): Uri?
}

interface NotificationBridge {
    suspend fun showNotification(title: String, message: String, channelId: String): ToolResult<String>
}

interface SpeechBridge {
    suspend fun speechToText(language: String = "en-US"): ToolResult<String>
    suspend fun textToSpeech(text: String, language: String = "en-US"): ToolResult<String>
}

object AndroidToolBridgeRegistry {
    @Volatile var contentPicker: ContentPickerBridge? = null
    @Volatile var location: LocationBridge? = null
    @Volatile var camera: CameraBridge? = null
    @Volatile var notification: NotificationBridge? = null
    @Volatile var speech: SpeechBridge? = null

    fun install(
        contentPicker: ContentPickerBridge? = this.contentPicker,
        location: LocationBridge? = this.location,
        camera: CameraBridge? = this.camera,
        notification: NotificationBridge? = this.notification,
        speech: SpeechBridge? = this.speech,
    ) {
        this.contentPicker = contentPicker
        this.location = location
        this.camera = camera
        this.notification = notification
        this.speech = speech
    }
}

class SystemLocationBridge(private val context: Context) : LocationBridge {
    override suspend fun currentLocation(preferFine: Boolean): LocationResult? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = if (preferFine) {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        } else {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        }
        return providers.asSequence()
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull(Location::getTime)
            ?.let { LocationResult(it.latitude, it.longitude, it.accuracy) }
    }
}

class PlatformNotificationBridge(
    private val context: Context,
    private val smallIconResId: Int,
    private val defaultChannelName: String = "Kortex",
) : NotificationBridge {
    override suspend fun showNotification(title: String, message: String, channelId: String): ToolResult<String> {
        return try {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return ToolResult.Error(
                    ToolError.PermissionDenied(
                        "POST_NOTIFICATIONS permission is required on Android 13+",
                        emptyList(),
                    )
                )
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(channelId, defaultChannelName, NotificationManager.IMPORTANCE_DEFAULT)
                manager.createNotificationChannel(channel)
            }

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, channelId)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }

            val notification = builder
                .setSmallIcon(smallIconResId)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .build()

            manager.notify((System.currentTimeMillis() and 0x7fffffff).toInt(), notification)
            ToolResult.Success("Notification shown: $title")
        } catch (e: Exception) {
            ToolResult.Error(ToolError.Execution("Notification failed: ${e.message}", e))
        }
    }
}

class TextToSpeechBridge(private val context: Context) : SpeechBridge {
    override suspend fun speechToText(language: String): ToolResult<String> =
        ToolResult.Error(ToolError.Execution("Speech-to-text requires a host SpeechRecognizer bridge.", null))

    override suspend fun textToSpeech(text: String, language: String): ToolResult<String> {
        return suspendCancellableCoroutine { continuation ->
            var engine: android.speech.tts.TextToSpeech? = null
            engine = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
                if (status != android.speech.tts.TextToSpeech.SUCCESS) {
                    if (continuation.isActive) {
                        continuation.resume(ToolResult.Error(ToolError.Execution("TextToSpeech initialization failed", null)))
                    }
                    engine?.shutdown()
                    return@TextToSpeech
                }
                val result = engine?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "kortex-tts")
                if (continuation.isActive) {
                    if (result == android.speech.tts.TextToSpeech.SUCCESS) {
                        continuation.resume(ToolResult.Success("Speaking text"))
                    } else {
                        continuation.resume(ToolResult.Error(ToolError.Execution("TextToSpeech speak failed", null)))
                    }
                }
            }
            continuation.invokeOnCancellation { engine?.shutdown() }
        }
    }
}
