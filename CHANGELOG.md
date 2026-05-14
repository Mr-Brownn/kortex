# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2025-01-13

### Added
- Initial release of Kortex SDK
- Core chains, memory, and prompt abstractions
- LLM providers: Anthropic, OpenAI, Gemini, OpenRouter, NVIDIA NIM
- ReAct agents with tool runner
- RAG: document loaders, text splitters, embeddings, Room vector store
- Compose UI: drop-in chat screen, streaming text, agent status
- Local ONNX inference support
- Type-safe generic chains with `TypedChain<In, Out>`
- Retry, fallback, and observability hooks
- Multi-query RAG, parent-child retrieval, reranked search
- Token-window, vector-lookup, and entity-extraction memory
- Graph orchestration (LangGraph-style state machines)
