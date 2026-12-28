package de.bgghome.gwand

import de.bgghome.gwand.api.ProfilEreignis
import de.bgghome.gwand.daten.Anzeige
import kotlin.test.Test
import kotlin.test.assertEquals

/** Kennzeichen ungenauer Daten in den Lebensjahren; Texte wie die Datumsanzeige von Gramps sie liefert. */
class LebensjahreTest {
    private fun l(g: String, t: String = "") = Anzeige.lebensdaten(ProfilEreignis(date = g), ProfilEreignis(date = t))

    @Test
    fun kennzeichen() {
        assertEquals("1850–1910", l("1850-03-04", "1910"))
        assertEquals("~1850–<1910", l("um 1850", "vor 1910"))
        assertEquals("~1850–>1910", l("estimated 1850", "after 1910"))
        assertEquals("<1850–~1910", l("antes de 1850", "entre 1910 y 1912"))
        assertEquals("~1850–", l("geschat omstreeks 1850"))
        assertEquals("1850–", l("ab 1850"))
        assertEquals("1750–", l("1750/51"))
        assertEquals(">1850–", l("na 1850"))
    }
}
