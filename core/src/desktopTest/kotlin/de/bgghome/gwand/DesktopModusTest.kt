package de.bgghome.gwand

import com.sun.net.httpserver.HttpServer
import de.bgghome.gwand.api.GwClient
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Mit Gramps Desktop: keine Web-Links, Nachschlagen erst mit "lookup", Geraetekennung beim Koppeln. */
class DesktopModusTest {

    private class Speicher : Ablage {
        val m = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun putString(key: String, value: String?) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
        override fun alle() = m.filterValues { it is String }.mapValues { it.value as String }
        override fun leeren() = m.clear()
    }

    private fun mitServer(server: String, block: (GwClient, Speicher, MutableList<String?>, Int) -> Unit) {
        val kennungen = Collections.synchronizedList(mutableListOf<String?>())
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun antwort(x: com.sun.net.httpserver.HttpExchange, text: String) {
            val b = text.toByteArray(); x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) }
        }
        http.createContext("/api/metadata/") { antwort(it, """{"gramps_webapi":{"version":"3.26.0"},"server":$server,"database":{"name":"T"}}""") }
        http.createContext("/api/token/") { kennungen += it.requestHeaders.getFirst("X-Device-Id"); antwort(it, """{"access_token":"a","refresh_token":"r"}""") }
        http.start()
        try {
            val ablage = Speicher()
            block(GwClient(ablage, "gwAnd-Test"), ablage, kennungen, http.address.port)
        } finally {
            http.stop(0)
        }
    }

    @Test
    fun desktopOhneLookupOhneWebLinks() = mitServer("""{"name":"api4gramps-desktop","features":["proposals"]}""") { c, _, _, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten() }
        assertTrue(c.desktopModus)
        assertFalse(c.nachschlagbar)
        assertEquals("", c.webUrl("I0001"))
    }

    @Test
    fun desktopMitLookup() = mitServer("""{"name":"api4gramps-desktop","features":["proposals","lookup"]}""") { c, _, _, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten() }
        assertTrue(c.nachschlagbar)
        assertEquals("", c.webUrl("I0001"))
    }

    @Test
    fun grampsWebWieBisher() = mitServer("""{"name":"Gramps Web"}""") { c, _, _, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten() }
        assertTrue(c.nachschlagbar)
        assertTrue(c.webUrl("I0001").endsWith("/person/I0001"))
    }

    @Test
    fun geraetekennungZufaelligUndGleichbleibend() = mitServer("""{"name":"api4gramps-desktop"}""") { c, a, kennungen, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.anmelden("127.0.0.1:$port", "gwand", "y") }
        val k1 = c.geraetekennung
        assertEquals(listOf<String?>(k1, k1), kennungen.toList(), "bei jeder Token-Anfrage dieselbe Kennung im Header")
        assertTrue(Regex("^[0-9a-f-]{36}$").matches(k1), k1)
        assertEquals(k1, c.geraetekennung)
        assertEquals(k1, GwClient(a, "gwAnd-Test").geraetekennung, "gespeichert, nicht neu erzeugt")
        val anderes = GwClient(Speicher(), "gwAnd-Test").geraetekennung
        assertTrue(anderes != k1, "je Installation eigene Kennung")
    }

    @Test
    fun faehigkeitenJeName() = mitServer("""{"name":"api4gramps-desktop","features":["proposals","lookup","relations"]}""") { c, _, _, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten() }
        assertTrue(c.kann("relations"))
        assertFalse(c.kann("export"))
        assertFalse(c.kann("history"))
    }

    @Test
    fun grampsWebKannAlles() = mitServer("""{"name":"Gramps Web"}""") { c, _, _, port ->
        runBlocking { c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten() }
        assertTrue(c.kann("relations") && c.kann("export") && c.kann("bookmarks") && c.kann("history"))
    }

    @Test
    fun merkenMitDesktopNurAufDemGeraet() = mitServer("""{"name":"api4gramps-desktop","features":["proposals"]}""") { c, a, _, port ->
        runBlocking {
            c.anmelden("127.0.0.1:$port", "gwand", "x"); c.metadaten()
            // Der Testserver kennt /bookmarks/ nicht: jede Anfrage dorthin wuerde scheitern
            c.lesezeichenSetzen("h1", true); c.lesezeichenSetzen("h2", true); c.lesezeichenSetzen("h1", false)
            assertEquals(listOf("h2"), c.lesezeichen())
            val neu = GwClient(a, "gwAnd-Test").also { it.metadaten() }
            assertEquals(listOf("h2"), neu.lesezeichen(), "gespeichert")
        }
    }
}
