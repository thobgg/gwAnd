package de.bgghome.gwand

import com.sun.net.httpserver.HttpServer
import de.bgghome.gwand.api.GwClient
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wartende Vorschlaege von Mobile Access (`/api/desktop/proposals/`): nur abfragen, wenn der Dienst die Faehigkeit
 * "proposals" meldet; aeltere Versionen und Gramps Web kennen den Pfad nicht.
 */
class WartendTest {

    private class Speicher : Ablage {
        val m = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun putString(key: String, value: String?) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
        override fun alle() = m.filterValues { it is String }.mapValues { it.value as String }
        override fun leeren() = m.clear()
    }

    // Form wie im Entwurf der Mobile-Access-Sitzung (api4gramps-desktop e546925)
    private val vorschlaege = """[{"id":"a1","time":"2026-12-29 09:12","title":"Neumann, Max",
        "lines":["Neue Person: Neumann, Max (Geburt 1901)","Neues Kind in Familie A ⚭ B: Neumann, Max"],
        "people":["p1"],"families":["f1"],
        "new_people":[{"handle":"n1","name":"Neumann, Max","family":"f1","family_new":false,"role":"child"},
                      {"handle":"n2","name":"Ohne Familie"}]}]"""

    private fun mitServer(server: String, block: (GwClient, AtomicInteger) -> Unit) {
        val abfragen = AtomicInteger()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun antwort(x: com.sun.net.httpserver.HttpExchange, code: Int, text: String) {
            val b = text.toByteArray(); x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) }
        }
        http.createContext("/api/metadata/") { antwort(it, 200, """{"gramps_webapi":{"version":"3.26.0"},"server":$server,"database":{"name":"T"}}""") }
        http.createContext("/api/desktop/proposals/") { abfragen.incrementAndGet(); antwort(it, 200, vorschlaege) }
        http.start()
        try {
            val ablage = Speicher().apply {
                putString("basisUrl", "http://127.0.0.1:${http.address.port}")
                putString("accessToken", "t"); putString("refreshToken", "r")
            }
            block(GwClient(ablage, "gwAnd-Test"), abfragen)
        } finally {
            http.stop(0)
        }
    }

    @Test
    fun mitFaehigkeitWerdenVorschlaegeGelesen() = mitServer("""{"name":"api4gramps-desktop","features":["proposals"]}""") { c, n ->
        runBlocking { c.metadaten() }
        assertTrue(c.desktopModus); assertTrue(c.vorschlaegeAbrufbar)
        val v = runBlocking { c.wartendeVorschlaege() }.single()
        assertEquals("Neumann, Max", v.titel)
        assertEquals(2, v.zeilen.size)
        assertEquals(listOf("p1"), v.personen)
        assertEquals("child", v.neuePersonen[0].role)
        assertEquals(null, v.neuePersonen[1].familie)
        assertEquals(1, n.get())
    }

    @Test
    fun aeltereVersionOhneFaehigkeitFragtNicht() = mitServer("""{"name":"api4gramps-desktop"}""") { c, n ->
        runBlocking { c.metadaten() }
        assertTrue(c.desktopModus); assertFalse(c.vorschlaegeAbrufbar)
        assertEquals(emptyList(), runBlocking { c.wartendeVorschlaege() })
        assertEquals(0, n.get())
    }

    @Test
    fun grampsWebFragtNicht() = mitServer("""{"task_queue":true}""") { c, n ->
        runBlocking { c.metadaten() }
        assertFalse(c.desktopModus); assertFalse(c.vorschlaegeAbrufbar)
        assertEquals(emptyList(), runBlocking { c.wartendeVorschlaege() })
        assertEquals(0, n.get())
    }
}
