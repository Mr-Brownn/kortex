package io.kortex.rag.vectorstore

import android.content.Context
import androidx.room.Room
import io.kortex.rag.document.Document
import io.kortex.rag.embedding.Embeddings
import io.kortex.rag.embedding.cosineSimilarity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.ByteBuffer

/**
 * Room-backed vector store with in-process cosine similarity search.
 *
 * For large corpora (100k+ docs), swap out the similarity search for
 * a proper ANN library (FAISS, Annoy) via JNI.
 */
class RoomVectorStore(
    context: Context,
    private val embeddings: Embeddings,
    dbName: String = "kortex_vectors",
) : VectorStore {

    private val db = Room.databaseBuilder(context, VectorDatabase::class.java, dbName)
        .fallbackToDestructiveMigration()
        .build()
    private val dao = db.vectorDao()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun addDocuments(documents: List<Document>) {
        val vectors = embeddings.embedBatch(documents.map { it.content })
        val entities = documents.zip(vectors).map { (doc, vec) ->
            VectorEntity(
                id        = doc.id,
                content   = doc.content,
                metadata  = doc.metadata.entries.fold(buildJsonObject {
                    doc.metadata.forEach { (k, v) -> put(k, v) }
                }.toString()) { acc, _ -> acc },
                embedding = floatArrayToBytes(vec),
            )
        }
        dao.insertAll(entities)
    }

    override suspend fun similaritySearch(query: String, k: Int): List<ScoredDocument> {
        val queryVec = embeddings.embed(query)
        val all = dao.getAll()

        return all.map { entity ->
            val vec = bytesToFloatArray(entity.embedding)
            val score = cosineSimilarity(queryVec, vec)
            ScoredDocument(
                document = Document(
                    content  = entity.content,
                    metadata = parseMetadata(entity.metadata),
                    id       = entity.id,
                ),
                score = score,
            )
        }
            .sortedByDescending { it.score }
            .take(k)
    }

    override suspend fun clear() = dao.deleteAll()

    private fun floatArrayToBytes(arr: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(arr.size * 4)
        arr.forEach { buf.putFloat(it) }
        return buf.array()
    }

    private fun bytesToFloatArray(bytes: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(bytes)
        return FloatArray(bytes.size / 4) { buf.getFloat() }
    }

    private fun parseMetadata(raw: String): Map<String, String> = runCatching {
        val j = json.parseToJsonElement(raw).let { it as? kotlinx.serialization.json.JsonObject }
        j?.entries?.associate { (k, v) -> k to v.toString().removeSurrounding("\"") } ?: emptyMap()
    }.getOrDefault(emptyMap())
}
