package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.PuertaAcceso

/**
 * Topología de red acordada con los Equipos 2 y 3 (issue #2, #8).
 * La app móvil nunca decide permisos; esta configuración solo define a qué
 * host(s) de la red local se envían las peticiones HTTPS.
 */
sealed class TopologiaRed {

    /**
     * Alternativa A (flujo BPMN propuesto con Equipo 3): un único servidor central
     * recibe la puerta seleccionada mediante `?door=` en `/presence` y `"door"` en `/access-requests`.
     */
    data class ServidorCentral(val urlBase: String) : TopologiaRed() {
        val urlNormalizada: String = normalizarUrl(urlBase)
    }

    /**
     * Alternativa B: autenticación en el servidor/nodo principal y petición de presencia/apertura
     * dirigida al nodo Raspberry Pi específico de cada puerta (`EXTERIOR` o `INTERIOR`).
     */
    data class NodosPorPuerta(
        val urlAutenticacion: String,
        val urlNodoExterior: String,
        val urlNodoInterior: String
    ) : TopologiaRed() {
        val urlAutenticacionNormalizada: String = normalizarUrl(urlAutenticacion)
        val urlExteriorNormalizada: String = normalizarUrl(urlNodoExterior)
        val urlInteriorNormalizada: String = normalizarUrl(urlNodoInterior)

        fun urlPara(puerta: PuertaAcceso): String = when (puerta) {
            PuertaAcceso.EXTERIOR -> urlExteriorNormalizada
            PuertaAcceso.INTERIOR -> urlInteriorNormalizada
        }
    }

    companion object {
        fun normalizarUrl(url: String): String {
            val limpia = url.trim()
            require(limpia.isNotEmpty()) { "La URL base del servidor no puede estar vacía." }
            require(limpia.startsWith("https://") || limpia.startsWith("http://")) {
                "La URL base debe comenzar con https:// o http://: $limpia"
            }
            return if (limpia.endsWith("/")) limpia else "$limpia/"
        }

        fun desdeConfiguracion(
            modo: String,
            urlCentral: String,
            urlExterior: String,
            urlInterior: String
        ): TopologiaRed = if (modo.trim().equals("nodos", ignoreCase = true)) {
            NodosPorPuerta(
                urlAutenticacion = urlCentral,
                urlNodoExterior = urlExterior,
                urlNodoInterior = urlInterior
            )
        } else {
            ServidorCentral(urlBase = urlCentral)
        }
    }
}
