package de.bgghome.gwand

import de.bgghome.gwand.api.GwClient
import kotlin.test.Test
import kotlin.test.assertEquals

/** Eingegebene oder aus dem Browser kopierte Adressen werden auf die Adresse des Servers gekuerzt. */
class AdresseTest {
    private fun n(s: String) = GwClient.normalisieren(s)

    @Test
    fun kopierteSeiten() {
        assertEquals("https://gramps.example.org", n("https://gramps.example.org/person/I0044"))
        assertEquals("https://gramps.example.org", n("https://gramps.example.org/login?next=%2F"))
        assertEquals("https://gramps.example.org", n("https://gramps.example.org/people#oben"))
        assertEquals("https://gramps.example.org", n("https://gramps.example.org/api/people/"))
        assertEquals("http://192.168.178.73:8096", n("192.168.178.73:8096/tree"))
    }

    @Test
    fun proxyPfadBleibt() {
        assertEquals("https://example.org/gramps", n("https://example.org/gramps/person/I1"))
        assertEquals("https://example.org/gramps", n("https://example.org/gramps/"))
    }
}
