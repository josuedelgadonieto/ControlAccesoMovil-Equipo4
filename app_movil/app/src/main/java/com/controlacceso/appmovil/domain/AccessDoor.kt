package com.controlacceso.appmovil.domain

/**
 * Coordinated doors of the lab airlock.
 */
enum class AccessDoor(
    val apiCode: String,
    val label: String
) {
    EXTERIOR(apiCode = "exterior", label = "Puerta Exterior"),
    INTERIOR(apiCode = "interior", label = "Puerta Interior");

    companion object {
        fun fromCode(code: String?): AccessDoor? =
            entries.firstOrNull { it.apiCode.equals(code?.trim(), ignoreCase = true) }
    }
}
