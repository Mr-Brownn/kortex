package io.kortex.rag.embedding

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OpenAI text-embedding-3-small (1536 dims) or text-embedding-3-large (3072 dims).
 */
class OpenAIEmbeddings(
    private val apiKey: String,
    private val model: String = "text-embedding-3-small",
    private val baseUrl: String = "https://api.openai.com/v1",
) : Embeddings {

    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private val MEDIA_JSON = "application/json".toMediaType()

    override suspend fun embed(text: String): FloatArray = embedBatch(listOf(text)).first()

    override suspend fun embedBatch(texts: List<String>): List<FloatArray> =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("model", model)
                putJsonArray("input") { texts.forEach { add(it) } }
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/embeddings")
                .post(body.toRequestBody(MEDIA_JSON))
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Embeddings error ${resp.code}: ${resp.body?.string()}")
                val j = json.parseToJsonElement(resp.body!!.string()).jsonObject
                j["data"]!!.jsonArray.map { item ->
                    item.jsonObject["embedding"]!!.jsonArray
                        .map { it.jsonPrimitive.float }
                        .toFloatArray()
                }
            }
        }
}
