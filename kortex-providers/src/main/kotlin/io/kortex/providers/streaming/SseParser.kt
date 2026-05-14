package io.kortex.providers.streaming

import io.kortex.core.Kortex
import kotlinx.coroutines.channels.ProducerScope
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener

/**
 * OkHttp EventSourceListener that forwards SSE data events
 * into a Kotlin coroutine channel.
 */
class SseChannelListener(
    private val scope: ProducerScope<String>,
    private val onData: (String) -> String?,   // parse raw event → token (null = skip)
) : EventSourceListener() {

    override fun onEvent(source: EventSource, id: String?, type: String?, data: String) {
        if (data == "[DONE]") { scope.channel.close(); return }
        val token = runCatching { onData(data) }.getOrNull() ?: return
        scope.trySend(token)
    }

    override fun onFailure(source: EventSource, t: Throwable?, response: Response?) {
        Kortex.log("SSE", "Stream error: ${t?.message}")
        scope.channel.close(t)
    }

    override fun onClosed(source: EventSource) {
        scope.channel.close()
    }
}
