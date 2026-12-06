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
     * Cliente por defecto mantenido por compatibilidad mientras #4 migra la navegación a AccesoViewModel.
     */
    val service: ApiService by lazy {
        crearServicio(BuildConfig.API_URL_CENTRAL)
    }

    fun crearServicio(urlBase: String): ApiService {
        val urlNormalizada = TopologiaRed.normalizarUrl(urlBase)
        return Retrofit.Builder()
            .baseUrl(urlNormalizada)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }

    fun topologiaPorDefecto(): TopologiaRed = TopologiaRed.desdeConfiguracion(
        modo = BuildConfig.API_MODO,
        urlCentral = BuildConfig.API_URL_CENTRAL,
        urlExterior = BuildConfig.API_URL_EXTERIOR,
        urlInterior = BuildConfig.API_URL_INTERIOR
    )

    fun crearRepositorio(
        topologia: TopologiaRed = topologiaPorDefecto()
    ): RepositorioAccesoRemoto = RepositorioAccesoRemoto.desdeTopologia(topologia)
}
