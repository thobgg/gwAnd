package de.bgghome.gwand

import de.bgghome.gwand.api.Familie
import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.api.GwClient
import de.bgghome.gwand.api.Kindverweis
import de.bgghome.gwand.api.PersonErweitert
import de.bgghome.gwand.api.versionMindestens
import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.daten.Baumbedarf
import de.bgghome.gwand.daten.Beziehung
import de.bgghome.gwand.daten.Beziehungsplan
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.random.Random
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.rel_no_blood_relation
import de.bgghome.gwand.res.rel_no_connection
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Beziehungsdiagramm: das Modell nach Gramps Web (charts/layout/relationshipLayout.js) und die eigene geschichtete
 * Anordnung an kleinen Familien: jede Person einmal, Partner nebeneinander, Kinder eine Ebene tiefer, keine Karte ueber
 * einer anderen, Linien rechtwinklig und an den Karten vorbei.
 */
class BeziehungTest {

    /** Eine kleine Welt aus Familien; [personen] liefert sie so, wie der Server sie mit `extend` schickt. */
    private class Welt {
        val familien = mutableListOf<Familie>()
        fun familie(handle: String, vater: String?, mutter: String?, vararg kinder: String, art: Map<String, String> = emptyMap()) {
            familien += Familie(handle = handle, vater = vater, mutter = mutter,
                kinder = kinder.map { Kindverweis(ref = it, frel = art[it] ?: "Birth", mrel = art[it] ?: "Birth") })
        }
        fun personen(vararg handles: String): List<GrampsPerson> = handles.map { h ->
            val eltern = familien.filter { f -> f.kinder.any { it.ref == h } }
            GrampsPerson(handle = h, grampsId = h, extended = PersonErweitert(
                elternfamilie = eltern.firstOrNull(), elternfamilien = eltern, families = familien.filter { it.vater == h || it.mutter == h }))
        }
    }

    private val eps = 1e-6

    /** Was fuer jedes Diagramm gilt. [durchKarten]: Linien duerfen Karten schneiden (nur beim Bogen ueber der eigenen Gruppe). */
    private fun pruefen(plan: Beziehungsplan, erwartet: Collection<String>, durchKarten: Boolean = false) {
        assertEquals(erwartet.sorted(), plan.karten.map { it.handle }.sorted(), "jede Person genau einmal")
        val b = plan.masse.karteB; val h = plan.masse.karteH
        for (i in plan.karten.indices) for (j in i + 1 until plan.karten.size) {
            val a = plan.karten[i]; val c = plan.karten[j]
            assertFalse(a.x < c.x + b && c.x < a.x + b && a.y < c.y + h && c.y < a.y + h, "Karten ${a.handle} und ${c.handle} ueberlappen")
        }
        for (k in plan.karten) assertTrue(k.x >= 0 && k.y >= 0 && k.x + b <= plan.breite && k.y + h <= plan.hoehe, "Karte ${k.handle} liegt im Diagramm")
        for (l in plan.linien) {
            assertTrue(l.punkte.size >= 2, "Linie zu ${l.kind} hat Anfang und Ende")
            l.punkte.zipWithNext { p, q ->
                assertTrue(abs(p.x - q.x) < eps || abs(p.y - q.y) < eps, "Linie zu ${l.kind} ist rechtwinklig")
                if (!durchKarten) for (k in plan.karten) {
                    val innen = minOf(p.x, q.x) < k.x + b - 1 && maxOf(p.x, q.x) > k.x + 1 && minOf(p.y, q.y) < k.y + h - 1 && maxOf(p.y, q.y) > k.y + 1
                    assertFalse(innen, "Linie zu ${l.kind} laeuft durch die Karte ${k.handle}")
                }
            }
            // Die Linie endet oben auf der Karte des Kindes
            val kind = plan.karte(l.kind)!!
            val ende = l.punkte.last()
            assertEquals(kind.y, ende.y, eps)
            assertTrue(ende.x > kind.x && ende.x < kind.x + b)
        }
    }

    private fun Beziehungsplan.mitte(handle: String) = karte(handle)!!.x + masse.karteB / 2

    /** "Verbindung zu …" vor API 3.27: die Regel liefert die beiden Personen auch ohne Kette dazwischen; das ist keine Verbindung. */
    @Test
    fun verbundenNurUeberEineKette() {
        val w = Welt().apply {
            familie("F1", "opa", "oma", "vater", "tante"); familie("F2", "vater", "mutter", "ich"); familie("F3", "onkel", "tante", "cousin")
            familie("F9", "fremd", "fremde", "fremdkind")
        }
        // Blutsverwandt ueber die Grosseltern
        assertTrue(Beziehung.verbunden(w.personen("ich", "vater", "opa", "oma", "tante", "cousin"), "ich", "cousin"))
        // Angeheiratet: die Kette laeuft ueber die Ehe der Tante
        assertTrue(Beziehung.verbunden(w.personen("ich", "vater", "opa", "tante", "onkel"), "ich", "onkel"))
        // Nur die beiden Endpunkte: der Onkel ist nicht blutsverwandt, die Zwischenpersonen fehlen
        assertFalse(Beziehung.verbunden(w.personen("ich", "onkel"), "ich", "onkel"))
        assertFalse(Beziehung.verbunden(w.personen("ich", "fremdkind"), "ich", "fremdkind"))
        // Eine der beiden fehlt in der Antwort
        assertFalse(Beziehung.verbunden(w.personen("ich", "vater"), "ich", "cousin"))
        // Eltern und Kind unmittelbar
        assertTrue(Beziehung.verbunden(w.personen("ich", "vater"), "ich", "vater"))
    }

    @Test
    fun einPaarMitKindern() {
        val w = Welt().apply { familie("F1", "vater", "mutter", "k1", "k2", "k3") }
        // Die Reihenfolge der Antwort darf keine Rolle spielen: der Vater steht links (orderGroup)
        val plan = Beziehung.bauen(w.personen("k2", "mutter", "k1", "vater", "k3"), "k2")
        pruefen(plan, listOf("vater", "mutter", "k1", "k2", "k3"))
        val vater = plan.karte("vater")!!; val mutter = plan.karte("mutter")!!
        assertEquals(vater.y, mutter.y, eps)
        assertEquals(vater.x + plan.masse.karteB + Beziehung.LUECKE, mutter.x, eps, "Partner nebeneinander, Vater links")
        // Familienmarkierung in der Luecke, auf halber Hoehe der Karten
        val marke = plan.marken.single()
        assertEquals((plan.mitte("vater") + plan.mitte("mutter")) / 2, marke.x, eps)
        assertEquals(vater.y + plan.masse.karteH / 2, marke.y, eps)
        assertTrue(marke.klammer.isEmpty())
        // Kinder eine Ebene tiefer, in der Reihenfolge der Familie, mittig unter der Markierung
        val kinder = listOf("k1", "k2", "k3").map { plan.karte(it)!! }
        kinder.forEach { assertEquals(1, it.ebene); assertTrue(it.y > vater.y + plan.masse.karteH) }
        assertTrue(kinder[0].x < kinder[1].x && kinder[1].x < kinder[2].x)
        assertEquals(marke.x, plan.mitte("k2"), 0.5)
        assertEquals(3, plan.linien.size)
        plan.linien.forEach { assertFalse(it.gestrichelt); assertEquals(marke.x, it.punkte.first().x, eps); assertEquals(marke.y, it.punkte.first().y, eps) }
        assertEquals(0, plan.kreuzungen)
        assertEquals("k2", plan.wurzel)
    }

    @Test
    fun mehrereEhen() {
        // Ein Mann mit drei Frauen: er steht als Zweiter, die erste Frau links, die weiteren rechts
        val w = Welt().apply {
            familie("F1", "mann", "frau1", "a")
            familie("F2", "mann", "frau2", "b")
            familie("F3", "mann", "frau3", "c")
        }
        val modell = Beziehung.modell(w.personen("mann", "frau1", "frau2", "frau3", "a", "b", "c"))
        val gruppe = modell.gruppeVon.getValue("mann")
        assertEquals(listOf("frau1", "mann", "frau2", "frau3"), gruppe.mitglieder)
        assertEquals(listOf(true, true, false), gruppe.familien.map { it.nebeneinander })
        assertEquals(3, gruppe.familien.last().aussen, "die dritte Frau ist die aeussere")
        val plan = Beziehung.anordnen(modell, "mann")
        pruefen(plan, listOf("mann", "frau1", "frau2", "frau3", "a", "b", "c"))
        // Die dritte Ehe als Klammer unter den Karten, Markierung unter der Karte der dritten Frau
        val klammer = plan.marken.single { it.familie == "F3" }
        val frau3 = plan.karte("frau3")!!
        assertTrue(klammer.klammer.size == 4 && klammer.partnerlinie.isEmpty())
        assertTrue(klammer.y > frau3.y + plan.masse.karteH && klammer.x > frau3.x && klammer.x < frau3.x + plan.masse.karteB)
        assertEquals(plan.mitte("mann"), klammer.klammer.first().x, eps, "die Klammer beginnt unter dem Mann")
        // Alle Kinder stehen unter der Gruppe
        listOf("a", "b", "c").forEach { assertEquals(1, plan.karte(it)!!.ebene) }
        assertEquals(klammer.x, plan.linien.single { it.kind == "c" }.punkte.first().x, eps)
        assertEquals(0, plan.kreuzungen)
    }

    @Test
    fun grosselternBeiderSeiten() {
        val w = Welt().apply {
            familie("FV", "opaV", "omaV", "vater")
            familie("FM", "opaM", "omaM", "mutter")
            familie("F", "vater", "mutter", "kind")
        }
        val alle = arrayOf("kind", "vater", "mutter", "opaM", "omaM", "opaV", "omaV")
        val plan = Beziehung.bauen(w.personen(*alle), "kind")
        pruefen(plan, alle.toList())
        assertEquals(listOf(0, 0, 0, 0, 1, 1, 2), listOf("opaV", "omaV", "opaM", "omaM", "vater", "mutter", "kind").map { plan.karte(it)!!.ebene })
        // Der Vater steht links: seine Eltern stehen links von denen der Mutter, keine Linie kreuzt eine andere
        assertTrue(plan.mitte("vater") < plan.mitte("mutter"))
        assertTrue(plan.mitte("omaV") < plan.mitte("opaM"))
        assertEquals(0, plan.kreuzungen)
        // Das Kind steht unter der Markierung seiner Eltern
        assertEquals(plan.marken.single { it.familie == "F" }.x, plan.mitte("kind"), 0.5)
    }

    @Test
    fun nurEinElternteilBekannt() {
        // Vater unbekannt, und einmal ein Vater, der nicht zum Diagramm gehoert: die Linie beginnt an der Karte der Mutter
        val w = Welt().apply {
            familie("F1", null, "mutter", "k1")
            familie("F2", "fremd", "mutter", "k2")
        }
        val plan = Beziehung.bauen(w.personen("mutter", "k1", "k2"), "mutter")
        pruefen(plan, listOf("mutter", "k1", "k2"))
        assertTrue(plan.marken.isEmpty(), "ohne zweiten Partner keine Familienmarkierung")
        val mutter = plan.karte("mutter")!!
        assertEquals(2, plan.linien.size)
        plan.linien.forEach {
            assertEquals(plan.mitte("mutter"), it.punkte.first().x, eps)
            assertEquals(mutter.y + plan.masse.karteH, it.punkte.first().y, eps)
        }
        assertEquals(plan.mitte("mutter"), (plan.mitte("k1") + plan.mitte("k2")) / 2, 0.5)
    }

    @Test
    fun andereKindbeziehungGestrichelt() {
        val w = Welt().apply {
            familie("F1", "vater", "mutter", "leiblich", "adoptiert", art = mapOf("adoptiert" to "Adopted"))
            // Weitere Elternfamilie (parent_family_list): die leiblichen Eltern des adoptierten Kindes
            familie("F2", "erzeuger", null, "adoptiert")
        }
        val plan = Beziehung.bauen(w.personen("vater", "mutter", "leiblich", "adoptiert", "erzeuger"), "adoptiert")
        pruefen(plan, listOf("vater", "mutter", "leiblich", "adoptiert", "erzeuger"))
        assertFalse(plan.linien.single { it.kind == "leiblich" }.gestrichelt)
        val zuAdoptiert = plan.linien.filter { it.kind == "adoptiert" }
        assertEquals(listOf(false, true), zuAdoptiert.map { it.gestrichelt }.sorted(), "eine Linie von den Adoptiveltern, eine vom leiblichen Vater")
        // Zwei Linien muenden nebeneinander oben in die Karte
        assertTrue(abs(zuAdoptiert[0].punkte.last().x - zuAdoptiert[1].punkte.last().x) > Beziehung.FANG)
    }

    @Test
    fun verwandtenehe() {
        // Cousin und Cousine heiraten: gemeinsame Grosseltern, das Kind hat sie auf beiden Seiten
        val w = Welt().apply {
            familie("G", "opa", "oma", "sohn", "tochter")
            familie("S", "sohn", "schwiegertochter", "cousin")
            familie("T", "schwiegersohn", "tochter", "cousine")
            familie("C", "cousin", "cousine", "kind")
        }
        val alle = arrayOf("kind", "cousin", "cousine", "sohn", "schwiegertochter", "schwiegersohn", "tochter", "opa", "oma")
        val plan = Beziehung.bauen(w.personen(*alle), "kind")
        pruefen(plan, alle.toList())
        assertEquals(listOf(0, 1, 1, 2, 2, 3), listOf("opa", "sohn", "tochter", "cousin", "cousine", "kind").map { plan.karte(it)!!.ebene })
        assertEquals(plan.karte("cousin")!!.x + plan.masse.karteB + Beziehung.LUECKE, plan.karte("cousine")!!.x, eps)
        assertEquals(0, plan.kreuzungen)
    }

    @Test
    fun linieUeberZweiEbenen() {
        // Onkel und Nichte als Paar: die Linie von den Grosseltern zum Onkel ueberspringt eine Ebene und meidet die Karten dort
        val w = Welt().apply {
            familie("G", "opa", "oma", "onkel", "vater")
            familie("V", "vater", "mutter", "nichte", "neffe")
            familie("O", "onkel", "nichte", "kind")
        }
        val alle = arrayOf("opa", "oma", "onkel", "vater", "mutter", "nichte", "neffe", "kind")
        val plan = Beziehung.bauen(w.personen(*alle), "onkel")
        pruefen(plan, alle.toList())
        assertEquals(listOf(0, 1, 2, 2, 2, 3), listOf("opa", "vater", "onkel", "nichte", "neffe", "kind").map { plan.karte(it)!!.ebene })
        val lang = plan.linien.single { it.kind == "onkel" }
        assertTrue(lang.punkte.last().y - lang.punkte.first().y > 2 * plan.masse.karteH)
    }

    @Test
    fun kreisOhneEndlosschleife() {
        // Fehlerhafte Daten: ein Mann ist mit seiner Enkelin verheiratet - die Gruppen haengen im Kreis voneinander ab
        val w = Welt().apply {
            familie("F1", "mann", "enkelin", "sohn")
            familie("F2", "sohn", "frau", "enkelin")
        }
        val alle = arrayOf("mann", "enkelin", "sohn", "frau")
        val plan = Beziehung.bauen(w.personen(*alle), "mann")
        pruefen(plan, alle.toList())
        assertEquals(2, plan.linien.size)
        assertEquals(plan.karte("mann")!!.y, plan.karte("enkelin")!!.y, eps)
        // Die Linie gegen die Richtung laeuft aussen um das Diagramm herum
        assertTrue(plan.linien.any { l -> l.punkte.minOf { it.x } < plan.karten.minOf { it.x } })

        // Jede Person ihr eigener Vorfahr: auch das endet
        val w2 = Welt().apply { familie("A", "a", null, "b"); familie("B", "b", null, "c"); familie("C", "c", null, "a") }
        pruefen(Beziehung.bauen(w2.personen("a", "b", "c"), "a"), listOf("a", "b", "c"))
        // Eine Person als ihr eigenes Kind
        val w3 = Welt().apply { familie("S", "selbst", null, "selbst") }
        pruefen(Beziehung.bauen(w3.personen("selbst"), "selbst"), listOf("selbst"), durchKarten = true)
    }

    @Test
    fun kindInDerGruppeDerEltern() {
        // Die zweite Frau des Vaters ist spaeter die Partnerin seines Sohnes aus erster Ehe: Kind und Eltern in einer Reihe, Bogen darueber
        val w = Welt().apply {
            familie("F1", "vater", "ersteFrau", "sohn")
            familie("F2", "vater", "zweiteFrau")
            familie("F3", "sohn", "zweiteFrau", "enkel")
        }
        val alle = arrayOf("vater", "ersteFrau", "zweiteFrau", "sohn", "enkel")
        val modell = Beziehung.modell(w.personen(*alle))
        assertEquals(1, modell.gruppen.count { it.mitglieder.size == 4 })
        assertTrue(modell.gruppeVon.getValue("sohn").bogen)
        val plan = Beziehung.anordnen(modell, "sohn")
        pruefen(plan, alle.toList(), durchKarten = true)
        val bogen = plan.linien.single { it.kind == "sohn" }
        assertEquals(plan.karte("sohn")!!.y - Beziehung.BOGEN, bogen.punkte.minOf { it.y }, eps)
        assertEquals(1, plan.karte("enkel")!!.ebene)
    }

    @Test
    fun leerUndEinzeln() {
        val leer = Beziehung.bauen(emptyList(), "x")
        assertTrue(leer.karten.isEmpty() && leer.linien.isEmpty())
        val allein = Beziehung.bauen(Welt().personen("p"), "p")
        pruefen(allein, listOf("p"))
        assertNotNull(allein.karteBei(allein.karte("p")!!.x + 1, allein.karte("p")!!.y + 1))
        assertEquals(null, allein.karteBei(0.0, 0.0))
    }

    @Test
    fun zufaelligeFamilien() {
        // Viele zufaellige Baeume samt Mehrfachehen und Ehen unter Verwandten: die Grundregeln gelten immer, und es endet
        repeat(40) { lauf ->
            val zufall = Random(lauf)
            val w = Welt()
            val personen = mutableListOf("p0", "p1")
            var naechste = 2
            repeat(4 + zufall.nextInt(14)) { f ->
                val vater = personen[zufall.nextInt(personen.size)]
                val mutter = if (zufall.nextInt(5) == 0) null else if (zufall.nextInt(4) == 0) personen[zufall.nextInt(personen.size)].takeIf { it != vater } else "p${naechste++}".also { personen += it }
                val kinder = List(zufall.nextInt(4)) { "p${naechste++}" }
                personen += kinder
                w.familie("F$f", vater, mutter, *kinder.toTypedArray(), art = kinder.filter { zufall.nextInt(6) == 0 }.associateWith { "Adopted" })
            }
            val plan = Beziehung.bauen(w.personen(*personen.toTypedArray()), "p0")
            pruefen(plan, personen, durchKarten = true)
        }
    }

    @Test
    fun hilfsrechnungen() {
        assertEquals(0, Beziehung.umkehrungen(doubleArrayOf(1.0, 2.0, 2.0, 3.0)))
        assertEquals(3, Beziehung.umkehrungen(doubleArrayOf(3.0, 2.0, 1.0)))
        assertEquals(2, Beziehung.umkehrungen(doubleArrayOf(2.0, 3.0, 1.0)))
        // Wuensche in falscher Reihenfolge werden zusammengelegt, der Rest bleibt
        assertContentEquals(doubleArrayOf(1.0, 3.0, 3.0, 7.0), Beziehung.entzerren(doubleArrayOf(1.0, 4.0, 2.0, 7.0)))
        assertContentEquals(doubleArrayOf(2.0, 2.0, 2.0), Beziehung.entzerren(doubleArrayOf(3.0, 2.0, 1.0)))
    }

    @Test
    fun regelnUndBedarf() {
        // So schickt Gramps Web die Regeln (views/treeChartDefinitions.js:421-431, components/GrampsjsConnectionChart.js:34-46)
        assertEquals("""{"function":"or","rules":[{"name":"DegreesOfSeparation","values":["I0001",2]}]}""",
            GwClient.beziehungRegel("DegreesOfSeparation", JsonPrimitive("I0001"), JsonPrimitive(2)))
        assertEquals("""{"function":"or","rules":[{"name":"ConnectionPathBetween","values":["I0001","I0020","1"]}]}""",
            GwClient.beziehungRegel("ConnectionPathBetween", JsonPrimitive("I0001"), JsonPrimitive("I0020"), JsonPrimitive("1")))
        // Die schnelle Regel gibt es ab API 3.27
        assertTrue(versionMindestens("3.27.0", 3, 27)); assertFalse(versionMindestens("3.26.0", 3, 27))
        val b = Baumbedarf.fuer(BaumArt.Beziehung, ahnen = 4, nachkommen = 2, geschwister = true)
        assertTrue(b.beziehung && !b.spannen && !b.familien && !b.geschwister)
        assertEquals(2, Beziehung.GRAD_VORGABE); assertEquals(0, Beziehung.GRAD_MIN)
    }

    @Test
    fun antwortDesServers() {
        // Mit extend=parent_family_list kommen alle Elternfamilien als `extended.parent_families`
        val p = GrampsJson.decodeFromString(GrampsPerson.serializer(), """{"handle":"k","gramps_id":"I1","extended":{
            "primary_parent_family":{"handle":"F1","father_handle":"v","mother_handle":"m","child_ref_list":[{"ref":"k","frel":"Adopted","mrel":"Birth"}]},
            "parent_families":[{"handle":"F1","father_handle":"v","mother_handle":"m","child_ref_list":[{"ref":"k","frel":"Adopted","mrel":"Birth"}]},
                               {"handle":"F2","father_handle":"e","mother_handle":null,"child_ref_list":[{"ref":"k","frel":"Birth","mrel":"Birth"}]}],
            "families":[]}}""")
        assertEquals(listOf("F1", "F2"), p.extended!!.elternfamilien.map { it.handle })
        val v = GrampsPerson(handle = "v"); val m = GrampsPerson(handle = "m")
        val modell = Beziehung.modell(listOf(p, v, m))
        // Fuer einen der beiden Eltern nicht leiblich: gestrichelt (relationshipLayout.js:53-56). Der Vater F2 fehlt im Diagramm: keine Kante.
        assertEquals(listOf("Adopted"), modell.kanten.map { it.beziehung })
        assertEquals(listOf("v", "m"), modell.gruppeVon.getValue("v").mitglieder)
    }

    /** Ohne die Regel fuer alle Verbindungen (Gramps Desktop, Gramps Web vor 3.27) heisst „nichts gefunden" nur: nicht blutsverwandt. */
    @Test
    fun meldungNenntBlutsverwandtschaftWennNurDanachGesuchtWird() {
        val blut = Res.string.rel_no_blood_relation
        val keine = Res.string.rel_no_connection
        kotlin.test.assertEquals(blut, de.bgghome.gwand.ui.keineVerbindungText(zweitePerson = true, blutFilter = false, nurBlut = false))
        kotlin.test.assertEquals(blut, de.bgghome.gwand.ui.keineVerbindungText(zweitePerson = true, blutFilter = true, nurBlut = true))
        kotlin.test.assertEquals(keine, de.bgghome.gwand.ui.keineVerbindungText(zweitePerson = true, blutFilter = true, nurBlut = false))
        kotlin.test.assertEquals(keine, de.bgghome.gwand.ui.keineVerbindungText(zweitePerson = false, blutFilter = false, nurBlut = false))
    }
}
