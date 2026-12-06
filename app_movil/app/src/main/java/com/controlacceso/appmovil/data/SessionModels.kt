package com.controlacceso.appmovil.data

/** `POST /auth/login`: only the identifier; the phone already checked the fingerprint. */
data class LoginRequest(val identifier: String)

data class LoginResponse(val sessionToken: String?)

data class LogoutRequest(val sessionToken: String)
