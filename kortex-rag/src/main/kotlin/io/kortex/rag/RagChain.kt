package io.kortex.rag

import io.kortex.chain.Chain
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.rag.vectorstore.VectorStore

/**
 * Retrieval-Augmented Generation chain.
 *
 * For each query:
 *   1. Retrieve [k] similar documents from the vector store
 *   2. Inject them as context into the LLM prompt
 *   3. Generate the answer
 *
 * ```kotlin
 * val store = RoomVectorStore(context, OpenAIEmbeddings(apiKey))
 * store.addDocuments(DocumentLoader.fromDirectory(dir))
 *
 * val rag = RagChain(llm = provider, vectorStore = store)
 * val answer = rag.invoke("What is the refund policy?")
 * ```
 */
class RagChain(
    private val llm: LLM,
    private val vectorStore: VectorStore,
    private val k: Int = 4,
    private val systemPrompt: String = """
        You are a helpful assistant. Answer the user's question using ONLY the provided context.
        If the answer is not in the context, say "I don't have information about that."
    """.trimIndent(),
) : Chain {

    override val inputKeys  = listOf("input")
    override val outputKeys = listOf("output", "sources")

    override suspend fun run(inputs: Map<String, Any>): Map<String, Any> {
        val query = inputs["input"]?.toString() ?: ""

        // Retrieve relevant documents
        val retrieved = vectorStore.similaritySearch(query, k)
        val context = retrieved.joinToString("\n\n---\n\n") { it.document.content }
        val sources = retrieved.map { it.document.metadata["source"] ?: it.document.id }

        val prompt = """
            Context:
            $context
            
            Question: $query
        """.trimIndent()

        val messages = listOf(
            ChatMessage.System(systemPrompt),
            ChatMessage.User(prompt),
        )

        val result = llm.chat(messages)
        return mapOf("output" to result.text, "sources" to sources)
    }
}
