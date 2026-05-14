package io.kortex.agents.tools

import android.content.ClipboardManager
import android.content.Context
import io.kortex.tool.Tool
import io.kortex.tool.ToolResult

/**
 * Android-native tool: reads current clipboard content.
 */
class ClipboardTool(private val context: Context) : Tool() {
    override val name = "clipboard"
    override val description = "Reads the current clipboard text content."

    override suspend fun execute(input: String): ToolResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString()
        return if (!text.isNullOrBlank()) success(text)
        else error("Clipboard is empty.")
    }
}

/**
 * Android-native tool: returns device battery level.
 */
class BatteryTool(private val context: Context) : Tool() {
    override val name = "battery"
    override val description = "Returns the device battery level as a percentage."

    override suspend fun execute(input: String): ToolResult {
        val intent = context.registerReceiver(null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) {
            val pct = (level * 100 / scale.toFloat()).toInt()
            success("Battery: $pct%")
        } else error("Could not read battery level.")
    }
}
