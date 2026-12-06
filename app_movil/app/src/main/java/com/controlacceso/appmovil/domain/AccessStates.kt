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
 * Life cycle of an access request in Team 3's flow.
 *  - [PENDING]: the server answered `authorized` and ordered the door node to open;
 *    the app keeps polling until the node reports the physical result.
 *  - [COMPLETED]: there is a final result (a rejection or the node's physical result).
 */
enum class RequestStatus {
    PENDING,
    COMPLETED
}

/**
 * Final result of an access request, in Team 3's vocabulary (`server/contract.py`).
 * The mobile app never decides permissions or moves the door.
 *
 * There are two kinds of result:
 *  - **Server decision** ([NO_PERMISSION], [NOT_RECOGNIZED], [SYSTEM_ERROR]): the central
 *    server checks the user and the permission for the door. When it answers `authorized`,
 *    the result is not final yet (see [RequestStatus.PENDING]).
 *  - **Node physical result** ([DOOR_OPENED], [INTERLOCK_BLOCKED], [ALARM_ACTIVE], [NO_PRESENCE],
 *    [OPENING_FAILED]): the door node (Teams 1 and 2) reports what happened after the server
 *    authorized the access, for example that the other airlock door was still open.
 *
 * [apiCode] is the exact value the server sends. [messageRes] is the text the user sees
 * (strings.xml, #21); it lives here so every screen shows the same text for the same result.
 */
enum class AccessResult(
    val apiCode: String,
    @param:StringRes val messageRes: Int
) {
    DOOR_OPENED("door opened", R.string.result_door_opened),
    NO_PERMISSION("no permission", R.string.result_no_permission),
    NOT_RECOGNIZED("not recognized", R.string.result_not_recognized),
    SYSTEM_ERROR("system error", R.string.result_system_error),
    INTERLOCK_BLOCKED("interlock blocked", R.string.result_interlock_blocked),
    ALARM_ACTIVE("alarm active", R.string.result_alarm_active),
    NO_PRESENCE("no presence", R.string.result_no_presence),
    OPENING_FAILED("opening failed", R.string.result_opening_failed);

    /** true if the door node reported it (the server had authorized the access). */
    val isPhysicalResult: Boolean
        get() = this == DOOR_OPENED || this == INTERLOCK_BLOCKED || this == ALARM_ACTIVE ||
            this == NO_PRESENCE || this == OPENING_FAILED

    companion object {
        /** Server code of the decision that is not final yet: the node still has to report. */
        const val AUTHORIZED_CODE = "authorized"

        fun fromCode(code: String?): AccessResult? {
            val cleaned = code?.trim() ?: return null
            return entries.firstOrNull { it.apiCode.equals(cleaned, ignoreCase = true) }
        }
    }
}
