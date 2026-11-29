package com.petpal.shared.data

import io.ktor.client.HttpClient

/** Cada plataforma aporta su motor HTTP (OkHttp en Android/JVM, Darwin en iOS). */
expect fun createHttpClient(): HttpClient
