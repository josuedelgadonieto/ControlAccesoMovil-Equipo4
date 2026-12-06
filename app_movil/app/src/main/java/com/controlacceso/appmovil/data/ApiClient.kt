package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.BuildConfig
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

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .addInterceptor(loggingInterceptor)
        .build()

    /** Checks the scheme and adds the final slash Retrofit needs. */
    fun normalizeUrl(url: String): String {
        val cleaned = url.trim()
        require(cleaned.isNotEmpty()) { "The server base URL cannot be empty." }
        require(cleaned.startsWith("https://") || cleaned.startsWith("http://")) {
            "The base URL must start with https:// or http://: $cleaned"
        }
        return if (cleaned.endsWith("/")) cleaned else "$cleaned/"
    }

    fun createService(baseUrl: String): ApiService = Retrofit.Builder()
        .baseUrl(normalizeUrl(baseUrl))
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(ApiService::class.java)

    fun createRepository(
        baseUrl: String = BuildConfig.API_URL_CENTRAL
    ): RemoteAccessRepository = RemoteAccessRepository(createService(baseUrl))
}
