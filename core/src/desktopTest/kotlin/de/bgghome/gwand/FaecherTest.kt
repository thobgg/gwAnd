package de.bgghome.gwand

import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.daten.Baumbedarf
import de.bgghome.gwand.daten.FaecherFarbe
import de.bgghome.gwand.daten.FaecherFarben
import de.bgghome.gwand.daten.FaecherLayout
import de.bgghome.gwand.daten.FaecherLegende
import de.bgghome.gwand.daten.FaecherWerte
import de.bgghome.gwand.daten.Fuellung
import de.bgghome.webtrees.nativ.api.Ancestor
import de.bgghome.webtrees.nativ.api.DescendantFamily
import de.bgghome.webtrees.nativ.api.DescendantNode
import de.bgghome.webtrees.nativ.api.Pedigree
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.webtrees.nativ.ui.tree.TreeLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Faecher: Anordnung, Treffer, Farbschemata und Werte nach Gramps Web (fanLayout.js, FanChart.js); dazu der Bedarf je Diagrammart. */
class FaecherTest {

    private fun p(x: String, sex: String = "U") = Person(xref = x, name = x, sex = sex)
    private fun tafel(vararg n: Int, gleich: Map<Int, String> = emptyMap()) =
        Pedigree(root = "h1", generations = 0, ancestors = n.map { Ancestor(n = it, person = p(gleich[it] ?: "h$it")) })
    private val voll = tafel(*(1..31).toList().toIntArray())
    private val eps = 1e-9

    // ── Anordnung ──

    @Test
    fun schluesselWieInGrampsWeb() {
        assertEquals("p", FaecherLayout.schluessel(1))
        assertEquals("pf", FaecherLayout.schluessel(2))
        assertEquals("pm", FaecherLayout.schluessel(3))
        assertEquals("pmf", FaecherLayout.schluessel(6))
        assertEquals("pfmm", FaecherLayout.schluessel(11))
    }

    @Test
    fun halbkreisVaterLinksJederElternteilDieHaelfte() {
        val plan = FaecherLayout.bauen(voll)
        assertEquals(PI, plan.oeffnung, eps)
        assertEquals(0.0, plan.drehung, eps)
        val vater = plan.felder.first { it.schluessel == "pf" }
        val mutter = plan.felder.first { it.schluessel == "pm" }
        assertEquals(0.0, vater.x0, eps); assertEquals(PI / 2, vater.x1, eps)
        assertEquals(PI / 2, mutter.x0, eps); assertEquals(PI, mutter.x1, eps)
        // Der Vater liegt links oben: Bildschirmwinkel seiner Mitte zeigt nach links und nach oben
        val w = plan.winkel((vater.x0 + vater.x1) / 2)
        assertTrue(cos(w) < 0 && sin(w) < 0)
        // Mutter der Mutter: letztes Viertel
        val mm = plan.felder.first { it.schluessel == "pmm" }
        assertEquals(0.75 * PI, mm.x0, eps); assertEquals(PI, mm.x1, eps)
        assertEquals(5, plan.ringe)
    }

    @Test
    fun ringeAbDerDrittenGenerationDoppeltBreit() {
        val plan = FaecherLayout.bauen(voll)
        fun feld(k: String) = plan.felder.first { it.schluessel == k }
        assertEquals(0.0 to 60.0, feld("p").y0 to feld("p").y1)
        assertEquals(60.0 to 120.0, feld("pf").y0 to feld("pf").y1)
        assertEquals(120.0 to 180.0, feld("pff").y0 to feld("pff").y1)
        assertEquals(180.0 to 300.0, feld("pfff").y0 to feld("pfff").y1)
        assertEquals(300.0 to 420.0, feld("pffff").y0 to feld("pffff").y1)
        assertFalse(feld("pff").radial); assertTrue(feld("pfff").radial)
        // Halbkreis: so breit wie der Durchmesser, nach unten nur die Scheibe der Mitte
        assertEquals(-420.0, plan.rahmen.xMin, 1e-6); assertEquals(420.0, plan.rahmen.xMax, 1e-6)
        assertEquals(-420.0, plan.rahmen.yMin, 1e-6); assertEquals(60.0, plan.rahmen.yMax, 1e-6)
    }

    @Test
    fun unbekannteVorfahrenHabenKeinFeld() {
        val plan = FaecherLayout.bauen(tafel(1, 2, 4))
        assertEquals(listOf("p", "pf", "pff"), plan.felder.map { it.schluessel })
        assertEquals(3, plan.ringe)
        assertEquals(2, FaecherLayout.bauen(tafel(1)).ringe, "auch allein bleibt ein Ring fuer die Eltern")
    }

    private fun familie(x: String, partner: String?, kinder: Int) = DescendantFamily(
        xref = x, spouse = partner?.let { p(it) }, children = (0 until kinder).map { DescendantNode(p("$x-k$it")) },
    )

    @Test
    fun zweiWegeVorfahrenObenPartnerUndFuenfKinderUnten() {
        val unten = DescendantNode(p("h1"), families = listOf(familie("f1", "partner", 7), familie("f2", null, 1)))
        val plan = FaecherLayout.bauen(voll, unten, zweiWege = true)
        assertEquals(1.2 * PI, plan.oeffnung, eps)
        assertEquals(0.1 * PI, plan.drehung, eps)
        // Die Vorfahren beginnen 18 Grad unter der Waagerechten links
        val start = plan.winkel(0.0)
        assertTrue(cos(start) < 0 && sin(start) > 0)
        assertEquals(sin(18 * PI / 180), sin(start), 1e-9)
        val partner = plan.felder.first { it.schluessel == "d0" }
        assertEquals("partner", partner.person?.xref)
        assertTrue(partner.nachkomme && !partner.radial && !partner.unbekannt)
        assertEquals(60.0 to 120.0, partner.y0 to partner.y1)
        assertEquals(100.0 / 180 * PI, partner.x1 - partner.x0, eps)
        // Mitte des Sektors zeigt senkrecht nach unten
        val mitte = plan.winkel((partner.x0 + partner.x1) / 2)
        assertEquals(0.0, cos(mitte), 1e-9); assertEquals(1.0, sin(mitte), 1e-9)
        val kinder = plan.felder.filter { it.schluessel.startsWith("d0c") }
        assertEquals(5, kinder.size)
        assertTrue(kinder.all { it.radial && it.y0 == 120.0 && it.y1 == 240.0 })
        // Von links nach rechts: das erste Kind steht links
        assertTrue(cos(plan.winkel((kinder.first().x0 + kinder.first().x1) / 2)) < 0)
        assertTrue(cos(plan.winkel((kinder.last().x0 + kinder.last().x1) / 2)) > 0)
        assertEquals(7, plan.kinder.size); assertTrue(plan.mehrKinder)
        assertEquals(2, plan.familien); assertEquals(0, plan.familie)
        assertEquals(240.0, plan.rahmen.yMax, 1e-6)
        // Felder der Vorfahren und der Familie ueberschneiden sich nicht
        val ahnenEnde = plan.felder.filter { !it.nachkomme && it.generation > 0 }.maxOf { it.x1 }
        assertTrue(ahnenEnde <= partner.x0 + eps)
    }

    @Test
    fun zweiWegeZweiteFamilieMitUnbekanntemPartner() {
        val unten = DescendantNode(p("h1"), families = listOf(familie("f1", "partner", 7), familie("f2", null, 1)))
        val plan = FaecherLayout.bauen(voll, unten, zweiWege = true, familie = 1)
        val partner = plan.felder.first { it.schluessel == "d0" }
        assertTrue(partner.unbekannt); assertNull(partner.person)
        assertEquals(1, plan.felder.count { it.schluessel.startsWith("d0c") })
        assertFalse(plan.mehrKinder)
        // Ein zu grosser Index zeigt die letzte Familie (fanLayout.js:99)
        assertEquals(1, FaecherLayout.bauen(voll, unten, zweiWege = true, familie = 9).familie)
        // Ohne Familie und ohne 2-Wege-Faecher: keine Felder unten
        assertTrue(FaecherLayout.bauen(voll, DescendantNode(p("h1")), zweiWege = true).felder.none { it.nachkomme })
        assertTrue(FaecherLayout.bauen(voll, unten).felder.none { it.nachkomme })
    }

    @Test
    fun trefferFindetDasFeldUnterDemFinger() {
        for (plan in listOf(FaecherLayout.bauen(voll), FaecherLayout.bauen(voll, DescendantNode(p("h1"), families = listOf(familie("f1", "partner", 3))), zweiWege = true))) {
            assertEquals("p", plan.feldBei(10.0, -10.0)?.schluessel)
            for (f in plan.felder.filter { it.generation > 0 }) {
                val w = plan.winkel((f.x0 + f.x1) / 2); val r = (f.y0 + f.y1) / 2
                assertEquals(f.schluessel, plan.feldBei(r * cos(w), r * sin(w))?.schluessel)
            }
            assertNull(plan.feldBei(2000.0, 0.0))
        }
        // Halbkreis: unter der Mitte ist nichts
        assertNull(FaecherLayout.bauen(voll).feldBei(0.0, 100.0))
        // Leeres Feld eines unbekannten Vorfahren
        assertNull(FaecherLayout.bauen(tafel(1, 2)).feldBei(60.0, -60.0))
    }

    // ── Farben ──

    @Test
    fun farbtabellenWieInD3() {
        assertEquals(0x6e40aa, FaecherFarben.warm(0.0))
        assertEquals(0xff5e63, FaecherFarben.warm(0.5))
        assertEquals(0xaff05b, FaecherFarben.warm(1.0))
        assertEquals(0xffeda0, FaecherFarben.anzahlFarbe(1))
        assertEquals(0x800026, FaecherFarben.anzahlFarbe(8))
        assertEquals(0x800026, FaecherFarben.anzahlFarbe(40))
    }

    @Test
    fun vorgabeFaerbtJedesAchtelUndDieMitteEigen() {
        val unten = DescendantNode(p("h1"), families = listOf(familie("f1", "partner", 1)))
        val plan = FaecherLayout.bauen(voll, unten, zweiWege = true)
        val s = FaecherFarben.schema(plan, FaecherFarbe.Standard, emptyMap())
        assertEquals(0.2f, s.deckkraft)
        assertEquals(FaecherLegende.Keine, s.legende)
        assertEquals(Fuellung.Mitte, s.fuellung["p"])
        assertEquals(Fuellung.Mitte, s.fuellung["d0"]); assertEquals(Fuellung.Mitte, s.fuellung["d0c0"])
        assertEquals(Fuellung.Farbe(FaecherFarben.PAARE[0]), s.fuellung["pf"])
        assertEquals(Fuellung.Farbe(FaecherFarben.PAARE[4]), s.fuellung["pm"])
        assertEquals(Fuellung.Farbe(FaecherFarben.PAARE[7]), s.fuellung["pmmm"])
        assertEquals((0..7).map { Fuellung.Farbe(FaecherFarben.PAARE[it]) }, (8..15).map { s.fuellung[FaecherLayout.schluessel(it)] })
    }

    @Test
    fun anzahlFaerbtGelbBisRotUndNullOhneWert() {
        val plan = FaecherLayout.bauen(tafel(1, 2, 3))
        val werte = mapOf("h1" to FaecherWerte(ereignisse = 3, notizen = 0), "h2" to FaecherWerte(ereignisse = 12))
        val s = FaecherFarben.schema(plan, FaecherFarbe.Ereignisse, werte)
        assertEquals(Fuellung.Farbe(FaecherFarben.GELB_ROT[3]), s.fuellung["p"])
        assertEquals(Fuellung.Farbe(FaecherFarben.GELB_ROT[8]), s.fuellung["pf"])
        assertEquals(Fuellung.OhneWert, s.fuellung["pm"], "Person ohne Werte")
        assertEquals(Fuellung.OhneWert, FaecherFarben.schema(plan, FaecherFarbe.Notizen, werte).fuellung["p"])
        val legende = s.legende as FaecherLegende.Stufen
        assertEquals(listOf("0", "1", "2", "3", "4", "5", "6", "7", "≥ 8"), legende.eintraege.map { it.first })
        assertEquals(Fuellung.OhneWert, legende.eintraege.first().second)
        assertEquals(0.5f, s.deckkraft)
    }

    @Test
    fun zahlenWerdenZwischenKleinstemUndGroesstemWertEingefaerbt() {
        val plan = FaecherLayout.bauen(tafel(1, 2, 3, 4))
        val werte = mapOf("h1" to FaecherWerte(geburtsjahr = 1900), "h2" to FaecherWerte(geburtsjahr = 1850), "h3" to FaecherWerte(geburtsjahr = 1875), "h4" to FaecherWerte())
        val s = FaecherFarben.schema(plan, FaecherFarbe.Geburtsjahr, werte)
        assertEquals(Fuellung.Farbe(FaecherFarben.warm(1.0)), s.fuellung["p"])
        assertEquals(Fuellung.Farbe(FaecherFarben.warm(0.0)), s.fuellung["pf"])
        assertEquals(Fuellung.Farbe(FaecherFarben.warm(0.5)), s.fuellung["pm"])
        assertEquals(Fuellung.OhneWert, s.fuellung["pff"])
        assertEquals(FaecherLegende.Balken(1850.0, 1900.0), s.legende)
        // Ein einziger Wert: Mitte der Farbreihe; gar kein Wert: alles ohne Wert, keine Legende
        val einer = FaecherFarben.schema(plan, FaecherFarbe.Sterbejahr, mapOf("h1" to FaecherWerte(sterbejahr = 1950)))
        assertEquals(Fuellung.Farbe(FaecherFarben.warm(0.5)), einer.fuellung["p"])
        val keiner = FaecherFarben.schema(plan, FaecherFarbe.Alter, werte)
        assertTrue(keiner.fuellung.values.all { it == Fuellung.OhneWert })
        assertEquals(FaecherLegende.Keine, keiner.legende)
    }

    @Test
    fun kategorienNachAnteilAmDiagrammUndSonstige() {
        // Mutterseite "Berg" (ein Feld der 1. Generation) wiegt mehr als zwei "Adler" der 2. Generation zusammen? Nein: gleich viel -
        // dann entscheidet die Reihenfolge im Diagramm; "Zorn" in der Mitte belegt den ganzen Kreis und steht vorn.
        val plan = FaecherLayout.bauen(tafel(1, 3, 4, 5))
        val werte = mapOf("h1" to FaecherWerte(nachname = "Zorn"), "h3" to FaecherWerte(nachname = "Berg"),
            "h4" to FaecherWerte(nachname = "Adler"), "h5" to FaecherWerte(nachname = "Adler"))
        val s = FaecherFarben.schema(plan, FaecherFarbe.Nachname, werte)
        val legende = s.legende as FaecherLegende.Stufen
        assertEquals(listOf("Zorn", "Berg", "Adler"), legende.eintraege.map { it.first })
        assertFalse(legende.sonstige)
        assertEquals(Fuellung.Farbe(FaecherFarben.KATEGORIEN[1]), s.fuellung["pm"])
        assertEquals(Fuellung.Farbe(FaecherFarben.KATEGORIEN[2]), s.fuellung["pff"])
        assertEquals(0.3f, s.deckkraft); assertEquals(0.4f, s.legendeDeckkraft)
        // Mehr als acht Kategorien: die kleinsten teilen sich Grau, die Legende endet mit "Sonstige"
        val viele = FaecherLayout.bauen(tafel(*(16..31).toList().toIntArray() + 1))
        val namen = (16..31).associate { "h$it" to FaecherWerte(religion = if (it < 24) "r$it" else "r${it - it % 2}") }
        val t = FaecherFarben.schema(viele, FaecherFarbe.Religion, namen)
        val l = t.legende as FaecherLegende.Stufen
        assertTrue(l.sonstige); assertEquals(8, l.eintraege.size)
        assertEquals(setOf("r24", "r26", "r28", "r30"), l.eintraege.take(4).map { it.first }.toSet(), "doppelt so grosser Anteil zuerst")
        assertEquals(Fuellung.Farbe(FaecherFarben.SONSTIGE), t.fuellung[FaecherLayout.schluessel(23)])
        assertEquals(Fuellung.OhneWert, t.fuellung["p"])
    }

    @Test
    fun haeufigkeitZaehltMehrfacheVorfahren() {
        // Ahnenschwund: Nummer 4 und 6 sind dieselbe Person
        val plan = FaecherLayout.bauen(tafel(1, 2, 3, 4, 6, gleich = mapOf(4 to "x", 6 to "x")))
        val s = FaecherFarben.schema(plan, FaecherFarbe.Haeufigkeit, emptyMap())
        assertEquals(Fuellung.OhneWert, s.fuellung["p"], "die Mittelperson bleibt ohne Wert")
        assertEquals(Fuellung.Farbe(FaecherFarben.GELB_ROT[1]), s.fuellung["pf"])
        assertEquals(Fuellung.Farbe(FaecherFarben.GELB_ROT[2]), s.fuellung["pff"])
        assertEquals(Fuellung.Farbe(FaecherFarben.GELB_ROT[2]), s.fuellung["pmf"])
    }

    // ── Werte aus der Antwort des Servers ──

    private fun person(json: String) = GrampsJson.decodeFromString(GrampsPerson.serializer(), json)

    @Test
    fun werteAusEreignissenNotizenUndNamen() {
        val w = FaecherWerte.aus(person("""{"handle":"a","birth_ref_index":0,"death_ref_index":2,
            "event_ref_list":[{"ref":"e1","role":"Primary"},{"ref":"e2","role":"Primary"},{"ref":"e3","role":"Primary"}],
            "note_list":["n1","n2"],
            "primary_name":{"type":"Married Name","surname_list":[{"prefix":"","surname":"Berg"}]},
            "alternate_names":[{"type":"Birth Name","surname_list":[{"prefix":"von","surname":"Adler","primary":true}]}],
            "extended":{"events":[
              {"type":"Birth","description":"","date":{"dateval":[14,3,1885,false],"modifier":0,"quality":0,"sortval":2409615,"year":1885}},
              {"type":"Religion","description":" evangelisch ","date":{"dateval":[0,0,0,false],"modifier":0,"quality":0,"sortval":0,"year":0}},
              {"type":"Death","description":"","date":{"dateval":[14,3,1955,false],"modifier":0,"quality":0,"sortval":2435181,"year":1955}}]}}"""))
        assertEquals(3, w.ereignisse); assertEquals(2, w.notizen)
        assertEquals(1885, w.geburtsjahr); assertEquals(1955, w.sterbejahr)
        assertEquals(69.996, w.alter!!, 0.01)
        assertEquals("von Adler", w.nachname, "Geburtsname vor dem Hauptnamen")
        assertEquals("evangelisch", w.religion)
    }

    @Test
    fun alterNurAusGenauenDaten() {
        fun mit(geburt: String, tod: String) = FaecherWerte.aus(person("""{"handle":"a","birth_ref_index":0,"death_ref_index":1,
            "primary_name":{"type":"Birth Name","surname_list":[{"prefix":"","surname":"Berg"}]},
            "extended":{"events":[{"type":"Birth","date":$geburt},{"type":"Death","date":$tod}]}}"""))
        val genau = """{"modifier":0,"quality":0,"sortval":2409615,"year":1885}"""
        assertNotNull(mit(genau, """{"modifier":0,"quality":2,"sortval":2435181,"year":1955}""").alter, "berechnet zaehlt, nur geschaetzt nicht")
        val um = mit(genau, """{"modifier":3,"quality":0,"sortval":2435181,"year":1955}""")
        assertNull(um.alter); assertEquals(1955, um.sterbejahr, "das Jahr bleibt")
        assertNull(mit(genau, """{"modifier":0,"quality":1,"sortval":2435181,"year":1955}""").alter)
        assertNull(mit(genau, """{"modifier":0,"quality":0,"sortval":0,"year":0}""").alter)
        assertNull(mit(genau, """{"modifier":0,"quality":0,"sortval":0,"year":0}""").sterbejahr)
        assertEquals("Berg", um.nachname)
    }

    @Test
    fun fehlendeOderUnerwarteteFelderGeltenAlsOhneWert() {
        // Liste ohne Farbdaten (Sanduhr, aeltere Gegenstelle): nichts davon ist da
        assertEquals(FaecherWerte(), FaecherWerte.aus(person("""{"handle":"a","gramps_id":"I1"}""")))
        // Unerwartete Formen duerfen den Abruf nicht scheitern lassen
        val schief = FaecherWerte.aus(person("""{"handle":"a","birth_ref_index":0,"death_ref_index":5,
            "primary_name":"Berg","alternate_names":null,"note_list":[],
            "extended":{"events":[null,{"type":{"string":"Religion"},"description":7},{"type":"Religion","description":""},{"date":"1900"}]}}"""))
        assertEquals(FaecherWerte(), schief)
        // Hauptname ohne Nachnamen; Geburt verweist auf ein Ereignis ohne Datum
        val leer = FaecherWerte.aus(person("""{"handle":"a","birth_ref_index":0,"primary_name":{"type":"Birth Name","surname_list":[]},
            "extended":{"events":[{"type":"Birth"}]}}"""))
        assertNull(leer.nachname); assertNull(leer.geburtsjahr)
    }

    // ── Diagrammarten ──

    @Test
    fun bedarfJeDiagrammart() {
        fun b(art: BaumArt, nachkommen: Int = 2, zweiWege: Boolean = false, farbe: FaecherFarbe = FaecherFarbe.Standard) =
            Baumbedarf.fuer(art, ahnen = 4, nachkommen = nachkommen, geschwister = true, zweiWege = zweiWege, farbe = farbe)
        assertEquals(Baumbedarf(4, 2, familien = true, geschwister = true), b(BaumArt.Sanduhr))
        assertEquals(Baumbedarf(4, 0, familien = false, geschwister = false), b(BaumArt.Vorfahren))
        assertEquals(Baumbedarf(0, 2, familien = true, geschwister = false), b(BaumArt.Nachkommen))
        assertEquals(1, b(BaumArt.Nachkommen, nachkommen = 0).nachkommen, "der Nachkommenbaum zeigt mindestens die Kinder")
        assertEquals(Baumbedarf(4, 0, familien = false, geschwister = false), b(BaumArt.Faecher))
        assertEquals(Baumbedarf(4, 1, familien = true, geschwister = false), b(BaumArt.Faecher, zweiWege = true))
        assertTrue(b(BaumArt.Faecher, farbe = FaecherFarbe.Religion).farbdaten)
        assertFalse(b(BaumArt.Faecher, farbe = FaecherFarbe.Haeufigkeit).farbdaten, "zaehlt nur die Personen im Diagramm")
        assertFalse(b(BaumArt.Sanduhr, farbe = FaecherFarbe.Religion).farbdaten)
    }

    @Test
    fun baumLaesstSichMitLeererHaelfteBauen() {
        // Vorfahrenbaum: unter der Mitte nichts; Nachkommenbaum: ueber der Mitte nichts
        val oben = TreeLayout.build(voll, DescendantNode(p("h1")), canEdit = false)
        assertEquals(31, oben.boxes.size)
        val unten = DescendantNode(p("h1"), families = listOf(familie("f1", "partner", 2)))
        val nur = TreeLayout.build(tafel(1), unten, canEdit = false)
        assertEquals(setOf("h1", "partner", "f1-k0", "f1-k1"), nur.boxes.map { it.person.xref }.toSet())
        assertEquals("h1", nur.focus.person.xref)
    }
}
