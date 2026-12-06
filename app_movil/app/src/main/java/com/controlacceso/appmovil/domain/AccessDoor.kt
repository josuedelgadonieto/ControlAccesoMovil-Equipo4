package com.controlacceso.appmovil.domain

import androidx.annotation.StringRes
import com.controlacceso.appmovil.R

/**
 * Coordinated doors of the lab airlock. [labelRes] is the door name shown to the user (strings.xml).
 */
enum class AccessDoor(
    val apiCode: String,
    @param:StringRes val labelRes: Int
) {
    EXTERIOR(apiCode = "exterior", labelRes = R.string.door_exterior),
    INTERIOR(apiCode = "interior", labelRes = R.string.door_interior);

    companion object {
        fun fromCode(code: String?): AccessDoor? =
            entries.firstOrNull { it.apiCode.equals(code?.trim(), ignoreCase = true) }
    }
}
