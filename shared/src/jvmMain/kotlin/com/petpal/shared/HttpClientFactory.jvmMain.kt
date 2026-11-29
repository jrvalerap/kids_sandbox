package com.petpal.shared.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout

actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 60_000   // el stream puede tener pausas mientras el modelo piensa
        requestTimeoutMillis = 120_000
    }
    expectSuccess = false
}
