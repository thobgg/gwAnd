package de.bgghome.gwand

import com.sun.net.httpserver.HttpServer
import de.bgghome.gwand.api.FotoZuGross
import de.bgghome.gwand.api.GwClient
import de.bgghome.gwand.daten.Bearbeiten
import de.bgghome.gwand.ui.FotoAktion
import de.bgghome.gwand.ui.fotoAktionen
import de.bgghome.gwand.ui.verbundenMit
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.about_server_desktop
import de.bgghome.gwand.res.about_server_desktop_old
import de.bgghome.gwand.res.about_server_web
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Fotos mit Gramps Desktop: Mobile Access (ab "media_upload") nimmt Bild, Person, Beschreibung und Hauptbild in einer
 * Anfrage an `/api/desktop/media/` und laesst es als Vorschlag warten. Gramps Web bleibt beim Weg ueber `/api/media/`.
 */
class DesktopFotoTest {

    private class Speicher : Ablage {
        val m = mutableMapOf<String, Any?>()
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun putString(key: String, value: String?) { m[key] = value }
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun putBoolean(key: String, value: Boolean) { m[key] = value }
        override fun alle() = m.filterValues { it is String }.mapValues { it.value as String }
        override fun leeren() = m.clear()
    }

    private class Anfrage(val methode: String, val pfad: String, val query: String?, val typ: String?, val rumpf: ByteArray)

    private fun mitServer(server: String, block: (GwClient, List<Anfrage>) -> Unit) {
        val gesehen = CopyOnWriteArrayList<Anfrage>()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fun antwort(x: com.sun.net.httpserver.HttpExchange, code: Int, text: String) {
            val b = text.toByteArray(); x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) }
        }
        http.createContext("/api/metadata/") { antwort(it, 200, """{"gramps_webapi":{"version":"3.26.0"},"server":$server,"database":{"name":"T"}}""") }
        http.createContext("/api/") { x ->
            gesehen += Anfrage(x.requestMethod, x.requestURI.path, x.requestURI.rawQuery, x.requestHeaders.getFirst("Content-Type"), x.requestBody.readBytes())
            antwort(x, 201, """{"proposal":"v7"}""")
        }
        http.start()
        try {
            val ablage = Speicher().apply {
                putString("basisUrl", "http://127.0.0.1:${http.address.port}")
                putString("accessToken", "t"); putString("refreshToken", "r")
            }
            block(GwClient(ablage, "gwAnd-Test"), gesehen)
        } finally {
            http.stop(0)
        }
    }

    private val bild = ByteArray(1000) { it.toByte() }

    @Test
    fun einSchrittMitPersonHauptbildUndBeschreibung() =
        mitServer("""{"name":"api4gramps-desktop","features":["proposals","media_upload"],"max_upload":4194304}""") { c, gesehen ->
            runBlocking { c.metadaten() }
            assertTrue(c.kann("media_upload")); assertEquals(4194304, c.fotoGrenze)
            runBlocking { Bearbeiten(c).fotoHinzu("p1", bild, "image/jpeg", "  Hochzeit in Lüneburg & Feier ", hauptbild = true) }
            val a = gesehen.single()
            assertEquals("POST", a.methode); assertEquals("/api/desktop/media/", a.pfad)
            assertTrue(a.typ.orEmpty().startsWith("image/jpeg"))
            assertContentEquals(bild, a.rumpf)
            val q = a.query.orEmpty().split('&').associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            assertEquals(mapOf("person" to "p1", "primary" to "1", "desc" to "Hochzeit in Lüneburg & Feier"), q)
        }

    @Test
    fun ohneBeschreibungKeinDescUndLangeWirdGekuerzt() =
        mitServer("""{"name":"api4gramps-desktop","features":["media_upload"]}""") { c, gesehen ->
            runBlocking { c.metadaten() }
            // Ohne gemeldete Grenze gelten 4 MiB
            assertEquals(GwClient.FOTO_GRENZE, c.fotoGrenze)
            assertEquals("v7", runBlocking { c.desktopFoto("p1", bild, "image/jpeg", " ", hauptbild = false) })
            assertEquals("person=p1&primary=0", gesehen[0].query)
            runBlocking { c.desktopFoto("p1", bild, "image/jpeg", "x".repeat(700), hauptbild = false) }
            assertEquals(500, gesehen[1].query.orEmpty().substringAfter("desc=").length)
        }

    @Test
    fun zuGrossesBildWirdNichtGesendet() =
        mitServer("""{"name":"api4gramps-desktop","features":["media_upload"],"max_upload":500}""") { c, gesehen ->
            runBlocking { c.metadaten() }
            val e = assertFailsWith<FotoZuGross> { runBlocking { c.desktopFoto("p1", bild, "image/jpeg", "", hauptbild = false) } }
            assertEquals(500, e.grenze)
            assertTrue(gesehen.isEmpty())
        }

    @Test
    fun ohneFaehigkeitKeinHinzufuegenUndGrampsWebUnveraendert() {
        mitServer("""{"name":"api4gramps-desktop","features":["proposals"]}""") { c, _ ->
            runBlocking { c.metadaten() }
            assertFalse(c.kann("media_upload"))
        }
        mitServer("""{"task_queue":true,"max_upload":1}""") { c, _ ->
            runBlocking { c.metadaten() }
            // Gramps Web kann es immer; eine fremde Angabe max_upload aendert dort nichts
            assertTrue(c.kann("media_upload")); assertEquals(GwClient.FOTO_GRENZE, c.fotoGrenze)
        }
    }

    @Test
    fun fotoMenueMitDesktopLeer() {
        assertEquals(listOf(FotoAktion.Hauptbild, FotoAktion.Gesichter, FotoAktion.Text), fotoAktionen(bild = true, bearbeitbar = true, erstes = false, mitDesktop = false))
        assertEquals(listOf(FotoAktion.Gesichter, FotoAktion.Text), fotoAktionen(bild = true, bearbeitbar = true, erstes = true, mitDesktop = false))
        assertEquals(listOf(FotoAktion.Gesichter, FotoAktion.Text), fotoAktionen(bild = true, bearbeitbar = false, erstes = false, mitDesktop = false))
        assertEquals(emptyList(), fotoAktionen(bild = true, bearbeitbar = true, erstes = false, mitDesktop = true))
        assertEquals(emptyList(), fotoAktionen(bild = false, bearbeitbar = true, erstes = false, mitDesktop = false))
    }

    /** „Ueber" nennt, womit die App verbunden ist; Mobile Access meldet seine Version erst ab 0.8.0. */
    @Test
    fun ueberNenntVersionDesServers() {
        mitServer("""{"name":"api4gramps-desktop","version":"0.8.0","features":[]}""") { c, _ ->
            runBlocking { c.metadaten() }
            assertEquals("0.8.0", c.mobileAccessVersion)
            assertEquals(Res.string.about_server_desktop to "0.8.0", verbundenMit(true, c.mobileAccessVersion, c.apiVersion))
        }
        mitServer("""{"name":"api4gramps-desktop","features":[]}""") { c, _ ->
            runBlocking { c.metadaten() }
            assertEquals(Res.string.about_server_desktop_old to null, verbundenMit(true, c.mobileAccessVersion, c.apiVersion))
        }
        mitServer("""{"task_queue":true,"version":"9"}""") { c, _ ->
            runBlocking { c.metadaten() }
            // Gramps Web: eine fremde Angabe server.version ist nicht die von Mobile Access
            assertEquals("", c.mobileAccessVersion)
            assertEquals(Res.string.about_server_web to "3.26.0", verbundenMit(false, c.mobileAccessVersion, c.apiVersion))
        }
        assertEquals(null, verbundenMit(false, "", ""))
    }
}
