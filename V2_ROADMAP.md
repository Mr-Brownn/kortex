# Kortex v2: Android-Native AI Runtime — Roadmap & Current Status

Instead of copying LangChain, Kortex becomes the **Android-native AI orchestration layer** — built around permissions, lifecycle, and the real constraints of mobile.

---

## Priority 1: Tool V2 Contract ✅ IMPLEMENTED

**File**: `kortex-core/src/main/kotlin/io/kortex/tool/v2/KortexTool.kt`

**What changed**:
- `Tool` -> `KortexTool<Args, Result>` — fully typed, generic
- JSON schema -> `TypedToolSchema<Args>` (deserialization contract)
- String-only input -> `Args` can be any data class (JSON-mapped)
- String-only output -> `ToolResult<T>`:
  - `ToolResult.Success<T>`
  - `ToolResult.Error`
  - `ToolResult.Cancelled`
  - `ToolResult.NeedsApproval`
- Tool metadata:
  - `ToolCategory` (SYSTEM, NETWORK, STORAGE, LOCATION, etc.)
  - `ToolRisk` (NONE -> CRITICAL)
  - `permissions`: `Set<KortexPermission>` (maps to Android manifest)
  - `requiresOnline`, `estimatedLatencyMs`, `requiresHumanApproval`, `approvalPrompt`
- Execution context with cancellation checking
- Permission and approval requests fail closed when no host gate is supplied
- Progress events: `_progress.emit(ToolProgressEvent(...))`
- State machine: `QUEUED -> REQUESTING_PERMISSION -> AWAITING_APPROVAL -> RUNNING -> COMPLETED/CANCELLED/FAILED`

---

## Priority 2: Android Permission / Approval Layer ✅ BRIDGED

**File**: `kortex-agents/src/main/kotlin/io/kortex/agents/tools/v2/AndroidPermissionTool.kt`

- `AndroidPermissionGate` — Activity-scoped helper for runtime permissions
- Emits events: `PermissionGateEvent.Requesting`, `Granted`, `Denied`
- `maybeApprove()` — suspending, shows AlertDialog on Main thread
- `showApprovalDialog()` — `suspendCancellableCoroutine` for Android dialog
- Maps `KortexPermission` -> `android.Manifest.permission.*`
- `onRequestPermissionsResult()` resumes suspended permission requests.
- `executionScope()` wires Android permission/approval gates into `KortexTool.execute()`.

---

## Priority 3: First-Party Android Tool Pack ✅ BRIDGED

**File**: `kortex-agents/src/main/kotlin/io/kortex/agents/android/ContentResolverTool.kt`

| Tool | Category | Risk |
|---|---|---|
| ClipboardTool | SYSTEM | MEDIUM |
| FileTool | STORAGE | LOW |
| LocationTool | LOCATION | MEDIUM |
| IntentTool | SYSTEM | MEDIUM |
| CameraImageTool | CAMERA | MEDIUM |
| NotificationTool | SYSTEM | LOW |
| SpeechTool | MICROPHONE | LOW |

File, intent, clipboard, notification display, last-known system location, and text-to-speech have guarded implementations. SAF picker, camera capture, fused/current location, and speech-to-text are bridged through `AndroidToolBridgeRegistry` so host apps can plug Activity Result, Play Services, ML Kit, or platform implementations without changing tool code.

**File**: `kortex-agents/src/main/kotlin/io/kortex/agents/android/AndroidToolBridges.kt`

- `ContentPickerBridge` — SAF / Activity Result picker
- `LocationBridge` — host fused/current location
- `CameraBridge` — camera Activity Result contract
- `NotificationBridge` — notification/channel display
- `SpeechBridge` — STT/TTS
- `AndroidToolBridgeRegistry.install(...)` — app-level bridge registration

---

## Priority 4: Adapter Interfaces ✅ IMPLEMENTED

**File**: `kortex-core/src/main/kotlin/io/kortex/adapter/KortexAdapter.kt`

- SearchAdapter
- VectorStoreAdapter
- DocumentLoaderAdapter
- SpeechAdapter
- ImageModelAdapter
- AnalyticsAdapter
- SecretsAdapter
- NetworkAdapter
- BackgroundExecutionAdapter

---

## Priority 5: Mobile RAG 2.0 ⚠️ TEXT-FIRST IMPLEMENTATION

**File**: `kortex-rag/src/main/kotlin/io/kortex/rag/document/MobileDocumentLoader.kt`

- `MobileDocumentLoader.load(Uri)` — handles content://, file://, asset://
- `IncrementalIndexer` — skips indexed docs by hash
- `HybridSearch.search()` — vector + keyword weighted merge
- `LocalVectorNamespace` — per-user/per-project vector namespace
- Binary formats such as PDF/images require dedicated parser/OCR adapters and are rejected by the text loader.

---

## Priority 6: Durable Mobile Agents ⚠️ CHECKPOINTED PROTOTYPE

**File**: `kortex-core/src/main/kotlin/io/kortex/agent/DurableAgent.kt`

- `DurableAgentRunner` — persists checkpoints for pause/resume/cancel
- Checkpoints before every step
- State machine: IDLE -> RUNNING -> PAUSED -> AWAITING_APPROVAL -> COMPLETED/FAILED/CANCELLED
- Retry with 3 attempts + backoff
- Tool approval with pause/resume
- Trace storage to SharedPreferences, exportable JSON
- Event timeline: AgentRunEvent sealed class
- WorkManager/Doze/background scheduling remains a next-step adapter integration.

---

## Priority 7: Mobile Observability ✅ IMPLEMENTED

**File**: `kortex-core/src/main/kotlin/io/kortex/observe/MobileObserver.kt`

- `MobileObserver` — local trace recorder
- `MobileTrace` / `TraceStep` — serializable with token counts + latencies
- `RedactionHook` / `DefaultRedaction` — scrub sensitive data
- Export: `exportJson()`, `exportAllJson()`
- Crash-safe: reads traces from disk on startup

---

## Priority 8: Compose Agent UI Kit ✅ IMPLEMENTED

**File**: `kortex-compose/src/main/kotlin/io/kortex/compose/AgentUi.kt`

- AgentTimeline — visual timeline of LLM turns, tool calls, errors
- LlmEventCard — LLM response with metadata
- ToolEventCard — tool name, input, output
- ApprovalEventCard — inline approval card for human approval
- ErrorEventCard — error display with retry/dismiss
- SourceCitations — chips for RAG source documents
- StreamingMarkdown — renders markdown with streaming indicator
- ErrorRetryCard — error + retry UI
- ProviderPicker — dropdown to select model/provider

---

## Priority 9: Provider + Model Capability Matrix ✅ IMPLEMENTED

**File**: `kortex-providers/src/main/kotlin/io/kortex/providers/capability/ModelCapabilities.kt`

- `ModelCapabilities` data class — streaming, toolCalling, vision, jsonMode, local, maxContextTokens, etc.
- `CapabilityProvider` interface per provider
- `AnthropicCapabilities`, `OpenAICapabilities`, `GeminiCapabilities`, `LocalModelCapabilities`
- `CapabilityRegistry`:
  - `get(modelId)` -> capabilities
  - `listAllModels()`
  - `findCompatibleModels(predicate)`
  - `autoSelect(required, preferLocal)` — cheapest compatible model

---

## Architecture

```
kortex-core/                              kortex-agents/
├── chain/ (TypedChain, Retry, Fallback)  ├── tools/ (7 Android tools)
├── memory/ (5 types)                     ├── agent/ (DurableAgentRunner)
├── error/ (KortexError)                  └── observe/ (MobileObserver)
├── graph/ (GraphChain)
├── prompt/ (TemplateEngine)
├── adapter/ (9 interfaces)
└── tool/v2/ (KortexTool)

kortex-rag/                               kortex-compose/
├── document/ (MobileDocumentLoader)        └── AgentUi.kt (timeline, cards, etc.)
├── vectorstore/ (HybridSearch, Namespace)
```

---

## Testing Status

| Priority | Feature | Status |
|---|---|---|
| 1 | Tool V2 Contract | ✅ Implemented, typed, fail-closed |
| 2 | Permission/Approval | ✅ Activity helper + callback bridge |
| 3 | Android Tool Pack | ✅ Guarded native tools + host bridge registry |
| 4 | Adapter Interfaces | ✅ 9 contracts |
| 5 | Mobile RAG 2.0 | ⚠️ Text loader, incremental skip, hybrid rerank |
| 6 | Durable Agents | ⚠️ Persisted checkpoints, retry, traces |
| 7 | Observability | ✅ Trace recorder, JSON export |
| 8 | Compose UI Kit | ✅ Timeline, citations, markdown |
| 9 | Capability Matrix | ✅ Registry, auto-select |

---

## Next Steps

1. Implement real adapter implementations (OkHttp, WorkManager, DataStore)
2. Add WorkManager integration for background RAG + durable agents
3. Build sample app using all 9 priorities
4. Write instrumentation tests for Android tools
5. Publish v2 to Maven Central
