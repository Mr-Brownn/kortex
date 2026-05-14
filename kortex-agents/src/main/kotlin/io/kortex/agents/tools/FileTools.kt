package io.kortex.agents.tools

import android.content.Context
import io.kortex.tool.Tool
import io.kortex.tool.ToolResult
import java.io.File

/** Read a file from the app's files directory. */
class FileReadTool(private val context: Context) : Tool() {
    override val name = "file_read"
    override val description = "Reads a file from the app's internal storage. Input: filename (relative to files dir)."

    override suspend fun execute(input: String): ToolResult {
        val file = File(context.filesDir, input.trim())
        return if (file.exists()) success(file.readText())
        else error("File not found: ${file.absolutePath}")
    }
}

/** Write content to a file. */
class FileWriteTool(private val context: Context) : Tool() {
    override val name = "file_write"
    override val description = "Writes content to a file. Input format: 'filename|||content'"

    override suspend fun execute(input: String): ToolResult {
        val parts = input.split("|||", limit = 2)
        if (parts.size != 2) return error("Invalid format. Use: filename|||content")
        val file = File(context.filesDir, parts[0].trim())
        file.parentFile?.mkdirs()
        file.writeText(parts[1])
        return success("Written ${parts[1].length} chars to ${file.name}")
    }
}

/** List files in the app's files directory. */
class FileListTool(private val context: Context) : Tool() {
    override val name = "file_list"
    override val description = "Lists files in the app's internal storage. Input: subdirectory name (or empty for root)."

    override suspend fun execute(input: String): ToolResult {
        val dir = if (input.isBlank()) context.filesDir
        else File(context.filesDir, input.trim())
        if (!dir.exists()) return error("Directory not found: $input")
        val files = dir.listFiles()?.map { it.name } ?: emptyList()
        return if (files.isEmpty()) success("No files found.")
        else success(files.joinToString("\n"))
    }
}
