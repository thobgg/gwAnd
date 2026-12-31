package de.bgghome.gwand

import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.Suchtreffer
import de.bgghome.gwand.daten.ExterneSuche
import de.bgghome.gwand.daten.Listen
import de.bgghome.gwand.daten.Listenart
import de.bgghome.gwand.daten.Listenfilter
import de.bgghome.gwand.daten.Suche
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Suche über alles, Listenfilter und externe Suche wie in Gramps Web 26.12.1 / API 3.27.4. */
class SucheTest {
    @Test
    fun wortanfangWieGrampsWeb() {
        assertEquals("Taufe*", Suche.anfrage("Taufe"))
        assertEquals("Heinrich Falk*", Suche.anfrage(" Heinrich Falk "))
        // Endet nicht auf Buchstabe oder Ziffer: unverändert (z. B. eigene Platzhalter oder Anführungszeichen)
        assertEquals("\"Am Kreuz\"", Suche.anfrage("\"Am Kreuz\""))
        assertEquals("", Suche.anfrage("  "))
    }

    // Form wie die Antworten des Testservers (Gramps Web 3.26, locale=de, profile=all), gekürzt
    private val treffer = GrampsJson.decodeFromString(ListSerializer(Suchtreffer.serializer()), """
        [{"object_type":"person","handle":"p1","object":{"gramps_id":"I0001","profile":{"name_given":"Jonas","name_surname":"Falkenrath",
            "birth":{"date":"1985-03-14","place_name":"Hannover"},"death":{}}}},
         {"object_type":"event","handle":"e1","object":{"gramps_id":"E1166","profile":{"type":"Geburt","date":"um 1759",
            "place":"Bad Bevensen, Uelzen","place_name":"Bad Bevensen","summary":"Geburt - Garbers, Jacob"}}},
         {"object_type":"citation","handle":"c1","object":{"gramps_id":"C1472","page":"Taufe 1901/47",
            "profile":{"date":"1901-08-21","page":"Taufe 1901/47","source":{"title":"Kirchenbuch Celle","author":"Ev.-luth."}}}},
         {"object_type":"note","handle":"n1","object":{"gramps_id":"N1511","type":"General",
            "text":{"string":"\n Die Werkstatt am Heiligen Kreuz\n\nJonas hat ..."}}},
         {"object_type":"family","handle":"f1","object":{"gramps_id":"F0033","profile":{"father":{"handle":"a","name_given":"Dirk","name_surname":"Ahlers"},
            "mother":{"handle":"b","name_given":"Renate","name_surname":"Ilgner"},"marriage":{"date":"1988-06-10"}}}},
         {"object_type":"source","handle":"s1","object":{"gramps_id":"S0001","title":"","author":"Amt"}}]
    """)

    @Test
    fun trefferzeilen() {
        val z = treffer.map { Suche.zeile(it) { t -> if (t == "General") "Allgemein" else t } }
        assertEquals(Suche.Zeile("Jonas Falkenrath", "1985–"), z[0])
        assertEquals(Suche.Zeile("Geburt - Garbers, Jacob", "um 1759 · Bad Bevensen"), z[1])
        assertEquals(Suche.Zeile("Taufe 1901/47", "Kirchenbuch Celle"), z[2])
        assertEquals(Suche.Zeile("Die Werkstatt am Heiligen Kreuz", "Allgemein"), z[3])
        assertEquals("Dirk Ahlers & Renate Ilgner", z[4].titel)
        // Ohne Titel: die Gramps-ID statt einer leeren Zeile
        assertEquals("S0001", z[5].titel)
    }

    @Test
    fun anrissKuerzt() {
        assertEquals("abc", Suche.anriss("\n\nabc\nzweite"))
        assertEquals(10, Suche.anriss("x".repeat(50), 10).length)
        assertTrue(Suche.anriss("x".repeat(50), 10).endsWith("…"))
    }

    @Test
    fun listenregelnWieFilterDefinitions() {
        assertNull(Listen.regeln(Listenart.Ereignisse, Listenfilter()))
        assertEquals(
            """{"function":"and","rules":[{"name":"HasTag","values":["Blog"]},{"name":"HasType","values":["Birth"]},{"name":"HasData","values":["","between 1800 and 1850","","Taufe"]}]}""",
            Listen.regeln(Listenart.Ereignisse, Listenfilter(tag = "Blog", typ = "Birth", vonJahr = "1800", bisJahr = "1850", text = "Taufe")),
        )
        // Nur ein Jahr: offener Zeitraum
        assertEquals("""{"function":"and","rules":[{"name":"HasData","values":["","between 1900 and 9999","",""]}]}""",
            Listen.regeln(Listenart.Ereignisse, Listenfilter(vonJahr = "1900")))
        assertEquals("""{"function":"and","rules":[{"name":"HasRelType","values":["Married"]}]}""",
            Listen.regeln(Listenart.Familien, Listenfilter(typ = "Married", text = "wird ignoriert")))
        assertEquals("""{"function":"and","rules":[{"name":"MatchesRegexpOf","values":["a\\.b \\(c\\)"]}]}""",
            Listen.regeln(Listenart.Notizen, Listenfilter(text = "a.b (c)")))
    }

    @Test
    fun externeSucheFuelltVorlagen() {
        val p = GrampsJson.decodeFromString(de.bgghome.gwand.api.PersonProfil.serializer(), """
            {"handle":"p","name_given":"Johann Heinrich","name_surname":"Falkenrath",
             "birth":{"date":"1850-04-02","place":"Celle, Niedersachsen","place_name":"Celle"},"death":{"date":"um 1920"}}""")
        val w = ExterneSuche.werte(p)
        assertEquals("Heinrich", w["name_middle"])
        assertEquals("1850", w["birth_year"])
        assertEquals("1920", w["death_year"])
        assertEquals("Celle", w["place_name"])
        val compgen = ExterneSuche.SEITEN.first { it.name == "CompGen" }
        assertEquals("https://meta.genealogy.net/search?lastname=Falkenrath&placename=Celle", ExterneSuche.adresse(compgen, w))
        val fs = ExterneSuche.SEITEN.first { it.name == "FamilySearch" }
        assertTrue(ExterneSuche.adresse(fs, w).contains("q.givenName=Johann%20Heinrich&q.surname=Falkenrath"))
        assertEquals(8, ExterneSuche.SEITEN.size)
    }
}
