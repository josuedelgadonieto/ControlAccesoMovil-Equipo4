package com.controlacceso.appmovil.domain

/**
 * Session issued by Team 3's central server (`POST /auth/login` → `sessionToken`).
 * The app sends the token in the body of each access request. It lasts 8 hours on the
 * server; when it is no longer valid the server answers 401.
 */
data class MobileSession(
    val token: String,
    val user: IdentifiedUser? = null
) {
    init {
        require(token.isNotBlank()) { "The session token cannot be empty." }
    }
}
