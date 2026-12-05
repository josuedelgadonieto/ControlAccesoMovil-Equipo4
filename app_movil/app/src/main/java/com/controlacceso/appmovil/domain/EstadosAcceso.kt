package com.controlacceso.appmovil.domain

/**
 * Estado del sensor PIR reportado por el sistema para la puerta seleccionada (C3).
 */
sealed class EstadoPresencia {
    abstract val puerta: PuertaAcceso

    data class Activa(override val puerta: PuertaAcceso) : EstadoPresencia()
    data class Inactiva(override val puerta: PuertaAcceso) : EstadoPresencia()
    data class Desconocida(
        override val puerta: PuertaAcceso,
        val motivo: String
    ) : EstadoPresencia()

    fun permiteSolicitarAcceso(): Boolean = this is Activa
}

/**
 * Ciclo de vida de una solicitud de acceso reportado por la API del sistema.
 * El nombre de cada constante está en español; [codigoApi] conserva el valor
 * exacto que envía el servidor (documentacion/mobile_api_contract.md).
 */
enum class EstadoSolicitud(val codigoApi: String) {
    /** Estado "present" del modelo original (AccessRequestModels.kt). */
    PRESENTE("present"),
    PENDIENTE("pending"),
    OCUPADA("busy"),
    COMPLETADA("complete"),
    EXPIRADA("expired");

    companion object {
        /**
         * Devuelve null si el servidor envía un estado desconocido. Quien llama
         * debe tratarlo como falla técnica, nunca como "procesando", para no
         * dejar al usuario esperando indefinidamente.
         */
        fun desdeCodigo(codigo: String?): EstadoSolicitud? =
            entries.firstOrNull { it.codigoApi.equals(codigo?.trim(), ignoreCase = true) }
    }
}

/**
 * Dictamen final del sistema (la app móvil nunca decide permisos ni mueve la puerta).
 *
 * Hay dos tipos de resultado:
 *  - **Decisión del servidor** ([AUTORIZADO], [SIN_PERMISO], [NO_RECONOCIDO], [ERROR_SISTEMA]):
 *    el servidor central valida usuario y permiso por puerta.
 *  - **Resultado físico del nodo** ([BLOQUEADO_INTERBLOQUEO], [SIN_PRESENCIA], [FALLA_APERTURA]):
 *    el usuario sí tenía permiso, pero la puerta no se abrió. Lo reporta el nodo de la puerta
 *    (Equipos 1 y 2), por ejemplo cuando la otra puerta de la antecámara sigue abierta.
 *
 * [codigoApi] es el código del contrato original (documentacion/mobile_api_contract.md).
 * [codigosAlternos] acepta el vocabulario que publicó el Equipo 3 en su guía de integración
 * (`server/contract.py`), para que el cambio de contrato solo toque la capa de red (#8).
 *
 * [mensaje] es el texto que ve el usuario; vive aquí para que todas las pantallas muestren lo mismo.
 */
enum class ResultadoAcceso(
    val codigoApi: String,
    val mensaje: String,
    vararg val codigosAlternos: String
) {
    AUTORIZADO("autorizado", "Acceso autorizado. Puedes pasar.", "authorized", "door opened"),
    SIN_PERMISO("sin_permiso", "No tienes permiso para esta puerta.", "no permission"),
    NO_RECONOCIDO("no_reconocido", "El sistema no pudo identificarte.", "not recognized"),
    ERROR_SISTEMA(
        "error_sistema",
        "El sistema no pudo procesar la solicitud. Intenta de nuevo u otro método de acceso.",
        "system error"
    ),
    BLOQUEADO_INTERBLOQUEO(
        "bloqueado_interbloqueo",
        "La otra puerta de la antecámara está abierta. Espera a que se cierre e intenta de nuevo.",
        "interlock blocked"
    ),
    SIN_PRESENCIA(
        "sin_presencia",
        "El sensor ya no detecta a nadie frente a la puerta. Acércate e intenta de nuevo.",
        "no presence"
    ),
    FALLA_APERTURA(
        "falla_apertura",
        "Tenías permiso, pero la puerta no pudo abrirse. Avisa al responsable del laboratorio.",
        "opening failed"
    );

    /** true si el usuario tenía permiso pero la puerta no se abrió por una condición física. */
    val esResultadoFisico: Boolean
        get() = this == BLOQUEADO_INTERBLOQUEO || this == SIN_PRESENCIA || this == FALLA_APERTURA

    companion object {
        fun desdeCodigo(codigo: String?): ResultadoAcceso? {
            val limpio = codigo?.trim() ?: return null
            return entries.firstOrNull { resultado ->
                resultado.codigoApi.equals(limpio, ignoreCase = true) ||
                    resultado.codigosAlternos.any { it.equals(limpio, ignoreCase = true) }
            }
        }
    }
}
