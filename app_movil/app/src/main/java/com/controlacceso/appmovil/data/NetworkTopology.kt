package com.controlacceso.appmovil.data

import com.controlacceso.appmovil.domain.AccessDoor

/**
 * Network topology agreed with Teams 2 and 3 (issues #2, #8).
 * The mobile app never decides permissions; this configuration only defines which
 * local network host(s) receive the HTTPS requests.
 */
sealed class NetworkTopology {

    /**
     * Alternative A (BPMN flow proposed with Team 3): a single central server
     * receives the selected door through `?door=` in `/presence` and `"door"` in `/access-requests`.
     */
    data class CentralServer(val baseUrl: String) : NetworkTopology() {
        val normalizedUrl: String = normalizeUrl(baseUrl)
    }

    /**
     * Alternative B: authentication on the main server/node, and presence/opening requests
     * sent to the Raspberry Pi node of each door (`EXTERIOR` or `INTERIOR`).
     */
    data class NodePerDoor(
        val authUrl: String,
        val exteriorNodeUrl: String,
        val interiorNodeUrl: String
    ) : NetworkTopology() {
        val normalizedAuthUrl: String = normalizeUrl(authUrl)
        val normalizedExteriorUrl: String = normalizeUrl(exteriorNodeUrl)
        val normalizedInteriorUrl: String = normalizeUrl(interiorNodeUrl)

        fun urlFor(door: AccessDoor): String = when (door) {
            AccessDoor.EXTERIOR -> normalizedExteriorUrl
            AccessDoor.INTERIOR -> normalizedInteriorUrl
        }
    }

    companion object {
        /** Values of API_MODE that select one node per door ("nodos" kept for older configs). */
        private val NODE_MODES = setOf("nodes", "nodos")

        fun normalizeUrl(url: String): String {
            val cleaned = url.trim()
            require(cleaned.isNotEmpty()) { "La URL base del servidor no puede estar vacía." }
            require(cleaned.startsWith("https://") || cleaned.startsWith("http://")) {
                "La URL base debe comenzar con https:// o http://: $cleaned"
            }
            return if (cleaned.endsWith("/")) cleaned else "$cleaned/"
        }

        fun fromConfig(
            mode: String,
            centralUrl: String,
            exteriorUrl: String,
            interiorUrl: String
        ): NetworkTopology = if (mode.trim().lowercase() in NODE_MODES) {
            NodePerDoor(
                authUrl = centralUrl,
                exteriorNodeUrl = exteriorUrl,
                interiorNodeUrl = interiorUrl
            )
        } else {
            CentralServer(baseUrl = centralUrl)
        }
    }
}
