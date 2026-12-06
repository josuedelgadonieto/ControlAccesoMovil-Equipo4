package com.controlacceso.appmovil.data

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Mobile routes of Team 3's central server (CSIM-19). */
interface ApiService {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<LoginResponse>

    @POST("auth/logout")
    suspend fun logout(@Body request: LogoutRequest): Response<Unit>

    @GET("presence")
    suspend fun getPresence(@Query("door") door: String): Response<PresenceResponse>

    @POST("access/mobile")
    suspend fun requestAccess(@Body request: MobileAccessRequest): Response<MobileAccessResponse>

    @GET("access/mobile/{requestId}")
    suspend fun getAccessStatus(@Path("requestId") requestId: String): Response<MobileAccessResponse>
}
