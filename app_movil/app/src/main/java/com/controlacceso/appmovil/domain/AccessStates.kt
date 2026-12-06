package com.controlacceso.appmovil.domain

import androidx.annotation.StringRes
import com.controlacceso.appmovil.R

/**
 * PIR sensor state reported by the system for the selected door (C3).
 */
sealed class PresenceState {
    abstract val door: AccessDoor

    data class Active(override val door: AccessDoor) : PresenceState()
    data class Inactive(override val door: AccessDoor) : PresenceState()
    data class Unknown(
        override val door: AccessDoor,
        val reason: String
    ) : PresenceState()

    fun allowsAccessRequest(): Boolean = this is Active
}

/**
 * Life cycle of an access request as reported by the system API.
 * [apiCode] keeps the exact value the server sends
 * (documentacion/mobile_api_contract.md).
 */
enum class RequestStatus(val apiCode: String) {
    /** "present" status from the original model (AccessRequestModels.kt). */
    PRESENT("present"),
    PENDING("pending"),
    BUSY("busy"),
    COMPLETED("complete"),
    EXPIRED("expired");

    companion object {
        /**
         * Returns null if the server sends an unknown status. The caller
         * must treat it as a technical failure, never as "processing", so the
         * user is not left waiting forever.
         */
        fun fromCode(code: String?): RequestStatus? =
            entries.firstOrNull { it.apiCode.equals(code?.trim(), ignoreCase = true) }
    }
}

/**
 * Final decision of the system (the mobile app never decides permissions or moves the door).
 *
 * There are two kinds of result:
 *  - **Server decision** ([AUTHORIZED], [NO_PERMISSION], [NOT_RECOGNIZED], [SYSTEM_ERROR]):
 *    the central server checks the user and the permission for the door.
 *  - **Node physical result** ([INTERLOCK_BLOCKED], [NO_PRESENCE], [OPENING_FAILED]):
 *    the user had permission, but the door did not open. The door node reports it
 *    (Teams 1 and 2), for example when the other airlock door is still open.
 *
 * [apiCode] is the code of the original contract (documentacion/mobile_api_contract.md).
 * [alternativeCodes] accepts the vocabulary Team 3 published in its integration guide
 * (`server/contract.py`), so a contract change only touches the network layer (#8).
 *
 * [messageRes] is the text the user sees (strings.xml, #21); it lives here so every screen shows
 * the same text for the same result.
 */
enum class AccessResult(
    val apiCode: String,
    @param:StringRes val messageRes: Int,
    vararg val alternativeCodes: String
) {
    AUTHORIZED("autorizado", R.string.result_authorized, "authorized", "door opened"),
    NO_PERMISSION("sin_permiso", R.string.result_no_permission, "no permission"),
    NOT_RECOGNIZED("no_reconocido", R.string.result_not_recognized, "not recognized"),
    SYSTEM_ERROR("error_sistema", R.string.result_system_error, "system error"),
    INTERLOCK_BLOCKED("bloqueado_interbloqueo", R.string.result_interlock_blocked, "interlock blocked"),
    NO_PRESENCE("sin_presencia", R.string.result_no_presence, "no presence"),
    OPENING_FAILED("falla_apertura", R.string.result_opening_failed, "opening failed");

    /** true if the user had permission but the door did not open because of a physical condition. */
    val isPhysicalResult: Boolean
        get() = this == INTERLOCK_BLOCKED || this == NO_PRESENCE || this == OPENING_FAILED

    companion object {
        fun fromCode(code: String?): AccessResult? {
            val cleaned = code?.trim() ?: return null
            return entries.firstOrNull { result ->
                result.apiCode.equals(cleaned, ignoreCase = true) ||
                    result.alternativeCodes.any { it.equals(cleaned, ignoreCase = true) }
            }
        }
    }
}
