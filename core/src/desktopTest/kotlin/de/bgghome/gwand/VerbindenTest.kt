package de.bgghome.gwand

import de.bgghome.gwand.api.VerbindenAnfrage
import de.bgghome.gwand.api.verbindungAusLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** QR-Link aus api4gramps-desktop: Angaben hinter #, nur die eigene Domain, ohne Code oder Adresse nichts. */
class VerbindenTest {
    @Test
    fun linkMitAngabenHinterRaute() {
        assertEquals(
            VerbindenAnfrage("http://192.168.178.48:5059", "a-B_9", "Familie Müller"),
            verbindungAusLink("https://gwand.bgg-home.de/connect#url=http%3A%2F%2F192.168.178.48%3A5059%2F&code=a-B_9&tree=Familie%20M%C3%BCller"),
        )
    }

    @Test
    fun fremdeOderUnvollstaendigeLinks() {
        assertNull(verbindungAusLink("https://boese.example/connect#url=http%3A%2F%2Fx&code=1"))
        assertNull(verbindungAusLink("https://gwand.bgg-home.de/connect#url=http%3A%2F%2Fx"))
        assertNull(verbindungAusLink("https://gwand.bgg-home.de/connect#url=ftp%3A%2F%2Fx&code=1"))
        assertNull(verbindungAusLink("https://gwand.bgg-home.de/oidc/complete?code=1"))
        assertNull(verbindungAusLink(null))
    }
}
