package com.controlacceso.appmovil.domain

import androidx.annotation.StringRes
import com.controlacceso.appmovil.R

/**
 * Coordinated doors of the lab airlock. [apiCode] is the door code of Team 3's server
 * (`EXTERIOR` / `INTERIOR`). [labelRes] is the door name shown to the user (strings.xml).
 */
enum class AccessDoor(
    val apiCode: String,
    @param:StringRes val labelRes: Int
) {
    EXTERIOR(apiCode = "EXTERIOR", labelRes = R.string.door_exterior),
    INTERIOR(apiCode = "INTERIOR", labelRes = R.string.door_interior);

    companion object {
        fun fromCode(code: String?): AccessDoor? =
            entries.firstOrNull { it.apiCode.equals(code?.trim(), ignoreCase = true) }
    }
}
