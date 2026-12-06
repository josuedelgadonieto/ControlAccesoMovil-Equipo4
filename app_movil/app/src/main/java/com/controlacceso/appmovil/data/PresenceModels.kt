package com.controlacceso.appmovil.data

/** `GET /presence?door=`: what the door node last reported (false after 5 s without reports). */
data class PresenceResponse(
    val door: String?,
    val present: Boolean
)
