package com.controlacceso.appmovil.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Builds the HTTP client for Team 3's central server. The app only talks to that server;
 * it never connects to a door node (docs/integration_proposal.md, section 2).
 */
object ApiClient {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    /** Checks the scheme and adds the final slash Retrofit needs. */
    fun normalizeUrl(url: String): String {
        val cleaned = url.trim()
        require(cleaned.isNotEmpty()) { "The server base URL cannot be empty." }
        require(cleaned.startsWith("https://") || cleaned.startsWith("http://")) {
            "The base URL must start with https:// or http://: $cleaned"
        }
        return if (cleaned.endsWith("/")) cleaned else "$cleaned/"
    }

    /**
     * Sends every request to the address saved in [settings], so a new server IP works
     * without building the app again (#41).
     */
    fun createRepository(settings: ServerSettings): RemoteAccessRepository {
        val currentServer = Interceptor { chain ->
            val server = settings.address.toHttpUrl()
            val url = chain.request().url.newBuilder()
                .scheme(server.scheme)
                .host(server.host)
                .port(server.port)
                .build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .addInterceptor(currentServer)
            .addInterceptor(loggingInterceptor)
            .build()
        val service = Retrofit.Builder()
            .baseUrl(settings.address)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
        return RemoteAccessRepository(service)
    }
}
