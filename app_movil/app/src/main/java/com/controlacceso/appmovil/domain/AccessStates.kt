package com.controlacceso.appmovil.domain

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
 * [message] is the text the user sees; it lives here so every screen shows the same text
 * (it moves to strings.xml in #21).
 */
enum class AccessResult(
    val apiCode: String,
    val message: String,
    vararg val alternativeCodes: String
) {
    AUTHORIZED("autorizado", "Acceso autorizado. Puedes pasar.", "authorized", "door opened"),
    NO_PERMISSION("sin_permiso", "No tienes permiso para esta puerta.", "no permission"),
    NOT_RECOGNIZED("no_reconocido", "El sistema no pudo identificarte.", "not recognized"),
    SYSTEM_ERROR(
        "error_sistema",
        "El sistema no pudo procesar la solicitud. Intenta de nuevo u otro método de acceso.",
        "system error"
    ),
    INTERLOCK_BLOCKED(
        "bloqueado_interbloqueo",
        "La otra puerta de la antecámara está abierta. Espera a que se cierre e intenta de nuevo.",
        "interlock blocked"
    ),
    NO_PRESENCE(
        "sin_presencia",
        "El sensor ya no detecta a nadie frente a la puerta. Acércate e intenta de nuevo.",
        "no presence"
    ),
    OPENING_FAILED(
        "falla_apertura",
        "Tenías permiso, pero la puerta no pudo abrirse. Avisa al responsable del laboratorio.",
        "opening failed"
    );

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
