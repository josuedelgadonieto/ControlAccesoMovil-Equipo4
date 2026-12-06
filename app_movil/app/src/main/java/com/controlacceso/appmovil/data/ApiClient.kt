package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .addInterceptor(loggingInterceptor)
        .build()

    /**
     * Default client kept for compatibility until #4 moves the navigation to AccessViewModel.
     */
    val service: ApiService by lazy {
        createService(BuildConfig.API_URL_CENTRAL)
    }

    fun createService(baseUrl: String): ApiService {
        val normalizedUrl = NetworkTopology.normalizeUrl(baseUrl)
        return Retrofit.Builder()
            .baseUrl(normalizedUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

    fun defaultTopology(): NetworkTopology = NetworkTopology.fromConfig(
        mode = BuildConfig.API_MODE,
        centralUrl = BuildConfig.API_URL_CENTRAL,
        exteriorUrl = BuildConfig.API_URL_EXTERIOR,
        interiorUrl = BuildConfig.API_URL_INTERIOR
    )

    fun createRepository(
        topology: NetworkTopology = defaultTopology()
    ): RemoteAccessRepository = RemoteAccessRepository.fromTopology(topology)
}
