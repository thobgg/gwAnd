package de.bgghome.gwand

import de.bgghome.gwand.api.Metadaten
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** Die Erweiterung api4gramps-desktop in Gramps Desktop gibt sich in /metadata/ ueber server.name zu erkennen; Gramps Web nicht. */
class DesktopModusTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun servernameVomDesktopDienst() {
        val m = json.decodeFromString(Metadaten.serializer(),
            """{"gramps_webapi":{"version":"3.26.0"},"server":{"name":"api4gramps-desktop"},"database":{"name":"Falkenrath"}}""")
        assertEquals("api4gramps-desktop", m.server.name)
    }

    @Test
    fun grampsWebOhneServername() {
        val m = json.decodeFromString(Metadaten.serializer(),
            """{"gramps_webapi":{"version":"3.26.0"},"server":{"multi_tree":false,"task_queue":true}}""")
        assertEquals("", m.server.name)
    }
}
