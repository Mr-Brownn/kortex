package io.kortex.rag.memory

import io.kortex.core.MemoryBuilder
import io.kortex.memory.Memory
import io.kortex.rag.vectorstore.VectorStore

fun MemoryBuilder.vectorLookup(
    vectorStore: VectorStore,
    maxHistory: Int = 10,
): Memory = VectorLookupMemory(vectorStore, maxHistory)
