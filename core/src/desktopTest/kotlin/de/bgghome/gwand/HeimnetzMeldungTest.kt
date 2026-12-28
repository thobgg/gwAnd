package de.bgghome.gwand

import de.bgghome.gwand.api.heimnetzNichtErreichbar
import de.bgghome.gwand.api.ohneEigeneAdresse
import de.bgghome.gwand.api.verbindungGescheitert
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Keine Verbindung zu einer Heimnetz-Adresse: eigene Meldung statt des Textes der Ausnahme. */
class HeimnetzMeldungTest {
    private val desktop = "http://192.168.178.42:5059"

    @Test
    fun zeitBeimVerbindenAbgelaufen() {
        // Wortlaut von Android, so in gwAnd 1.5.2 angezeigt (Handy im Mobilfunk, Adresse aus fremdem Heimnetz)
        val android = SocketTimeoutException("failed to connect to /192.168.178.42 (port 5059) from /10.0.0.2 (port 45562) after 20000ms")
        assertTrue(heimnetzNichtErreichbar(android, desktop))
        assertTrue(heimnetzNichtErreichbar(SocketTimeoutException("Connect timed out"), desktop))
    }

    @Test
    fun abgelehntOderKeinWeg() {
        assertTrue(heimnetzNichtErreichbar(ConnectException("Failed to connect to /192.168.178.42:5059"), desktop))
        assertTrue(heimnetzNichtErreichbar(NoRouteToHostException("No route to host"), desktop))
        assertTrue(heimnetzNichtErreichbar(ConnectException("x"), "http://diskstation:5000"))
    }

    @Test
    fun erreichbarAberLangsamIstEtwasAnderes() {
        assertFalse(heimnetzNichtErreichbar(SocketTimeoutException("timeout"), desktop))
        assertFalse(heimnetzNichtErreichbar(SocketTimeoutException("Read timed out"), desktop))
        assertFalse(heimnetzNichtErreichbar(IOException("unexpected end of stream"), desktop))
    }

    @Test
    fun oeffentlicherServerBehaeltSeineMeldung() {
        assertFalse(heimnetzNichtErreichbar(ConnectException("x"), "https://gramps.example.org"))
        assertFalse(heimnetzNichtErreichbar(ConnectException("x"), ""))
        assertTrue(verbindungGescheitert(ConnectException("x")))  // eigene Meldung mit der Serveradresse
    }

    @Test
    fun eigeneAdresseDesHandysErscheintNie() {
        assertEquals(
            "failed to connect to /192.168.178.42 (port 5059) after 20000ms",
            ohneEigeneAdresse("failed to connect to /192.168.178.42 (port 5059) from /203.0.113.7 (port 45562) after 20000ms"),
        )
        assertEquals(
            "failed to connect to example.org/2001:db8::1 (port 443) after 5000ms: isConnected failed: ECONNREFUSED",
            ohneEigeneAdresse("failed to connect to example.org/2001:db8::1 (port 443) from /2001:db8:1::5%rmnet0 (port 39012) after 5000ms: isConnected failed: ECONNREFUSED"),
        )
        assertEquals("Read timed out", ohneEigeneAdresse("Read timed out"))
    }
}
