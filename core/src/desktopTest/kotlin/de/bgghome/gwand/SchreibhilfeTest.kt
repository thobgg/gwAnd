package de.bgghome.gwand

import de.bgghome.gwand.daten.Schreibhilfe
import de.bgghome.webtrees.nativ.data.DateForm
import de.bgghome.webtrees.nativ.data.DatePart
import de.bgghome.webtrees.nativ.data.DateQualifier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchreibhilfeTest {

    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test
    fun datumHinUndZurueck() {
        val formen = listOf(
            DateForm(DateQualifier.EXACT, DatePart("14", 3, "1985")),
            DateForm(DateQualifier.EXACT, DatePart("", 3, "1985")),
            DateForm(DateQualifier.EXACT, DatePart("", 0, "1850")),
            DateForm(DateQualifier.ABOUT, DatePart("", 0, "1850")),
            DateForm(DateQualifier.BEFORE, DatePart("1", 5, "1900")),
            DateForm(DateQualifier.AFTER, DatePart("", 0, "1900")),
            DateForm(DateQualifier.BETWEEN, DatePart("", 0, "1850"), DatePart("", 0, "1860")),
            DateForm(DateQualifier.ESTIMATED, DatePart("", 0, "1850")),
            DateForm(DateQualifier.CALCULATED, DatePart("2", 7, "1850")),
            DateForm(DateQualifier.FROM_TO, DatePart("", 0, "1850"), DatePart("", 0, "1860")),
            DateForm(DateQualifier.FROM_TO, DatePart("", 0, "1850")),
        )
        for (f in formen) assertEquals(f, Schreibhilfe.eingabe(Schreibhilfe.datum(f)), "hin und zurueck: $f")
        val d = Schreibhilfe.datum(DateForm(DateQualifier.ABOUT, DatePart("3", 4, "1901")))!!
        assertEquals(listOf("3", "4", "1901", "false"), d["dateval"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("3", d["modifier"]!!.jsonPrimitive.content)
        assertNull(Schreibhilfe.datum(DateForm()))
        assertFailsWith<IllegalArgumentException> { Schreibhilfe.datum(DateForm(DateQualifier.EXACT, DatePart("3", 0, "1901"))) }
    }

    @Test
    fun geschaetztBerechnetUndSpanne() {
        fun d(f: DateForm) = Schreibhilfe.datum(f)!!
        fun int(o: kotlinx.serialization.json.JsonObject, k: String) = o[k].toString().toInt()
        val est = d(DateForm(DateQualifier.ESTIMATED, DatePart("", 0, "1850")))
        assertEquals(0, int(est, "modifier")); assertEquals(1, int(est, "quality"))
        val cal = d(DateForm(DateQualifier.CALCULATED, DatePart("", 0, "1850")))
        assertEquals(0, int(cal, "modifier")); assertEquals(2, int(cal, "quality"))
        val spanne = d(DateForm(DateQualifier.FROM_TO, DatePart("", 0, "1850"), DatePart("", 0, "1860")))
        assertEquals(5, int(spanne, "modifier")); assertEquals(8, spanne["dateval"]!!.toString().split(",").size)
        val ab = d(DateForm(DateQualifier.FROM_TO, DatePart("", 0, "1850")))
        assertEquals(7, int(ab, "modifier")); assertEquals(4, ab["dateval"]!!.toString().split(",").size)
        assertEquals(DateQualifier.ESTIMATED, Schreibhilfe.eingabe(est)?.qualifier)
    }

    @Test
    fun nichtDarstellbaresDatumBleibt() {
        // geschaetzt um (quality 1 mit modifier 3), julianisch, "bis" allein (modifier 8), reiner Text: nicht als Eingabe darstellbar
        assertNull(Schreibhilfe.eingabe(json("""{"dateval":[0,0,1850,false],"modifier":3,"quality":1,"calendar":0}""")))
        assertNull(Schreibhilfe.eingabe(json("""{"dateval":[1,1,1700,false],"modifier":0,"quality":0,"calendar":1}""")))
        assertNull(Schreibhilfe.eingabe(json("""{"dateval":[0,0,1860,false],"modifier":8,"quality":0,"calendar":0}""")))
        assertNull(Schreibhilfe.eingabe(json("""{"dateval":[0,0,0,false],"modifier":6,"quality":0,"calendar":0,"text":"Ostern"}""")))
        val e = json("""{"handle":"e","type":"Birth","date":{"dateval":[0,0,1850,false],"modifier":0,"quality":1},"place":"p","description":"x","citation_list":["c"]}""")
        val neu = Schreibhilfe.ereignisAendern(e, "Baptism", null, datumAendern = false, ort = "q", beschreibung = "y")
        assertEquals(e["date"], neu["date"], "Datum bleibt unangetastet")
        assertEquals(e["citation_list"], neu["citation_list"], "Zitate bleiben")
        assertEquals("Baptism", neu["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun ereignisseUndIndizes() {
        var p = json("""{"handle":"p","event_ref_list":[{"ref":"a","role":"Primary"}],"birth_ref_index":-1,"death_ref_index":-1,"attribute_list":[{"type":"X","value":"1"}]}""")
        p = Schreibhilfe.ereignisAnPerson(p, "geb", "Birth")
        assertEquals(1, p["birth_ref_index"]!!.jsonPrimitive.content.toInt())
        p = Schreibhilfe.ereignisAnPerson(p, "tod", "Death")
        assertEquals(2, p["death_ref_index"]!!.jsonPrimitive.content.toInt())
        p = Schreibhilfe.ereignisVerschieben(p, "tod", -2)
        assertEquals(listOf("tod", "a", "geb"), (p["event_ref_list"] as JsonArray).map { it.jsonObject["ref"]!!.jsonPrimitive.content })
        assertEquals(2, p["birth_ref_index"]!!.jsonPrimitive.content.toInt())
        assertEquals(0, p["death_ref_index"]!!.jsonPrimitive.content.toInt())
        p = Schreibhilfe.ereignisVonPerson(p, "tod")
        assertEquals(-1, p["death_ref_index"]!!.jsonPrimitive.content.toInt())
        assertEquals(1, p["birth_ref_index"]!!.jsonPrimitive.content.toInt())
        assertTrue((p["attribute_list"] as JsonArray).isNotEmpty(), "fremde Felder bleiben")
    }

    @Test
    fun nameUndFamilie() {
        val p = json("""{"handle":"p","gender":2,"primary_name":{"first_name":"A","call":"","title":"Dr.","surname_list":[{"surname":"von","primary":false},{"surname":"Alt","primary":true}]}}""")
        val n = Schreibhilfe.personAendern(p, "Anna", "Neu", "Anni", 0)["primary_name"]!!.jsonObject
        assertEquals("Anna", n["first_name"]!!.jsonPrimitive.content)
        assertEquals("Dr.", n["title"]!!.jsonPrimitive.content)
        assertEquals(listOf("von", "Neu"), n["surname_list"]!!.jsonArray.map { it.jsonObject["surname"]!!.jsonPrimitive.content })
        var f = Schreibhilfe.familie("f", "v", null, listOf("k1"))
        f = Schreibhilfe.kindHinzu(f, "k2"); f = Schreibhilfe.kindHinzu(f, "k2")
        f = Schreibhilfe.kindVerschieben(f, "k2", -1)
        assertEquals(listOf("k2", "k1"), f["child_ref_list"]!!.jsonArray.map { it.jsonObject["ref"]!!.jsonPrimitive.content })
        assertTrue(Schreibhilfe.hatElternteil(f, vater = true) && !Schreibhilfe.hatElternteil(f, vater = false))
        f = Schreibhilfe.elternteil(f, vater = false, person = "m")
        assertTrue(Schreibhilfe.hatElternteil(f, vater = false))
    }

    @Test
    fun medienUndBeziehungen() {
        var p = json("""{"handle":"p","media_list":[{"ref":"m1","rect":[]}],"person_ref_list":[]}""")
        p = Schreibhilfe.medienverweis(p, "m2")
        p = Schreibhilfe.hauptbild(p, "m2")
        assertEquals(listOf("m2", "m1"), p["media_list"]!!.jsonArray.map { it.jsonObject["ref"]!!.jsonPrimitive.content })
        p = Schreibhilfe.beziehung(p, "pate", "Pate")
        p = Schreibhilfe.beziehung(p, "pate", "Trauzeuge")
        p = Schreibhilfe.beziehungEntfernen(p, "pate", "Pate")
        assertEquals(listOf("Trauzeuge"), p["person_ref_list"]!!.jsonArray.map { it.jsonObject["rel"]!!.jsonPrimitive.content })
        assertTrue(Schreibhilfe.neuesHandle() != Schreibhilfe.neuesHandle())
        assertEquals(JsonPrimitive("x"), JsonObject(mapOf("a" to JsonPrimitive("x")))["a"])
    }

    @Test
    fun ausschnitteUndNotizen() {
        var p = json("""{"handle":"p","media_list":[{"ref":"a","rect":[],"citation_list":["c"]},{"ref":"g","rect":[]}]}""")
        p = Schreibhilfe.ausschnittSetzen(p, "g", listOf(10, 20, 30, 140))
        val g = p["media_list"]!!.jsonArray[1].jsonObject
        assertEquals(listOf(10, 20, 30, 100), g["rect"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() }, "an Ort und Stelle, auf 0..100 begrenzt")
        assertEquals("c", p["media_list"]!!.jsonArray[0].jsonObject["citation_list"]!!.jsonArray[0].jsonPrimitive.content)
        p = Schreibhilfe.ausschnittSetzen(p, "neu", listOf(1, 2, 3, 4))
        assertEquals(3, p["media_list"]!!.jsonArray.size)
        p = Schreibhilfe.ausschnittEntfernen(p, "g")
        assertTrue(p["media_list"]!!.jsonArray[1].jsonObject["rect"]!!.jsonArray.isEmpty())
        val m = Schreibhilfe.notizAn(Schreibhilfe.notizAn(json("""{"handle":"m","note_list":[]}"""), "n"), "n")
        assertEquals(1, m["note_list"]!!.jsonArray.size)
        assertEquals("Abschrift", Schreibhilfe.notiz("n", "Abschrift", "Transcript")["text"]!!.jsonObject["string"]!!.jsonPrimitive.content)
    }

    @Test
    fun rahmenUndAufgaben() {
        val a = de.bgghome.gwand.ui.Rahmen(10.0, 10.0, 20.0, 20.0)
        assertEquals(1.0, a.ueberdeckung(a), 1e-9)
        assertEquals(0.0, a.ueberdeckung(de.bgghome.gwand.ui.Rahmen(30.0, 30.0, 40.0, 40.0)), 1e-9)
        assertTrue(a.enthaelt(15.0, 15.0) && !a.enthaelt(25.0, 15.0))
        assertEquals(listOf(10, 10, 20, 20), de.bgghome.gwand.ui.Rahmen(9.6, 10.4, 19.5, 20.0).ganzzahlig)
        val t = de.bgghome.gwand.api.GrampsJson.decodeFromString(de.bgghome.gwand.api.Aufgabe.serializer(),
            """{"state":"SUCCESS","result":"\"Zeile 1\\nZeile 2\""}""")
        assertTrue(t.fertig)
        assertEquals("Zeile 1\nZeile 2", t.ergebnis)
    }
}

class TagUnmoeglichTest {
    @Test
    fun monatslaengeUndSchaltjahr() {
        assertTrue(de.bgghome.gwand.ui.tagUnmoeglich(DatePart("29", 2, "1900")))
        assertFalse(de.bgghome.gwand.ui.tagUnmoeglich(DatePart("29", 2, "2000")))
        assertTrue(de.bgghome.gwand.ui.tagUnmoeglich(DatePart("31", 4, "1850")))
        assertFalse(de.bgghome.gwand.ui.tagUnmoeglich(DatePart("31", 0, "1850")))
        assertFalse(de.bgghome.gwand.ui.tagUnmoeglich(DatePart("", 2, "1850")))
    }
}

class HauptereignisTest {
    private fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject

    @Test
    fun blosserTodWirdErgaenzt() {
        val p = json("""{"birth_ref_index":-1,"death_ref_index":1,"event_ref_list":[{"ref":"b"},{"ref":"t"}]}""")
        assertEquals("t", Schreibhilfe.hauptereignis(p, "Death"))
        assertNull(Schreibhilfe.hauptereignis(p, "Birth"))
        assertTrue(Schreibhilfe.ereignisLeer(json("""{"date":{"dateval":[0,0,0,false],"text":""},"place":"","description":""}""")))
        assertTrue(Schreibhilfe.ereignisLeer(json("""{"place":""}""")))
        assertFalse(Schreibhilfe.ereignisLeer(json("""{"date":{"dateval":[0,0,1900,false]},"place":""}""")))
        assertFalse(Schreibhilfe.ereignisLeer(json("""{"date":{"dateval":[0,0,0,false]},"place":"p1"}""")))
    }
}

class AlterTest {
    private fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject

    @Test
    fun alterAmVerweisWieGramps() {
        val p = json("""{"event_ref_list":[{"_class":"EventRef","ref":"t","attribute_list":[{"_class":"Attribute","type":{"_class":"AttributeType","value":5,"string":""},"value":"x"}]}]}""")
        val mit = Schreibhilfe.alterSetzen(p, "t", "72y 3m")
        assertEquals("72y 3m", Schreibhilfe.alterAmVerweis(mit, "t"))
        assertEquals(2, mit["event_ref_list"].toString().split("\"_class\":\"Attribute\"").size - 1, "anderes Attribut bleibt")
        assertEquals("80y", Schreibhilfe.alterAmVerweis(Schreibhilfe.alterSetzen(mit, "t", "80y"), "t"))
        assertEquals("", Schreibhilfe.alterAmVerweis(Schreibhilfe.alterSetzen(mit, "t", ""), "t"))
        // aus Gramps Desktop als Text
        assertEquals("62y", Schreibhilfe.alterAmVerweis(json("""{"event_ref_list":[{"ref":"t","attribute_list":[{"type":"Age","value":"62y"}]}]}"""), "t"))
    }

    @Test
    fun alterImSelbenSchrittWieDerNeueVerweis() {
        // Mit Gramps Desktop wartet der neue Verweis als Vorschlag; das Alter muss deshalb gleich mit
        val p = json("""{"event_ref_list":[],"death_ref_index":-1}""")
        val mit = Schreibhilfe.ereignisAnPerson(p, "tod", "Death", alter = "62y")
        assertEquals("62y", Schreibhilfe.alterAmVerweis(mit, "tod"))
        assertEquals("", Schreibhilfe.alterAmVerweis(Schreibhilfe.ereignisAnPerson(p, "tod", "Death"), "tod"))
        assertEquals("", Schreibhilfe.alterAmVerweis(Schreibhilfe.ereignisAnPerson(p, "tod", "Death", alter = ""), "tod"))
    }

    @Test
    fun geburtAusTodUndAlter() {
        assertEquals("11 DEC 1831", Schreibhilfe.gedcomDatum(DateForm(DateQualifier.EXACT, DatePart("11", 12, "1831"))))
        assertNull(Schreibhilfe.gedcomDatum(DateForm(DateQualifier.ABOUT, DatePart("", 0, "1831"))))
        val v = de.bgghome.webtrees.nativ.data.GeburtAusAlter.vorschlag("11 DEC 1831", "62y")!!
        val f = Schreibhilfe.ausGedcomBerechnet(v.gedcom)!!
        assertEquals(DateQualifier.CALCULATED, f.qualifier)
        assertEquals("1769", f.first.year)
        assertEquals(DatePart("12", 3, "1768"), Schreibhilfe.ausGedcomBerechnet("CAL 12 MAR 1768")!!.first)
        assertNull(Schreibhilfe.ausGedcomBerechnet("CAL @#DJULIAN@ 1500"))
    }
}
