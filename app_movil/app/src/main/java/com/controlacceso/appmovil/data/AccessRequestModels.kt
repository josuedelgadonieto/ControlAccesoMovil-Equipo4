package com.controlacceso.appmovil.data

/** `POST /access/mobile`: the app sends its own requestId to check the result later. */
data class MobileAccessRequest(
    val sessionToken: String,
    val door: String,
    val requestId: String
)

/**
 * Answer of `POST /access/mobile` and `GET /access/mobile/{requestId}`.
 * [result] is "authorized" until the node reports "door opened", "interlock blocked", "alarm active",
 * "opening failed" or "no presence"; or a rejection: "no permission", "not recognized",
 * "system error".
 */
data class MobileAccessResponse(
    val requestId: String?,
    val door: String?,
    val result: String?
)
