package de.bgghome.gwand

import com.sun.net.httpserver.HttpServer
import de.bgghome.gwand.api.ApiFehler
import de.bgghome.gwand.api.GwClient
import de.bgghome.gwand.api.UnerwarteteAntwort
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Antworten, die keine Gramps Web API sind (leer, HTML), werden als [UnerwarteteAntwort] mit Adresse und Rohtext gemeldet,
 * statt als roher Fehler des JSON-Lesers; Fehlerantworten tragen Adresse und ungekuerzten Text fuer "Details".
 */
class UnerwarteteAntwortTest {

    private class Speicher : Ablage {
        val m = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun putString(key: String, value: String?) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
        override fun alle() = m.filterValues { it is String }.mapValues { it.value as String }
        override fun leeren() = m.clear()
    }

    private fun mitServer(code: Int, text: String, block: (GwClient, String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/token/") { x ->
            val b = text.toByteArray()
            x.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
            x.responseBody.use { it.write(b) }
        }
        server.start()
        try {
            block(GwClient(Speicher(), "gwAnd-Test"), "http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun leereAntwort() = mitServer(200, "") { c, adresse ->
        val e = assertFailsWith<UnerwarteteAntwort> { runBlocking { c.anmelden(adresse, "a", "b") } }
        assertTrue(e.adresse.endsWith("/api/token/"))
        assertEquals("", e.roh)
    }

    @Test
    fun htmlSeite() = mitServer(200, "<html><title>Router</title></html>") { c, adresse ->
        val e = assertFailsWith<UnerwarteteAntwort> { runBlocking { c.anmelden(adresse, "a", "b") } }
        assertTrue(e.roh.contains("Router"))
    }

    @Test
    fun fehlerMitDetails() = mitServer(500, "<html><title>Internal Server Error</title><p>Traceback …</p></html>") { c, adresse ->
        val e = assertFailsWith<ApiFehler> { runBlocking { c.anmelden(adresse, "a", "b") } }
        assertEquals("Internal Server Error", e.text)
        assertTrue(e.roh.contains("Traceback"))
        assertTrue(e.adresse.endsWith("/api/token/"))
    }
}
