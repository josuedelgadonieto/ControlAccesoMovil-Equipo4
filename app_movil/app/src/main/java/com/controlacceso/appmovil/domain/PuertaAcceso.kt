package com.controlacceso.appmovil.domain

/**
 * Puertas coordinadas de la antecámara del laboratorio.
 */
enum class PuertaAcceso(
    val codigoApi: String,
    val etiqueta: String
) {
    EXTERIOR(codigoApi = "exterior", etiqueta = "Puerta Exterior"),
    INTERIOR(codigoApi = "interior", etiqueta = "Puerta Interior");

    companion object {
        fun desdeCodigo(codigo: String?): PuertaAcceso? =
            entries.firstOrNull { it.codigoApi.equals(codigo?.trim(), ignoreCase = true) }
    }
}
