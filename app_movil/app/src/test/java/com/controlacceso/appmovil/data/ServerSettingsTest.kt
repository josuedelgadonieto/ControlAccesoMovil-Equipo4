package com.controlacceso.appmovil.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The server address typed on the phone (#41). */
class ServerSettingsTest {

    @Test
    fun `an IP alone uses HTTPS and port 8443`() {
        assertEquals("https://192.168.1.50:8443/", ServerSettings.fromUserInput("192.168.1.50"))
    }

    @Test
    fun `the port, the scheme and the final slash are accepted`() {
        assertEquals("https://192.168.1.50:9000/", ServerSettings.fromUserInput(" 192.168.1.50:9000 "))
        assertEquals("https://192.168.1.50:8443/", ServerSettings.fromUserInput("https://192.168.1.50:8443/"))
        assertEquals("https://servidor-central.local:8443/", ServerSettings.fromUserInput("Servidor-Central.local"))
    }

    @Test
    fun `invalid addresses are rejected`() {
        listOf(
            "", "   ", "http://192.168.1.50:8443", "ftp://host", "192.168.1.50:abc",
            "192.168.1.50:0", "192.168.1.50:70000", "192.168.1.50/api", "my server", "-host"
        ).forEach { text -> assertNull(text, ServerSettings.fromUserInput(text)) }
    }
}
