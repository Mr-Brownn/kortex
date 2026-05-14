package io.kortex.rag.document

import android.content.Context
import java.io.File

/**
 * Loads documents from various sources.
 */
object DocumentLoader {

    /** Load plain text from a string. */
    fun fromText(text: String, source: String = "text"): Document =
        Document(text, mapOf("source" to source))

    /** Load all text files from a directory. */
    fun fromDirectory(dir: File, extension: String = "txt"): List<Document> =
        dir.walkTopDown()
            .filter { it.isFile && it.extension == extension }
            .map { file ->
                Document(
                    content  = file.readText(),
                    metadata = mapOf("source" to file.absolutePath, "name" to file.name)
                )
            }.toList()

    /** Load a text file. */
    fun fromFile(file: File): Document =
        Document(file.readText(), mapOf("source" to file.absolutePath, "name" to file.name))

    /** Load from Android assets. */
    fun fromAsset(context: Context, assetPath: String): Document =
        Document(
            content  = context.assets.open(assetPath).bufferedReader().readText(),
            metadata = mapOf("source" to "assets/$assetPath")
        )

    /** Load from a URL (blocking). */
    fun fromUrl(url: String): Document {
        val content = java.net.URL(url).readText()
        return Document(content, mapOf("source" to url))
    }
}
