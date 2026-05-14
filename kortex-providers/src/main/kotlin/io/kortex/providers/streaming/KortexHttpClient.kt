package io.kortex.providers.streaming

import io.kortex.core.Kortex
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

object KortexHttpClient {
    val instance: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor { msg -> Kortex.log("HTTP", msg) }.apply {
            level = if (Kortex.debugLogging) HttpLoggingInterceptor.Level.BODY
                    else HttpLoggingInterceptor.Level.NONE
        }
        OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
