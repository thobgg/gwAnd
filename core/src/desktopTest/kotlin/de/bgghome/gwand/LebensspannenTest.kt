package de.bgghome.gwand

import de.bgghome.gwand.api.Ereignis
import de.bgghome.gwand.api.GrampsDatum
import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.daten.Baumbedarf
import de.bgghome.gwand.daten.Datumsteile
import de.bgghome.gwand.daten.Lebensbalken
import de.bgghome.gwand.daten.Lebensspannen
import de.bgghome.gwand.daten.Verlauf
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rechnung des Lebensspannen-Diagramms nach Gramps Web (charts/LifespanChart.js). */
class LebensspannenTest {
    private val heute = LocalDate.of(2026, 12, 31)
    private val heuteTag = Lebensspannen.tageszahl(heute).toDouble()

    private fun tz(jahr: Int, monat: Int = 1, tag: Int = 1) = Lebensspannen.tageszahl(LocalDate.of(jahr, monat, tag))

    /** Ein Gramps-Datum, wie die API es liefert; der Sortierwert gehoert zum ersten Datum. */
    private fun datum(jahr: Int, monat: Int = 0, tag: Int = 0, modifier: Int = 0, quality: Int = 0, bis: Triple<Int, Int, Int>? = null): String {
        val ende = bis?.let { ", ${it.third}, ${it.second}, ${it.first}, false" } ?: ""
        return """{"dateval": [$tag, $monat, $jahr, false$ende], "modifier": $modifier, "quality": $quality, "year": $jahr,""" +
            """ "sortval": ${tz(jahr, maxOf(1, monat), maxOf(1, tag))}}"""
    }
    private fun d(json: String) = GrampsJson.decodeFromString(GrampsDatum.serializer(), json)

    // ── Datumsrechnung ───────────────────────────────────────────────

    @Test fun tageszahlIstJulianisch() {
        // Der Testserver liefert fuer den 14.3.1985 den Sortierwert 2446139, fuer den 18.6.2015 den Wert 2457192
        assertEquals(2446139, Lebensspannen.tageszahl(LocalDate.of(1985, 3, 14)))
        assertEquals(LocalDate.of(2015, 6, 18), Lebensspannen.datum(2457192))
        assertEquals(LocalDate.of(1970, 1, 1), Lebensspannen.datum(2440588))
        assertEquals(1985, Lebensspannen.jahr(2446139.5))
    }

    @Test fun jahreAddieren() {
        assertEquals(tz(1900, 5, 17).toDouble(), Lebensspannen.plusJahre(tz(1850, 5, 17).toDouble(), 50))
        assertEquals(tz(1800, 5, 17) + 0.25, Lebensspannen.plusJahre(tz(1850, 5, 17) + 0.25, -50))
        assertEquals(tz(1901, 2, 28).toDouble(), Lebensspannen.plusJahre(tz(1904, 2, 29).toDouble(), -3))
    }

    @Test fun fehlenderTagUndMonatGeltenAlsErster() {
        assertEquals(tz(1850, 1, 1).toDouble(), Lebensspannen.tageszahl(0, 0, 1850))
        assertEquals(tz(1850, 7, 1).toDouble(), Lebensspannen.tageszahl(0, 7, 1850))
        // Unmoegliche Tage laufen ueber statt zu scheitern
        assertEquals(tz(1850, 3, 3).toDouble(), Lebensspannen.tageszahl(31, 2, 1850))
    }

    @Test fun teileAusDatevalSonstAusDemSortierwert() {
        assertEquals(Datumsteile(0, 7, 1850), Lebensspannen.teile(d(datum(1850, 7))))
        assertEquals(Datumsteile(14, 3, 1985), Lebensspannen.teile(d("""{"dateval": [], "sortval": 2446139}""")))
    }

    @Test fun alterZaehltDenGeburtstagNurMitMonat() {
        val geburt = Datumsteile(14, 3, 1985)
        assertEquals(29, Lebensspannen.alter(geburt, Datumsteile(13, 3, 2015)))
        assertEquals(30, Lebensspannen.alter(geburt, Datumsteile(14, 3, 2015)))
        assertEquals(29, Lebensspannen.alter(geburt, Datumsteile(0, 2, 2015)))
        // Gleicher Monat ohne Tag, oder gar kein Monat: das volle Jahr zaehlt
        assertEquals(30, Lebensspannen.alter(geburt, Datumsteile(0, 3, 2015)))
        assertEquals(30, Lebensspannen.alter(geburt, Datumsteile(0, 0, 2015)))
        assertEquals(30, Lebensspannen.alter(Datumsteile(0, 0, 1985), Datumsteile(1, 1, 2015)))
    }

    @Test fun raenderUnsichererDaten() {
        val genau = Lebensspannen.rand(d(datum(1850, 5, 17)))
        assertEquals(genau.von, genau.bis); assertFalse(genau.unsicher)

        val vor = Lebensspannen.rand(d(datum(1850, 5, 17, modifier = 1)))
        assertEquals(tz(1800, 5, 17).toDouble(), vor.von); assertEquals(tz(1850, 5, 17).toDouble(), vor.bis); assertTrue(vor.unsicher)

        val nach = Lebensspannen.rand(d(datum(1850, 5, 17, modifier = 2)))
        assertEquals(tz(1850, 5, 17).toDouble(), nach.von); assertEquals(tz(1900, 5, 17).toDouble(), nach.bis)

        val um = Lebensspannen.rand(d(datum(1850, modifier = 3)))
        assertEquals(tz(1825).toDouble(), um.von); assertEquals(tz(1875).toDouble(), um.bis); assertTrue(um.unsicher)
        val geschaetzt = Lebensspannen.rand(d(datum(1850, quality = 1)))
        assertEquals(um, geschaetzt)
        // Berechnet (quality 2) ist nicht unsicher
        assertFalse(Lebensspannen.rand(d(datum(1850, quality = 2))).unsicher)

        for (modifier in listOf(4, 5)) {
            val zwischen = Lebensspannen.rand(d(datum(1850, modifier = modifier, bis = Triple(1855, 6, 0))))
            assertEquals(tz(1850).toDouble(), zwischen.von); assertEquals(tz(1855, 6, 1).toDouble(), zwischen.bis); assertTrue(zwischen.unsicher)
        }
        // "von" (6) und "bis" (7) kennt die Quelle nicht: genaues Datum
        assertFalse(Lebensspannen.rand(d(datum(1850, modifier = 6))).unsicher)
        assertTrue(Lebensspannen.unsicher(d(datum(1850, modifier = 3))))
        assertFalse(Lebensspannen.unsicher(null))
    }

    // ── Balken ───────────────────────────────────────────────────────

    @Test fun balkenMitGenauenDaten() {
        val b = Lebensspannen.balken(d(datum(1850, 5, 17)), d(datum(1920, 1, 2)), lebt = false, heute = heuteTag)
        assertEquals(Lebensbalken(tz(1850, 5, 17).toDouble(), tz(1920, 1, 2).toDouble(), emptyList()), b)
    }

    @Test fun balkenLebenderEndetHeute() {
        val b = Lebensspannen.balken(d(datum(1985, 3, 14)), null, lebt = true, heute = heuteTag)!!
        assertEquals(heuteTag, b.ende); assertTrue(b.verlaeufe.isEmpty())
        assertNull(Lebensspannen.balken(null, null, lebt = true, heute = heuteTag), "lebend ohne Geburt: nichts zu zeichnen")
        assertNull(Lebensspannen.balken(null, null, lebt = false, heute = heuteTag))
    }

    @Test fun balkenOhneEndeLaeuftFuenfzigJahreAus() {
        val b = Lebensspannen.balken(d(datum(1850, 5, 17)), null, lebt = false, heute = heuteTag)!!
        assertEquals(tz(1900, 5, 17).toDouble(), b.ende)
        assertEquals(listOf(Verlauf(tz(1850, 5, 17).toDouble(), tz(1900, 5, 17).toDouble(), ein = false)), b.verlaeufe)
    }

    @Test fun balkenOhneGeburtBeginntFuenfzigJahreVorDemTod() {
        val b = Lebensspannen.balken(null, d(datum(1920, 1, 2)), lebt = false, heute = heuteTag)!!
        assertEquals(tz(1870, 1, 2).toDouble(), b.start); assertEquals(tz(1920, 1, 2).toDouble(), b.ende)
        assertEquals(listOf(Verlauf(tz(1870, 1, 2).toDouble(), tz(1920, 1, 2).toDouble(), ein = true)), b.verlaeufe)
        // Mit unsicherem Tod kommt dessen Verlauf dazu
        val um = Lebensspannen.balken(null, d(datum(1920, modifier = 3)), lebt = false, heute = heuteTag)!!
        assertEquals(tz(1845).toDouble(), um.start); assertEquals(tz(1945).toDouble(), um.ende)
        assertEquals(listOf(Verlauf(tz(1845).toDouble(), tz(1895).toDouble(), true), Verlauf(tz(1895).toDouble(), tz(1945).toDouble(), false)), um.verlaeufe)
    }

    @Test fun balkenMitUnsichererGeburtUndGenauemTod() {
        val b = Lebensspannen.balken(d(datum(1850, modifier = 3)), d(datum(1920, 1, 2)), lebt = false, heute = heuteTag)!!
        assertEquals(tz(1825).toDouble(), b.start)
        assertEquals(listOf(Verlauf(tz(1825).toDouble(), tz(1875).toDouble(), ein = true)), b.verlaeufe)
        val vor = Lebensspannen.balken(d(datum(1850, 5, 17)), d(datum(1920, modifier = 1)), lebt = false, heute = heuteTag)!!
        assertEquals(listOf(Verlauf(tz(1870).toDouble(), tz(1920).toDouble(), ein = false)), vor.verlaeufe)
    }

    @Test fun balkenOhneSicherenTeil() {
        // Beide Daten "um": bis zur Mitte des Lebens ein, von dort aus
        val b = Lebensspannen.balken(d(datum(1850, modifier = 3)), d(datum(1920, modifier = 3)), lebt = false, heute = heuteTag)!!
        val mitte = ((tz(1825).toDouble() + tz(1875)) / 2 + (tz(1895).toDouble() + tz(1945)) / 2) / 2
        assertEquals(listOf(Verlauf(tz(1825).toDouble(), mitte, true), Verlauf(mitte, tz(1945).toDouble(), false)), b.verlaeufe)
        // "nach 1850" und "vor 1880" ueberlappen: ebenso
        val c = Lebensspannen.balken(d(datum(1850, modifier = 2)), d(datum(1880, modifier = 1)), lebt = false, heute = heuteTag)!!
        assertEquals(2, c.verlaeufe.size); assertEquals(c.verlaeufe[0].bis, c.verlaeufe[1].von)
        // "vor 1850" und "nach 1920" ueberlappen nicht: zwei getrennte Verlaeufe mit sicherem Teil dazwischen
        val e = Lebensspannen.balken(d(datum(1850, modifier = 1)), d(datum(1920, modifier = 2)), lebt = false, heute = heuteTag)!!
        assertEquals(listOf(Verlauf(tz(1800).toDouble(), tz(1850).toDouble(), true), Verlauf(tz(1920).toDouble(), tz(1970).toDouble(), false)), e.verlaeufe)
    }

    @Test fun deckkraftUndStufen() {
        val b = Lebensbalken(0.0, 100.0, listOf(Verlauf(0.0, 20.0, true), Verlauf(60.0, 100.0, false)))
        assertEquals(0f, Lebensspannen.deckkraft(0.0, b.verlaeufe))
        assertEquals(0.5f, Lebensspannen.deckkraft(10.0, b.verlaeufe))
        assertEquals(1f, Lebensspannen.deckkraft(40.0, b.verlaeufe))
        assertEquals(0.5f, Lebensspannen.deckkraft(80.0, b.verlaeufe))
        assertEquals(0f, Lebensspannen.deckkraft(100.0, b.verlaeufe))
        assertEquals(listOf(0f to 0f, 0.2f to 1f, 0.6f to 1f, 1f to 0f), Lebensspannen.stufen(b))
        assertEquals(listOf(0.0 to 20.0, 60.0 to 100.0), Lebensspannen.gestrichelt(b))
        assertEquals(listOf(20.0 to 60.0), Lebensspannen.durchgezogen(b))
        // Ohne Verlauf: voll deckend, ganz durchgezogen
        val fest = Lebensbalken(0.0, 100.0, emptyList())
        assertEquals(listOf(0f to 1f, 1f to 1f), Lebensspannen.stufen(fest))
        assertEquals(listOf(0.0 to 100.0), Lebensspannen.durchgezogen(fest))
        // Aneinander stossende Verlaeufe verschmelzen
        val ganz = Lebensbalken(0.0, 100.0, listOf(Verlauf(0.0, 50.0, true), Verlauf(50.0, 100.0, false)))
        assertEquals(listOf(0.0 to 100.0), Lebensspannen.gestrichelt(ganz)); assertTrue(Lebensspannen.durchgezogen(ganz).isEmpty())
    }

    // ── Aufbau ───────────────────────────────────────────────────────

    private fun ereignis(art: String, datum: String?) = """{"type": "$art"${datum?.let { ", \"date\": $it" } ?: ""}}"""
    private fun familie(handle: String, vater: String?, mutter: String?, kinder: List<String> = emptyList(), ereignisse: List<String> = emptyList()) =
        """{"handle": "$handle", "father_handle": ${vater?.let { "\"$it\"" }}, "mother_handle": ${mutter?.let { "\"$it\"" }},""" +
            """ "child_ref_list": [${kinder.joinToString { """{"ref": "$it"}""" }}], "event_ref_list": [${ereignisse.joinToString { """{"ref": "$it"}""" }}]}"""

    private fun person(handle: String, vorname: String, geschlecht: String, geburt: String?, tod: String?, eltern: String? = null,
                       familien: List<String> = emptyList(), todOhneDatum: Boolean = false, nachname: String = "Falkenrath"): String {
        val ereignisse = listOfNotNull(geburt?.let { ereignis("Birth", it) }, tod?.let { ereignis("Death", it) }, if (todOhneDatum) ereignis("Death", null) else null)
        val todIndex = if (tod != null || todOhneDatum) (if (geburt != null) 1 else 0) else -1
        return """{"handle": "$handle", "gramps_id": "I$handle", "birth_ref_index": ${if (geburt != null) 0 else -1}, "death_ref_index": $todIndex,
            "profile": {"name_given": "$vorname", "name_surname": "$nachname", "sex": "$geschlecht"},
            "extended": {"events": [${ereignisse.joinToString()}], ${eltern?.let { "\"primary_parent_family\": $it," } ?: ""} "families": [${familien.joinToString()}]}}"""
    }

    private val elternfamilie = familie("fe", "v", "m", listOf("p"), listOf("e1", "e2"))
    private val vatersEltern = familie("fv", "vv", "vm", listOf("v"))
    private val eigeneFamilie = familie("f1", "p", "x", listOf("k1", "k2"), listOf("e3"))
    private val zweiteFamilie = familie("f2", "p", null, listOf("k2", "k3"))
    private val personen: List<GrampsPerson> = GrampsJson.decodeFromString(ListSerializer(GrampsPerson.serializer()), "[" + listOf(
        person("p", "Jonas", "M", datum(1985, 3, 14), null, eltern = elternfamilie, familien = listOf(eigeneFamilie, zweiteFamilie)),
        person("v", "Karl", "M", datum(1950, modifier = 3), datum(2010, 6, 1), eltern = vatersEltern, familien = listOf(elternfamilie)),
        person("m", "Anna", "F", datum(1955, 2, 3), null, familien = listOf(elternfamilie), nachname = "Brinkmann"),
        person("vv", "Ernst", "M", datum(1900, 4, 5), null, familien = listOf(vatersEltern)),
        person("vm", "Ida", "F", null, null, familien = listOf(vatersEltern), todOhneDatum = true, nachname = ""),
        person("k2", "Mia", "F", datum(2016, 8, 9), null, eltern = zweiteFamilie),
        person("k1", "Ben", "M", datum(2012, 3, 15), null, eltern = eigeneFamilie),
        person("k3", "Tom", "M", null, null, eltern = zweiteFamilie),
    ).joinToString() + "]")
    private val heiraten = mapOf(
        "e1" to Ereignis("e1", type = "Engagement", date = d(datum(1982, 1, 1))),
        "e2" to Ereignis("e2", type = "Marriage", date = d(datum(1983, 5, 12))),
        "e3" to Ereignis("e3", type = "Marriage", date = GrampsDatum()),
    )

    @Test fun reihenfolgeUndGenerationen() {
        val dia = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute)
        // Aelteste Generation oben, darin Vater vor Mutter; die Mittelperson; zuletzt die Kinder in der Reihenfolge der Familien
        assertEquals(listOf("pff", "pfm", "pf", "pm", "p", "pc0", "pc1", "pc2"), dia.zeilen.map { it.schluessel })
        assertEquals(listOf("vv", "vm", "v", "m", "p", "k1", "k2", "k3"), dia.zeilen.map { it.handle })
        assertEquals(listOf(2, 2, 1, 1, 0, -1, -1, -1), dia.zeilen.map { it.generation })
        assertEquals("Falkenrath, Jonas", dia.zeilen[4].name)
        assertEquals("Ida", dia.zeilen[1].name)
        assertEquals(setOf("pff" to "pf", "pfm" to "pf", "pf" to "p", "pm" to "p", "p" to "pc0", "p" to "pc1", "p" to "pc2"), dia.kanten.map { it.eltern to it.kind }.toSet())
    }

    @Test fun generationenBegrenzenDieVorfahren() {
        val dia = Lebensspannen.bauen("p", personen, 1, emptyMap(), heute)
        assertEquals(listOf("pf", "pm", "p", "pc0", "pc1", "pc2"), dia.zeilen.map { it.schluessel })
        assertTrue(Lebensspannen.bauen("fehlt", personen, 3, emptyMap(), heute).zeilen.isEmpty())
    }

    @Test fun einKindInZweiFamilienStehtEinmal() {
        // k2 steht in f1 und f2, seine Elternfamilie ist f2: es zaehlt dort, also nach k1
        val nachHandle = personen.associateBy { it.handle }
        assertEquals(listOf("k1", "k2", "k3"), Lebensspannen.kinder(nachHandle.getValue("p"), nachHandle))
        // Ohne Angabe der Elternfamilie zaehlt die erste Familie
        val ohne = nachHandle - "k2"
        assertEquals(listOf("k1", "k2", "k3"), Lebensspannen.kinder(nachHandle.getValue("p"), ohne))
        // Wer in der Familie nur Kind ist, hat dort keine Kinder
        assertTrue(Lebensspannen.kinder(nachHandle.getValue("k1"), nachHandle).isEmpty())
    }

    @Test fun lebendVerstorbenUndAelterAlsHundert() {
        val z = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute).zeilen.associateBy { it.handle }
        // Lebend: Balken bis heute, Jahre mit offenem Ende, Alter ohne Sterbezeichen
        val jonas = z.getValue("p")
        assertTrue(jonas.lebt); assertEquals("1985–", jonas.jahre); assertEquals(heuteTag, jonas.balken!!.ende); assertEquals("41", jonas.endtext())
        // Verstorben mit ungefaehrer Geburt: Alter mit Tilde
        val karl = z.getValue("v")
        assertFalse(karl.lebt); assertEquals("1950–2010", karl.jahre); assertEquals("† ~60", karl.endtext())
        // Ohne Sterbeereignis, aber vor mehr als 100 Jahren geboren: gilt als verstorben, Ende unbekannt
        val ernst = z.getValue("vv")
        assertFalse(ernst.lebt); assertEquals("1900–?", ernst.jahre); assertEquals("", ernst.endtext())
        assertEquals(tz(1950, 4, 5).toDouble(), ernst.balken!!.ende)
        // Sterbeereignis ohne Datum und keine Geburt: kein Balken, keine Jahre
        val ida = z.getValue("vm")
        assertFalse(ida.lebt); assertNull(ida.balken); assertEquals("", ida.jahre)
        // Weder Ereignis noch Datum: gilt als lebend, aber es gibt nichts zu zeichnen
        val tom = z.getValue("k3")
        assertTrue(tom.lebt); assertNull(tom.balken); assertEquals("", tom.endtext())
    }

    @Test fun genauHundertJahreAltLebtNoch() {
        fun lebt(geburt: String) = Lebensspannen.bauen("a", GrampsJson.decodeFromString(ListSerializer(GrampsPerson.serializer()),
            "[" + person("a", "A", "F", geburt, null) + "]"), 3, emptyMap(), heute).zeilen.single().lebt
        assertTrue(lebt(datum(1926, 12, 31)))
        assertFalse(lebt(datum(1926, 12, 30)))
    }

    @Test fun kindmarkenMitAlterDesElternteils() {
        val z = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute).zeilen.associateBy { it.handle }
        // k3 hat kein Geburtsdatum: keine Marke
        assertEquals(listOf(tz(2012, 3, 15).toDouble() to 27, tz(2016, 8, 9).toDouble() to 31), z.getValue("p").kinder.map { it.tag to it.alter })
        assertEquals(listOf("Falkenrath, Ben", "Falkenrath, Mia"), z.getValue("p").kinder.map { it.name })
        assertEquals(listOf(30), z.getValue("m").kinder.map { it.alter })
        assertEquals(listOf(35), z.getValue("v").kinder.map { it.alter })
        // Elternteil ohne Geburtsdatum: Marke ohne Alter
        assertEquals(listOf<Int?>(null), z.getValue("vm").kinder.map { it.alter })
        assertEquals(tz(2012, 3, 15).toDouble(), z.getValue("k1").geburt)
    }

    @Test fun heiratenNurMitDatumUndArt() {
        assertEquals(setOf("e1", "e2", "e3"), Lebensspannen.familienEreignisse(personen))
        val ohne = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute).zeilen
        assertTrue(ohne.all { it.heiraten.isEmpty() })
        val z = Lebensspannen.bauen("p", personen, 3, heiraten, heute).zeilen.associateBy { it.handle }
        // Die Verlobung zaehlt nicht, die Heirat ohne Datum auch nicht
        assertEquals(listOf(tz(1983, 5, 12).toDouble()), z.getValue("v").heiraten)
        assertEquals(listOf(tz(1983, 5, 12).toDouble()), z.getValue("m").heiraten)
        assertTrue(z.getValue("p").heiraten.isEmpty())
    }

    @Test fun zeitachseUmfasstAlleBalkenUndHeute() {
        val dia = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute)
        val von = tz(1900, 4, 5).toDouble()
        val spanne = heuteTag - von
        assertEquals(von - spanne * 0.03, dia.von, 1e-6)
        assertEquals(heuteTag + spanne * 0.03, dia.bis, 1e-6)
        assertEquals(heuteTag, dia.heute)
    }

    // ── Anordnung, Achse, Zoom ───────────────────────────────────────

    @Test fun anordnungBreitUndSchmal() {
        val zeilen = Lebensspannen.bauen("p", personen, 3, emptyMap(), heute).zeilen
        val breit = Lebensspannen.anordnen(zeilen, 900f)
        assertFalse(breit.schmal); assertEquals(220f, breit.links); assertEquals(50f, breit.rechts); assertEquals(40f, breit.bahn)
        assertEquals(listOf(2, 1, 0, -1), breit.koepfe.map { it.generation })
        // Rand 24, Kopf 34, dann die Mitte der ersten Bahn
        assertEquals(24f + 34f + 20f, breit.balkenMitte.getValue("pff"))
        assertEquals(24f + 34f + 40f + 20f, breit.balkenMitte.getValue("pfm"))
        assertEquals(24f + 34f + 80f + 17f, breit.koepfe[1].y)
        assertEquals(24f + 4 * 34f + 8 * 40f + 36f, breit.hoehe)

        val schmal = Lebensspannen.anordnen(zeilen, 400f)
        assertTrue(schmal.schmal); assertEquals(10f, schmal.links); assertEquals(40f, schmal.rechts); assertEquals(56f, schmal.bahn)
        // Der Balken sitzt unten in der hoeheren Bahn, darueber stehen Name und Jahre
        assertEquals(24f + 34f + 56f - 9f - 4f, schmal.balkenMitte.getValue("pff"))
        assertEquals(24f + 34f, schmal.bahnOben.getValue("pff"))
        assertTrue(Lebensspannen.anordnen(zeilen, 559f).schmal); assertFalse(Lebensspannen.anordnen(zeilen, 560f).schmal)
    }

    @Test fun achsenmarken() {
        val jahrzehnte = Lebensspannen.achse(tz(1893, 6, 1).toDouble(), tz(2030, 1, 1).toDouble(), 8)
        assertEquals(listOf(1900, 1920, 1940, 1960, 1980, 2000, 2020), jahrzehnte.map { it.jahr })
        assertTrue(jahrzehnte.all { it.monat == 0 }); assertEquals(tz(1900).toDouble(), jahrzehnte.first().tag)
        // Weit hineingezoomt: Monate, der Januar traegt das Jahr
        val monate = Lebensspannen.achse(tz(1985, 11, 15).toDouble(), tz(1986, 4, 15).toDouble(), 6)
        assertEquals(listOf(1985 to 12, 1986 to 0, 1986 to 2, 1986 to 3, 1986 to 4), monate.map { it.jahr to it.monat })
        assertTrue(Lebensspannen.achse(5.0, 5.0, 4).isEmpty())
        assertTrue(Lebensspannen.achse(tz(1000).toDouble(), tz(2000).toDouble(), 3).size <= 4)
    }

    @Test fun zoomBleibtInDenGrenzen() {
        // Um die Mitte doppelt so gross: der Punkt unter dem Finger bleibt stehen
        assertEquals(2f to -500f, Lebensspannen.zoomen(1f, 0f, 2f, um = 500f, schub = 0f, breite = 1000f))
        // Kleiner als 1 geht nicht, und ohne Zoom laesst sich nichts verschieben
        assertEquals(1f to 0f, Lebensspannen.zoomen(1f, 0f, 0.5f, um = 500f, schub = 80f, breite = 1000f))
        assertEquals(40f, Lebensspannen.zoomen(30f, 0f, 2f, um = 0f, schub = 0f, breite = 1000f).first)
        // Verschieben endet an den Raendern der Zeitachse
        assertEquals(2f to 0f, Lebensspannen.zoomen(2f, -100f, 1f, um = 0f, schub = 300f, breite = 1000f))
        assertEquals(2f to -1000f, Lebensspannen.zoomen(2f, -900f, 1f, um = 0f, schub = -300f, breite = 1000f))
    }

    @Test fun bedarfDerDiagrammart() {
        val b = Baumbedarf.fuer(BaumArt.Lebensspannen, ahnen = 4, nachkommen = 2, geschwister = true, spannenAhnen = 5)
        assertTrue(b.spannen); assertEquals(5, b.ahnen)
        assertEquals(3, Baumbedarf.fuer(BaumArt.Lebensspannen, 4, 2, true).ahnen, "Vorgabe wie in Gramps Web")
        assertFalse(Baumbedarf.fuer(BaumArt.Sanduhr, 4, 2, true).spannen)
        assertNotNull(BaumArt.entries.firstOrNull { it.name == "Lebensspannen" }, "der gemerkte Name der Art")
    }
}
