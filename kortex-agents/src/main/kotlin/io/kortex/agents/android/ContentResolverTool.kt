package io.kortex.agents.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import io.kortex.tool.v2.*
import kotlinx.serialization.Serializable
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/* ═════════════════════════════════════════════════════════════════════════
 *  ContentResolverTool — read selected documents/images via Android SAF
 * ═════════════════════════════════════════════════════════════════════════ */

class ContentResolverTool(
    context: Context,
    private val contentPickerBridge: ContentPickerBridge? = AndroidToolBridgeRegistry.contentPicker,
) : KortexTool<
    ContentResolverTool.Args,
    Uri
>(
    meta = ToolMetadata(
        name = "content_resolver",
        description = "Opens Android Storage Access Framework (SAF) picker to let the user select a document or image, then returns its URI.",
        category = ToolCategory.STORAGE,
        risk = ToolRisk.LOW,
        estimatedLatencyMs = 3000L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    @Serializable
    data class Args(val mimeType: String = "*/*")

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<Uri> {
        val bridge = contentPickerBridge ?: return missingBridge("ContentPickerBridge")
        val uri = bridge.pickContent(args.mimeType)
        return if (uri != null) ToolResult.Success(uri) else ToolResult.Cancelled("No content selected")
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  FileTool — app-private files, scoped storage safe
 * ═════════════════════════════════════════════════════════════════════════ */

class FileTool(private val context: Context) : KortexTool<
    FileTool.Args,
    String
>(
    meta = ToolMetadata(
        name = "file",
        description = "Read or write app-private files. Scoped storage safe.",
        category = ToolCategory.STORAGE,
        risk = ToolRisk.LOW,
        estimatedLatencyMs = 100L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    @Serializable
    data class Args(
        val action: FileAction,
        val relativePath: String,
        val content: String? = null,
    )

    @Serializable
    enum class FileAction { READ, WRITE, DELETE, LIST }

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<String> {
        return try {
            when (args.action) {
                FileAction.READ -> {
                    val fileName = validatePrivateFileName(args.relativePath)
                    val text = context.openFileInput(fileName).bufferedReader().use { it.readText() }
                    ToolResult.Success(text)
                }
                FileAction.WRITE -> {
                    val fileName = validatePrivateFileName(args.relativePath)
                    context.openFileOutput(fileName, Context.MODE_PRIVATE).bufferedWriter().use {
                        it.write(args.content ?: "")
                    }
                    ToolResult.Success("Written $fileName")
                }
                FileAction.DELETE -> {
                    val fileName = validatePrivateFileName(args.relativePath)
                    val deleted = context.deleteFile(fileName)
                    ToolResult.Success(if (deleted) "Deleted" else "Not found")
                }
                FileAction.LIST -> {
                    val files = context.filesDir.listFiles()?.map { it.name }?.joinToString("\n") ?: ""
                    ToolResult.Success(files)
                }
            }
        } catch (e: Exception) {
            ToolResult.Error(ToolError.Execution("FileTool failed: ${e.message}", e))
        }
    }

    private fun validatePrivateFileName(name: String): String {
        require(name.isNotBlank()) { "File name must not be blank" }
        require('/' !in name && '\\' !in name) { "Only app-private file names are supported, not paths" }
        require(name != "." && name != "..") { "Invalid file name" }
        return name
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  LocationTool — current/coarse location with permission gating
 * ═════════════════════════════════════════════════════════════════════════ */

class LocationTool(
    private val context: Context,
    private val locationBridge: LocationBridge = AndroidToolBridgeRegistry.location ?: SystemLocationBridge(context),
) : KortexTool<
    Unit,
    LocationResult
>(
    meta = ToolMetadata(
        name = "location",
        description = "Returns current device location (coarse or fine). Requires location permission.",
        category = ToolCategory.LOCATION,
        risk = ToolRisk.MEDIUM,
        permissions = setOf(KortexPermissions.ACCESS_FINE_LOCATION, KortexPermissions.ACCESS_COARSE_LOCATION),
        estimatedLatencyMs = 3000L,
    ),
    schema = NoArgsSchema
) {
    override suspend fun run(args: Unit, ctx: ToolExecutionContext): ToolResult<LocationResult> {
        val location = locationBridge.currentLocation(preferFine = true)
        return if (location != null) {
            ToolResult.Success(location)
        } else {
            ToolResult.Error(ToolError.Execution("No current or last-known location is available.", null))
        }
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  IntentTool — open maps, browser, email, share sheet
 * ═════════════════════════════════════════════════════════════════════════ */

class IntentTool(private val context: Context) : KortexTool<
    IntentTool.Args,
    String
>(
    meta = ToolMetadata(
        name = "intent",
        description = "Fire Android Intents to open maps, browser, email, dialer, or share sheet.",
        category = ToolCategory.SYSTEM,
        risk = ToolRisk.MEDIUM,
        requiresHumanApproval = true,
        approvalPrompt = "This tool will open another Android app. Proceed?",
        estimatedLatencyMs = 200L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    @Serializable
    data class Args(
        val action: IntentAction,
        val uri: String? = null,
        val text: String? = null,
        val subject: String? = null,
        val recipient: String? = null,
    )

    @Serializable
    enum class IntentAction {
        OPEN_BROWSER, OPEN_MAPS, SEND_EMAIL, DIAL_NUMBER, SHARE_TEXT, OPEN_SETTINGS
    }

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<String> {
        return try {
            val intent = when (args.action) {
                IntentAction.OPEN_BROWSER -> {
                    val uri = requireUri(args.uri, allowedSchemes = setOf("http", "https"))
                    Intent(Intent.ACTION_VIEW, uri)
                }
                IntentAction.OPEN_MAPS -> {
                    val query = requireText(args.uri, "Map query")
                    val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
                    Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
                }
                IntentAction.SEND_EMAIL -> Intent(Intent.ACTION_SENDTO).apply {
                    val recipient = requireText(args.recipient, "Email recipient")
                    require('@' in recipient) { "Email recipient must look like an email address" }
                    data = Uri.parse("mailto:$recipient")
                    putExtra(Intent.EXTRA_SUBJECT, args.subject)
                    putExtra(Intent.EXTRA_TEXT, args.text)
                }
                IntentAction.DIAL_NUMBER -> {
                    val number = requireText(args.uri, "Phone number")
                    require(number.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }) {
                        "Phone number contains unsupported characters"
                    }
                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                }
                IntentAction.SHARE_TEXT -> Intent(Intent.ACTION_SEND).apply {
                    val text = requireText(args.text, "Share text")
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                IntentAction.OPEN_SETTINGS -> Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult.Success("Intent launched: ${args.action}")
        } catch (e: Exception) {
            ToolResult.Error(ToolError.Execution("Intent failed: ${e.message}", e))
        }
    }

    private fun requireText(value: String?, label: String): String {
        require(!value.isNullOrBlank()) { "$label is required" }
        return value
    }

    private fun requireUri(value: String?, allowedSchemes: Set<String>): Uri {
        val raw = requireText(value, "URI")
        val uri = Uri.parse(raw)
        require(uri.scheme in allowedSchemes) {
            "URI scheme must be one of ${allowedSchemes.joinToString()}"
        }
        return uri
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  ClipboardTool — read/write with explicit user control
 * ═════════════════════════════════════════════════════════════════════════ */

class ClipboardTool(private val context: Context) : KortexTool<
    ClipboardTool.Args,
    String
>(
    meta = ToolMetadata(
        name = "clipboard",
        description = "Read or write clipboard content. Read requires no permission; write requires explicit user control.",
        category = ToolCategory.SYSTEM,
        risk = ToolRisk.MEDIUM,
        requiresHumanApproval = true,
        approvalPrompt = "This tool will read or modify clipboard content. Proceed?",
        estimatedLatencyMs = 50L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    @Serializable
    data class Args(val action: ClipboardAction, val text: String? = null)
    @Serializable
    enum class ClipboardAction { READ, WRITE }

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<String> {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        return try {
            when (args.action) {
                ClipboardAction.READ -> {
                    val text = cm.primaryClip?.getItemAt(0)?.text?.toString()
                    if (text.isNullOrBlank()) ToolResult.Error(ToolError.Validation("Clipboard empty"))
                    else ToolResult.Success(text)
                }
                ClipboardAction.WRITE -> {
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Kortex", args.text ?: ""))
                    ToolResult.Success("Copied to clipboard")
                }
            }
        } catch (e: Exception) {
            ToolResult.Error(ToolError.Execution("Clipboard error: ${e.message}", e))
        }
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  CameraImageTool — capture image, pass into multimodal model
 * ═════════════════════════════════════════════════════════════════════════ */

class CameraImageTool(
    private val context: Context,
    private val cameraBridge: CameraBridge? = AndroidToolBridgeRegistry.camera,
) : KortexTool<
    Unit,
    Uri
>(
    meta = ToolMetadata(
        name = "camera_image",
        description = "Capture an image via the camera and return its URI for multimodal model input.",
        category = ToolCategory.CAMERA,
        risk = ToolRisk.MEDIUM,
        permissions = setOf(KortexPermissions.CAMERA),
        requiresHumanApproval = true,
        approvalPrompt = "This tool will open the camera to take a photo. Proceed?",
        estimatedLatencyMs = 5000L,
    ),
    schema = NoArgsSchema
) {
    override suspend fun run(args: Unit, ctx: ToolExecutionContext): ToolResult<Uri> {
        val bridge = cameraBridge ?: return missingBridge("CameraBridge")
        val uri = bridge.captureImage()
        return if (uri != null) ToolResult.Success(uri) else ToolResult.Cancelled("Camera capture cancelled")
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  NotificationTool — draft/show notifications
 * ═════════════════════════════════════════════════════════════════════════ */

class NotificationTool(
    private val context: Context,
    notificationBridge: NotificationBridge? = AndroidToolBridgeRegistry.notification,
) : KortexTool<
    NotificationTool.Args,
    String
>(
    meta = ToolMetadata(
        name = "notification",
        description = "Show a local notification to the user.",
        category = ToolCategory.SYSTEM,
        risk = ToolRisk.LOW,
        estimatedLatencyMs = 100L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    private val bridge = notificationBridge ?: PlatformNotificationBridge(context, context.applicationInfo.icon)

    @Serializable
    data class Args(val title: String, val message: String, val channelId: String = "kortex_default")

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<String> {
        if (args.title.isBlank()) return ToolResult.Error(ToolError.Validation("Notification title must not be blank"))
        if (args.message.isBlank()) return ToolResult.Error(ToolError.Validation("Notification message must not be blank"))
        return bridge.showNotification(args.title, args.message, args.channelId)
    }
}

/* ═════════════════════════════════════════════════════════════════════════
 *  SpeechTool — speech-to-text and text-to-speech
 * ═════════════════════════════════════════════════════════════════════════ */

class SpeechTool(
    private val context: Context,
    private val speechBridge: SpeechBridge = AndroidToolBridgeRegistry.speech ?: TextToSpeechBridge(context),
) : KortexTool<
    SpeechTool.Args,
    String
>(
    meta = ToolMetadata(
        name = "speech",
        description = "Convert speech to text (STT) or text to speech (TTS).",
        category = ToolCategory.MICROPHONE,
        risk = ToolRisk.LOW,
        permissions = setOf(KortexPermissions.RECORD_AUDIO),
        estimatedLatencyMs = 5000L,
    ),
    schema = JsonToolSchema(Args.serializer())
) {
    @Serializable
    data class Args(val action: SpeechAction, val text: String? = null, val language: String = "en-US")
    @Serializable
    enum class SpeechAction { SPEECH_TO_TEXT, TEXT_TO_SPEECH }

    override suspend fun run(args: Args, ctx: ToolExecutionContext): ToolResult<String> {
        return when (args.action) {
            SpeechAction.SPEECH_TO_TEXT -> speechBridge.speechToText(args.language)
            SpeechAction.TEXT_TO_SPEECH -> {
                val text = args.text
                if (text.isNullOrBlank()) ToolResult.Error(ToolError.Validation("Text is required for TTS"))
                else speechBridge.textToSpeech(text, args.language)
            }
        }
    }
}

private fun <T> missingBridge(name: String): ToolResult<T> =
    ToolResult.Error(ToolError.Execution("$name is not installed. Register one with AndroidToolBridgeRegistry.install(...).", null))
