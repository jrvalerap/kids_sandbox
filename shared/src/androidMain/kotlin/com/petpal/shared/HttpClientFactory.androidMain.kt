package com.petpal.shared.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout

actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        // El stream puede tener pausas largas: un modelo local en CPU tarda decenas de segundos.
        socketTimeoutMillis = 180_000
        requestTimeoutMillis = 240_000
    }
    expectSuccess = false
}
