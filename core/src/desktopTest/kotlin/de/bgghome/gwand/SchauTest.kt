package de.bgghome.gwand

import com.sun.net.httpserver.HttpServer
import de.bgghome.gwand.api.GwClient
import de.bgghome.gwand.ui.schauDatum
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Die Liste „Schau dir das an" von Mobile Access (`/api/desktop/lookat/`): nur abfragen, wenn der Dienst die Faehigkeit
 * "lookat" meldet; aeltere Versionen und Gramps Web kennen den Pfad nicht.
 */
class SchauTest {

    private class Speicher : Ablage {
        val m = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun putString(key: String, value: String?) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
        override fun alle() = m.filterValues { it is String }.mapValues { it.value as String }
        override fun leeren() = m.clear()
    }

    // Form wie Mobile Access a52712d (zeigen.py): id als Hex-Text, added in Unix-Sekunden
    private val liste = """{"version":7,"items":[
        {"id":"0f3a","object_type":"person","handle":"p1","added":1798800000,"gramps_id":"I0001","title":"Falkenrath, Anna"},
        {"id":"0f3b","object_type":"media","handle":"m1","added":1798700000,"gramps_id":"O0004","title":"Taufschein","neu_und_unbekannt":1}]}"""

    private fun mitServer(server: String, block: (GwClient, AtomicInteger) -> Unit) {
        val abfragen = AtomicInteger()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun antwort(x: com.sun.net.httpserver.HttpExchange, code: Int, text: String) {
            val b = text.toByteArray(); x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) }
        }
        http.createContext("/api/metadata/") { antwort(it, 200, """{"gramps_webapi":{"version":"3.26.0"},"server":$server,"database":{"name":"T"}}""") }
        http.createContext("/api/desktop/lookat/") { abfragen.incrementAndGet(); antwort(it, 200, liste) }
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
    fun mitFaehigkeitWirdDieListeGelesen() = mitServer("""{"name":"api4gramps-desktop","features":["proposals","lookat"]}""") { c, n ->
        runBlocking { c.metadaten() }
        assertTrue(c.schauAbrufbar)
        val l = runBlocking { c.schauListe() }
        assertEquals(7, l.version)
        assertEquals(listOf("person", "media"), l.eintraege.map { it.art })
        assertEquals("Falkenrath, Anna", l.eintraege[0].titel)
        assertEquals("I0001", l.eintraege[0].grampsId)
        assertEquals(1798800000, l.eintraege[0].seit)
        assertEquals(1, n.get())
    }

    @Test
    fun ohneFaehigkeitFragtNicht() = mitServer("""{"name":"api4gramps-desktop","features":["proposals"]}""") { c, n ->
        runBlocking { c.metadaten() }
        assertFalse(c.schauAbrufbar)
        assertTrue(runBlocking { c.schauListe() }.eintraege.isEmpty())
        assertEquals(0, n.get())
    }

    @Test
    fun grampsWebFragtNicht() = mitServer("""{"task_queue":true}""") { c, n ->
        runBlocking { c.metadaten() }
        assertFalse(c.schauAbrufbar)
        assertTrue(runBlocking { c.schauListe() }.eintraege.isEmpty())
        assertEquals(0, n.get())
    }

    @Test
    fun datumInDerSchreibweiseDesGeraets() {
        // 1798800000 = 01.01.2027 10:40 UTC
        assertEquals("01.01.27", schauDatum(1798800000, java.time.ZoneId.of("UTC"), java.util.Locale.GERMANY))
    }
}
