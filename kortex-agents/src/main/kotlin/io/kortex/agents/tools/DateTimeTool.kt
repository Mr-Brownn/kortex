package io.kortex.agents.tools

import io.kortex.tool.Tool
import io.kortex.tool.ToolResult
import java.text.SimpleDateFormat
import java.util.*

/**
 * Returns the current date and/or time.
 * Input: "date", "time", or "datetime"
 */
class DateTimeTool : Tool() {
    override val name = "datetime"
    override val description = "Returns the current date/time. Input: 'date', 'time', or 'datetime'."

    override suspend fun execute(input: String): ToolResult {
        val now = Date()
        val output = when (input.trim().lowercase()) {
            "date"     -> SimpleDateFormat("EEEE, MMMM d yyyy", Locale.getDefault()).format(now)
            "time"     -> SimpleDateFormat("HH:mm:ss z", Locale.getDefault()).format(now)
            else       -> SimpleDateFormat("EEEE, MMMM d yyyy HH:mm:ss z", Locale.getDefault()).format(now)
        }
        return success(output)
    }
}
