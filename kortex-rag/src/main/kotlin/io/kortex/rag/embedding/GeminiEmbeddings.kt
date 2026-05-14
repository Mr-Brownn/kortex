package io.kortex.rag.embedding

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Google Gemini text-embedding-004 (768 dims). */
class GeminiEmbeddings(
    private val apiKey: String,
    private val model: String = "text-embedding-004",
) : Embeddings {
    private val client = OkHttpClient()
    private val MEDIA_JSON = "application/json".toMediaType()

    override suspend fun embed(text: String): FloatArray = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonObject("content") { putJsonArray("parts") { addJsonObject { put("text", text) } } }
        }.toString()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:embedContent?key=$apiKey"
        val request = Request.Builder().url(url).post(body.toRequestBody(MEDIA_JSON)).build()
        client.newCall(request).execute().use { resp ->
            val j = Json.parseToJsonElement(resp.body!!.string()).jsonObject
            j["embedding"]!!.jsonObject["values"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
        }
    }
}
