package de.bgghome.gwand.daten

import de.bgghome.gwand.api.Familie
import de.bgghome.gwand.api.GrampsPerson
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Ein Punkt des Diagramms in Diagrammeinheiten (am Schirm dp), y nach unten. */
data class Punkt(val x: Double, val y: Double)

/** Eine Familie in ihrer Partnergruppe: Stellen der beiden Partner in der Reihe; [nebeneinander] = die Markierung sitzt in der Luecke. */
class Gruppenfamilie(val familie: Familie, val links: Int, val rechts: Int, val nebeneinander: Boolean, val aussen: Int?)

/**
 * Alle ueber Partnerschaften (auch mittelbar) verbundenen Personen: sie stehen in einer Reihe nebeneinander.
 * [bogen]: ein Kind steht in derselben Gruppe wie seine Eltern und wird ueber die Reihe hinweg verbunden.
 */
class Partnergruppe(val index: Int, val mitglieder: List<String>, val familien: List<Gruppenfamilie>) {
    var bogen: Boolean = false
        internal set
}

/**
 * Verbindung von Eltern zu einem Kind: von der Familie, wenn beide Eltern im Diagramm sind, sonst vom einen bekannten
 * Elternteil. [beziehung] ist "Birth", wenn das fuer alle verknuepften Eltern gilt, sonst die erste andere Art.
 */
class Kindkante(val familie: Familie?, val vonPerson: String?, val kind: String, var beziehung: String)

/** Das Diagramm vor der Anordnung: Partnergruppen und Kanten Eltern→Kind, jede Person in genau einer Gruppe. */
class Beziehungsmodell(val personen: Map<String, GrampsPerson>, val gruppen: List<Partnergruppe>, val gruppeVon: Map<String, Partnergruppe>,
                       val kanten: List<Kindkante>)

/** Karte einer Person: linke obere Ecke; [ebene] zaehlt die Reihen von oben. */
data class Beziehungskarte(val handle: String, val x: Double, val y: Double, val ebene: Int)

/**
 * Markierung einer Familie bei ([x], [y]). [partnerlinie]: Strich zwischen zwei benachbarten Karten durch die Markierung;
 * [klammer]: Linienzug unter den Karten, wenn die Partner nicht nebeneinander stehen.
 */
data class Familienmarke(val familie: String, val x: Double, val y: Double, val partnerlinie: List<Punkt>, val klammer: List<Punkt>)

/** Linie von den Eltern zum Kind: rechtwinkliger Linienzug von der Markierung (oder der Karte des einen Elternteils) zur Oberkante der Kinderkarte. */
data class Beziehungslinie(val kind: String, val punkte: List<Punkt>, val gestrichelt: Boolean)

/** Masse der Anordnung in Diagrammeinheiten. */
data class Beziehungsmasse(val karteB: Double = 172.0, val karteH: Double = 60.0)

/** Das fertig angeordnete Diagramm; alle Koordinaten liegen in 0..[breite] und 0..[hoehe]. */
class Beziehungsplan(val karten: List<Beziehungskarte>, val marken: List<Familienmarke>, val linien: List<Beziehungslinie>,
                     val breite: Double, val hoehe: Double, val masse: Beziehungsmasse, val wurzel: String, val kreuzungen: Int) {
    private val nachHandle = karten.associateBy { it.handle }
    fun karte(handle: String): Beziehungskarte? = nachHandle[handle]
    /** Die Karte unter dem Punkt, sonst null. */
    fun karteBei(x: Double, y: Double): Beziehungskarte? =
        karten.firstOrNull { x >= it.x && x <= it.x + masse.karteB && y >= it.y && y <= it.y + masse.karteH }
}

/**
 * Beziehungsdiagramm nach Gramps Web ("Relationship Graph"): alle Personen bis zu einem Trennungsgrad um die Mittelperson
 * oder die Personen auf den Ketten zwischen zwei Personen, jede genau einmal.
 *
 * [modell] folgt der Quelle Schritt fuer Schritt (charts/layout/relationshipLayout.js, `relationshipModel` und `orderGroup`;
 * Daten wie charts/model/FamilyGraph.js): Partnergruppen, Reihenfolge der Karten in der Gruppe, Familien in der Luecke oder
 * als Klammer, Kanten nur Eltern→Kind, gestrichelt bei anderer Kindbeziehung als "Birth".
 *
 * [anordnen] ist dagegen eine EIGENE Anordnung: Gramps Web laesst die Lage der Gruppen und den Verlauf der Linien von
 * Graphviz (dot) berechnen, das es hier nicht gibt. Hier steht ein geschichtetes Verfahren derselben Bauart (Sugiyama):
 * Ebenen nach Generation (laengster Weg, Kreise aus fehlerhaften Daten werden aufgebrochen), Platzhalter fuer Linien ueber
 * mehrere Ebenen, Reihenfolge je Ebene nach dem Schwerpunkt der Nachbarn in mehreren Durchlaeufen (der Stand mit den
 * wenigsten Kreuzungen gewinnt), dann Lage so, dass Kinder unter ihren Eltern stehen, ohne dass Karten sich ueberlappen.
 * Das Bild gleicht dem von Gramps Web deshalb in der Art, nicht in jeder Stelle; insbesondere koennen mehr Linien einander
 * kreuzen, und Luecken an Kreuzungen sowie gerundete Abzweige der Quelle (charts/RelationshipChart.js) gibt es nicht.
 */
object Beziehung {
    /** Trennungsgrad: Vorgabe und Minimum wie in Gramps Web (views/treeChartDefinitions.js:406-413, `default: 2`, `min: 0`). */
    const val GRAD_VORGABE = 2
    const val GRAD_MIN = 0
    /** Gramps Web nennt keine Obergrenze; hier eine, weil die Zahl der Personen mit jedem Grad vervielfacht wird. */
    const val GRAD_MAX = 6

    /** Abstand zwischen zwei Partnerkarten und zwischen zwei Gruppen (Quelle: `gapWidth` 30 plus Rand der Karten). */
    const val LUECKE = 34.0
    /** Halbmesser der Familienmarkierung (Quelle: `markerRadius` 12). */
    const val MARKE = 11.0
    /** Tiefe einer Klammer unter den Karten (Quelle: `bracketDepth`). */
    const val KLAMMER = 16.0
    /** Hoehe des Bogens ueber einer Gruppe (Quelle: `archHeight`). */
    const val BOGEN = 20.0
    /** Groesster Abstand der Linien, die oben in eine Karte muenden, und ihr Abstand zur Kartenecke (Quelle: `entrySpacing`, `entryInset`). */
    const val EINTRITT = 20.0
    const val EINTRITT_RAND = 12.0
    /** Eine Linie, die fast senkrecht verlaeuft, verlaeuft senkrecht (Quelle: `snapDistance`). */
    const val FANG = 4.0
    /** Eigene Masse der Anordnung: Raum ueber und unter den Querlinien, Abstand zweier Querlinien, Rand des Diagramms. */
    const val ZWISCHEN = 22.0
    const val SPUR = 10.0
    const val RAND = 24.0
    private const val PLATZHALTER_ABSTAND = 16.0

    fun bauen(personen: List<GrampsPerson>, wurzel: String, masse: Beziehungsmasse = Beziehungsmasse()): Beziehungsplan =
        anordnen(modell(personen), wurzel, masse)

    /**
     * Haengen [a] und [b] in [liste] zusammen, ueber Eltern, Kinder und Partner, die selbst in der Liste stehen?
     * Fuer die Antwort auf "Verbindung zu …": zwei Personen ohne Kette dazwischen sind keine Verbindung.
     */
    fun verbunden(liste: List<GrampsPerson>, a: String, b: String): Boolean {
        val dabei = liste.mapTo(HashSet()) { it.handle }
        if (a !in dabei || b !in dabei) return false
        val nachbarn = HashMap<String, MutableSet<String>>()
        for (p in liste) {
            val e = p.extended ?: continue
            for (f in e.families + listOfNotNull(e.elternfamilie) + e.elternfamilien) {
                val kreis = (listOf(f.vater, f.mutter) + f.kinder.map { it.ref }).filterNotNull().filter { it in dabei }
                for (x in kreis) nachbarn.getOrPut(x) { HashSet() } += kreis
            }
        }
        val gesehen = hashSetOf(a)
        val offen = ArrayDeque(listOf(a))
        while (offen.isNotEmpty()) {
            val x = offen.removeFirst()
            if (x == b) return true
            nachbarn[x]?.forEach { if (gesehen.add(it)) offen += it }
        }
        return false
    }

    // ── Modell (wie in der Quelle) ───────────────────────────────────

    private class Paar(val familie: Familie, val partner: String)

    fun modell(liste: List<GrampsPerson>): Beziehungsmodell {
        val personen = LinkedHashMap<String, GrampsPerson>()
        liste.forEach { if (it.handle.isNotEmpty()) personen[it.handle] = it }
        fun bekannt(h: String?) = !h.isNullOrEmpty() && h in personen
        fun partnerfamilien(h: String): List<Familie> = personen[h]?.extended?.families.orEmpty().filter { it.handle.isNotEmpty() }
        // Die Hauptfamilie zuerst, dann die weiteren Elternfamilien (FamilyGraph.parentFamilies)
        fun elternfamilien(h: String): List<Familie> {
            val e = personen[h]?.extended ?: return emptyList()
            return (listOfNotNull(e.elternfamilie) + e.elternfamilien).filter { it.handle.isNotEmpty() }.distinctBy { it.handle }
        }

        // Familien, deren beide Partner im Diagramm sind, je Partner
        val paare = HashMap<String, MutableList<Paar>>()
        val alsPaar = HashSet<String>()
        fun paarAufnehmen(f: Familie) {
            val vater = f.vater; val mutter = f.mutter
            if (f.handle in alsPaar || !bekannt(vater) || !bekannt(mutter) || vater == mutter) return
            alsPaar += f.handle
            paare.getOrPut(vater!!) { mutableListOf() } += Paar(f, mutter!!)
            paare.getOrPut(mutter) { mutableListOf() } += Paar(f, vater)
        }
        for (h in personen.keys) partnerfamilien(h).forEach(::paarAufnehmen)
        for (h in personen.keys) elternfamilien(h).forEach(::paarAufnehmen)
        // In der Reihenfolge der Familienliste der Person, die in Gramps nach Datum sortiert wird
        for ((h, l) in paare) {
            val folge = partnerfamilien(h).map { it.handle }
            l.sortBy { p -> folge.indexOf(p.familie.handle).let { if (it < 0) folge.size else it } }
        }
        fun paareVon(h: String): List<Paar> = paare[h].orEmpty()
        // Jeder Partner einmal, aus der ersten gemeinsamen Familie
        fun partnerVon(h: String): List<Paar> = paareVon(h).distinctBy { it.partner }

        val gruppen = mutableListOf<Partnergruppe>()
        val gruppeVon = HashMap<String, Partnergruppe>()
        for (h in personen.keys) {
            if (h in gruppeVon) continue
            val mitglieder = mutableListOf(h)
            val erreicht = hashSetOf(h)
            var i = 0
            while (i < mitglieder.size) {
                for (p in paareVon(mitglieder[i])) if (erreicht.add(p.partner)) mitglieder += p.partner
                i++
            }
            val (reihe, mitte) = reihenfolge(mitglieder, ::partnerVon)
            // Von zwei nicht benachbarten Partnern ist der mit weniger Partnern der aeussere, sonst der weiter von der Mitte
            fun aussen(links: Int, rechts: Int): Int {
                val a0 = -partnerVon(reihe[links]).size; val a1 = abs(links - reihe.indexOf(mitte))
                val b0 = -partnerVon(reihe[rechts]).size; val b1 = abs(rechts - reihe.indexOf(mitte))
                return if (a0 > b0 || (a0 == b0 && a1 > b1)) links else rechts
            }
            val familien = mutableListOf<Gruppenfamilie>()
            val gesehen = HashSet<String>()
            for (m in reihe) for (p in paareVon(m)) {
                val f = p.familie
                if (!gesehen.add(f.handle)) continue
                val a = reihe.indexOf(f.vater); val b = reihe.indexOf(f.mutter)
                val links = min(a, b); val rechts = max(a, b)
                val belegt = familien.any { it.nebeneinander && it.links == links }
                val neben = rechts == links + 1 && !belegt
                familien += Gruppenfamilie(f, links, rechts, neben, if (neben) null else aussen(links, rechts))
            }
            familien.sortWith(compareBy<Gruppenfamilie> { it.links }.thenBy { it.rechts })
            val gruppe = Partnergruppe(gruppen.size, reihe, familien)
            gruppen += gruppe
            reihe.forEach { gruppeVon[it] = gruppe }
        }

        // Familien eines Kindes, die auf denselben einzelnen Elternteil hinauslaufen, ergeben eine Kante
        val kanten = LinkedHashMap<String, Kindkante>()
        for (h in personen.keys) for (f in elternfamilien(h)) {
            val eltern = listOf(f.vater, f.mutter).filter(::bekannt).map { it!! }
            if (eltern.isEmpty()) continue
            val paar = f.handle in alsPaar
            val kante = Kindkante(if (paar) f else null, if (paar) null else eltern[0], h, kindbeziehung(f, h, eltern))
            val schluessel = (if (paar) f.handle else kante.vonPerson) + "->" + h
            val vorhanden = kanten[schluessel]
            if (vorhanden == null) kanten[schluessel] = kante else if (kante.beziehung == "Birth") vorhanden.beziehung = "Birth"
        }
        // Die Kanten einer Quelle in der Reihenfolge der Kinder der Familie, die in Gramps nach Geburt sortiert werden
        fun kindStelle(k: Kindkante): Int {
            val f = k.familie ?: elternfamilien(k.kind).firstOrNull { it.vater == k.vonPerson || it.mutter == k.vonPerson }
            return f?.kinder?.indexOfFirst { it.ref == k.kind } ?: -1
        }
        val sortiert = kanten.values.sortedBy(::kindStelle)
        for (k in sortiert) {
            val quelle = gruppeVon[k.familie?.vater ?: k.vonPerson]
            if (quelle != null && quelle === gruppeVon[k.kind]) quelle.bogen = true
        }
        return Beziehungsmodell(personen, gruppen, gruppeVon, sortiert)
    }

    /** "Birth", wenn das Kind fuer alle verknuepften Eltern leiblich ist, sonst die erste andere Art (Quelle: `childRelation`). */
    private fun kindbeziehung(f: Familie, kind: String, eltern: List<String>): String {
        val verweis = f.kinder.firstOrNull { it.ref == kind }
        return eltern.map { if (it == f.vater) verweis?.frel else verweis?.mrel }.firstOrNull { !it.isNullOrEmpty() && it != "Birth" } ?: "Birth"
    }

    /**
     * Reihenfolge der Karten einer Gruppe (Quelle: `orderGroup`): die Person mit den meisten Partnern zuerst, ihr erster
     * Partner links, die weiteren rechts; bei nur einem Partner steht der Vater links. Partner von Partnern schliessen auf
     * der Seite an, von der aus sie erreicht wurden. Ergebnis: die Reihe und die Person in der Mitte.
     */
    private fun reihenfolge(mitglieder: List<String>, partnerVon: (String) -> List<Paar>): Pair<List<String>, String> {
        val mitte = mitglieder.maxBy { partnerVon(it).size }
        val reihe = ArrayDeque(listOf(mitte))
        val gesetzt = hashSetOf(mitte)
        fun setzen(h: String, links: Boolean) {
            for (p in partnerVon(h)) if (gesetzt.add(p.partner)) {
                if (links) reihe.addFirst(p.partner) else reihe.addLast(p.partner)
                setzen(p.partner, links)
            }
        }
        val partner = partnerVon(mitte)
        partner.firstOrNull()?.let { erster ->
            val istVater = partner.size == 1 && erster.familie.mutter == mitte
            gesetzt += erster.partner
            if (istVater || partner.size > 1) { reihe.addFirst(erster.partner); setzen(erster.partner, links = true) }
            else { reihe.addLast(erster.partner); setzen(erster.partner, links = false) }
        }
        setzen(mitte, links = false)
        return reihe.toList() to mitte
    }

    // ── Anordnung (eigene, siehe oben) ───────────────────────────────

    /** Knoten der Anordnung: eine Partnergruppe oder der Platzhalter einer Linie, die eine Ebene durchquert. */
    private class Knoten(val gruppe: Partnergruppe?, val ebene: Int, val breite: Double, val vorrang: Double) {
        var pos = 0
        var x = 0.0
        var summe = 0.0
        var zahl = 0
    }

    /** Wovon Linien ausgehen: eine Familie (Markierung) oder ein einzelner Elternteil (Karte); [dx] ab dem linken Rand der Gruppe. */
    private class Quelle(val knoten: Knoten, val dx: Double, val familie: Gruppenfamilie?) {
        val kette = HashMap<Int, Knoten>()
        var startY = 0.0
        val startX get() = knoten.x + dx
        /** Der Punkt der Quelle auf [ebene]: sie selbst oder ihr Platzhalter dort. */
        fun auf(ebene: Int): Pair<Knoten, Double> = if (ebene == knoten.ebene) knoten to dx else kette.getValue(ebene) to 0.0
    }

    private class Strecke(val oben: Knoten, val obenDx: Double, val unten: Knoten, val untenDx: Double)

    private enum class Art { Normal, Bogen, Umweg }

    private class Weg(val kante: Kindkante, val quelle: Quelle, val ziel: Knoten, val zielDx: Double, val art: Art) { var eintritt = 0.0 }

    fun anordnen(m: Beziehungsmodell, wurzel: String, masse: Beziehungsmasse = Beziehungsmasse()): Beziehungsplan {
        val b = masse.karteB; val h = masse.karteH
        if (m.gruppen.isEmpty()) return Beziehungsplan(emptyList(), emptyList(), emptyList(), 0.0, 0.0, masse, wurzel, 0)
        fun kartenMitte(i: Int) = i * (b + LUECKE) + b / 2
        // Wo die Linien einer Familie beginnen: in der Luecke, sonst unter der Karte des aeusseren Partners zur Mitte hin (Quelle: `familyStart`)
        fun familienStart(f: Gruppenfamilie): Double =
            if (f.nebeneinander) (kartenMitte(f.links) + kartenMitte(f.rechts)) / 2
            else kartenMitte(f.aussen!!) + (if (f.aussen == f.rechts) -1 else 1) * b / 4

        // 1. Ebenen: laengster Weg von den Gruppen ohne Eltern; was danach uebrig bleibt, haengt in einem Kreis
        val n = m.gruppen.size
        fun quellgruppe(k: Kindkante) = m.gruppeVon.getValue(k.familie?.vater ?: k.vonPerson!!)
        val nach = Array(n) { mutableListOf<Int>() }
        val von = Array(n) { mutableListOf<Int>() }
        for (k in m.kanten) {
            val a = quellgruppe(k).index; val z = m.gruppeVon.getValue(k.kind).index
            if (a != z) { nach[a] += z; von[z] += a }
        }
        val ebene = IntArray(n)
        val offeneEltern = IntArray(n) { von[it].size }
        val erledigt = BooleanArray(n)
        val folge = mutableListOf<Int>()
        val bereit = ArrayDeque<Int>()
        (0 until n).filter { offeneEltern[it] == 0 }.forEach { bereit.addLast(it) }
        while (folge.size < n) {
            if (bereit.isEmpty()) {
                // Kreis (nur mit fehlerhaften Daten): die erste offene Gruppe ohne Ruecksicht auf ihre restlichen Eltern setzen
                val g = (0 until n).filter { !erledigt[it] }.minBy { offeneEltern[it] }
                offeneEltern[g] = 0
                bereit.addLast(g)
            }
            val g = bereit.removeFirst()
            if (erledigt[g]) continue
            erledigt[g] = true
            folge += g
            for (z in nach[g]) {
                if (erledigt[z]) continue
                ebene[z] = max(ebene[z], ebene[g] + 1)
                if (--offeneEltern[z] == 0) bereit.addLast(z)
            }
        }
        // Gruppen mit mehr Linien nach unten als nach oben ruecken an ihre Kinder heran: kuerzere Linien
        for (g in folge.asReversed()) {
            val kinder = nach[g].filter { ebene[it] > ebene[g] }
            val eltern = von[g].count { ebene[it] < ebene[g] }
            if (kinder.isNotEmpty() && kinder.size > eltern) ebene[g] = max(ebene[g], kinder.minOf { ebene[it] } - 1)
        }
        val kleinste = ebene.min()
        val ebenenzahl = ebene.max() - kleinste + 1

        // 2. Knoten, Quellen, Platzhalter und Strecken zwischen benachbarten Ebenen
        val start = startfolge(m, ::quellgruppe, ::familienStart, ::kartenMitte)
        val knoten = Array(n) { i ->
            val g = m.gruppen[i]
            Knoten(g, ebene[i] - kleinste, g.mitglieder.size * b + (g.mitglieder.size - 1) * LUECKE, start.getValue(i).toDouble())
        }
        val ebenen = List(ebenenzahl) { mutableListOf<Knoten>() }
        knoten.forEach { ebenen[it.ebene] += it }
        val strecken = List(max(0, ebenenzahl - 1)) { mutableListOf<Strecke>() }
        val quellen = LinkedHashMap<String, Quelle>()
        val verlaeufe = m.kanten.map { k ->
            val gruppe = quellgruppe(k)
            val kn = knoten[gruppe.index]
            val quelle = quellen.getOrPut(k.familie?.let { "f:" + it.handle } ?: ("p:" + k.vonPerson)) {
                val gf = k.familie?.let { f -> gruppe.familien.first { it.familie.handle == f.handle } }
                Quelle(kn, gf?.let(::familienStart) ?: kartenMitte(gruppe.mitglieder.indexOf(k.vonPerson)), gf)
            }
            val zielgruppe = m.gruppeVon.getValue(k.kind)
            val ziel = knoten[zielgruppe.index]
            val zielDx = kartenMitte(zielgruppe.mitglieder.indexOf(k.kind))
            val art = if (ziel === kn) Art.Bogen else if (ziel.ebene > kn.ebene) Art.Normal else Art.Umweg
            if (art == Art.Normal) {
                for (e in kn.ebene + 1 until ziel.ebene) if (e !in quelle.kette) {
                    val (oben, obenDx) = quelle.auf(e - 1)
                    val platz = Knoten(null, e, 0.0, kn.vorrang + 0.5)
                    quelle.kette[e] = platz
                    ebenen[e] += platz
                    strecken[e - 1] += Strecke(oben, obenDx, platz, 0.0)
                }
                val (oben, obenDx) = quelle.auf(ziel.ebene - 1)
                strecken[ziel.ebene - 1] += Strecke(oben, obenDx, ziel, zielDx)
            }
            Weg(k, quelle, ziel, zielDx, art)
        }

        // 3. Reihenfolge je Ebene: Schwerpunkt der Nachbarn, abwechselnd von oben und von unten; der beste Stand bleibt
        fun wert(k: Knoten, dx: Double) = k.pos + if (k.breite > 0) (dx / k.breite - 0.5) * 0.8 else 0.0
        fun nummern(l: List<Knoten>) = l.forEachIndexed { i, k -> k.pos = i }
        ebenen.forEach { l -> l.sortBy { it.vorrang }; nummern(l) }
        fun kreuzungen(): Int = strecken.sumOf { l ->
            val paare = l.map { wert(it.oben, it.obenDx) to wert(it.unten, it.untenDx) }.sortedWith(compareBy({ it.first }, { it.second }))
            umkehrungen(DoubleArray(paare.size) { paare[it].second })
        }
        fun ordnen(e: Int, vonOben: Boolean) {
            val l = ebenen[e]
            l.forEach { it.summe = 0.0; it.zahl = 0 }
            val nachbarn = if (vonOben) strecken.getOrNull(e - 1) else strecken.getOrNull(e)
            nachbarn?.forEach { s ->
                if (vonOben) { s.unten.summe += wert(s.oben, s.obenDx); s.unten.zahl++ } else { s.oben.summe += wert(s.unten, s.untenDx); s.oben.zahl++ }
            }
            // Wer keinen Nachbarn hat, behaelt seine Stelle
            l.sortBy { if (it.zahl > 0) it.summe / it.zahl else it.pos.toDouble() }
            nummern(l)
        }
        var beste = kreuzungen()
        var bestStand = ebenen.map { it.toList() }
        var ohneGewinn = 0
        var runde = 0
        while (beste > 0 && runde < 24 && ohneGewinn < 4) {
            if (runde % 2 == 0) for (e in 1 until ebenenzahl) ordnen(e, vonOben = true)
            else for (e in ebenenzahl - 2 downTo 0) ordnen(e, vonOben = false)
            val jetzt = kreuzungen()
            if (jetzt < beste) { beste = jetzt; bestStand = ebenen.map { it.toList() }; ohneGewinn = 0 } else ohneGewinn++
            runde++
        }
        bestStand.forEachIndexed { e, l -> ebenen[e].clear(); ebenen[e] += l; nummern(l) }

        // 4. Waagerechte Lage: Wunsch ist die Mitte der verbundenen Punkte, der Mindestabstand in der Ebene bleibt gewahrt
        fun abstand(a: Knoten, c: Knoten) = if (a.gruppe != null && c.gruppe != null) LUECKE else if (a.gruppe == null && c.gruppe == null) SPUR else PLATZHALTER_ABSTAND
        for (l in ebenen) { var x = 0.0; l.forEachIndexed { i, k -> if (i > 0) x += l[i - 1].breite + abstand(l[i - 1], k); k.x = x } }
        fun ruecken(e: Int, vonOben: Boolean) {
            val l = ebenen[e]
            l.forEach { it.summe = 0.0; it.zahl = 0 }
            val nachbarn = if (vonOben) strecken.getOrNull(e - 1) else strecken.getOrNull(e)
            nachbarn?.forEach { s ->
                if (vonOben) { s.unten.summe += s.oben.x + s.obenDx - s.untenDx; s.unten.zahl++ } else { s.oben.summe += s.unten.x + s.untenDx - s.obenDx; s.oben.zahl++ }
            }
            val versatz = DoubleArray(l.size)
            for (i in 1 until l.size) versatz[i] = versatz[i - 1] + l[i - 1].breite + abstand(l[i - 1], l[i])
            val lage = entzerren(DoubleArray(l.size) { i -> (if (l[i].zahl > 0) l[i].summe / l[i].zahl else l[i].x) - versatz[i] })
            l.forEachIndexed { i, k -> k.x = lage[i] + versatz[i] }
        }
        repeat(6) {
            for (e in ebenenzahl - 2 downTo 0) ruecken(e, vonOben = false)
            for (e in 1 until ebenenzahl) ruecken(e, vonOben = true)
        }

        // 5. Linien, die oben in eine Karte muenden: nebeneinander in der Reihenfolge ihrer Quellen
        verlaeufe.groupBy { it.kante.kind }.values.forEach { zu ->
            val schritt = min(EINTRITT, (b - 2 * EINTRITT_RAND) / max(1, zu.size - 1))
            zu.sortedBy { it.quelle.startX }.forEachIndexed { i, v ->
                val x = v.ziel.x + v.zielDx + (i - (zu.size - 1) / 2.0) * schritt
                v.eintritt = if (abs(x - v.quelle.startX) < FANG) v.quelle.startX else x
            }
        }

        // 6. Querlinien je Zwischenraum auf Spuren verteilen; Zwischenraum -1 liegt ueber der ersten Ebene
        class Balken(val von: Double, val bis: Double) { var spur = 0 }
        val balken = HashMap<Pair<Quelle, Int>, Balken>()
        val umwege = verlaeufe.filter { it.art == Art.Umweg }
        val linksAussen = ebenen.minOf { it.first().x }
        val gasse = umwege.withIndex().associate { (i, v) -> v to linksAussen - RAND - i * SPUR }
        val jeRaum = HashMap<Int, MutableList<Balken>>()
        val normalJeQuelle = verlaeufe.filter { it.art == Art.Normal }.groupBy { it.quelle }
        for (q in quellen.values) {
            val ziele = normalJeQuelle[q].orEmpty()
            val tiefste = ziele.maxOfOrNull { it.ziel.ebene } ?: continue
            for (e in q.knoten.ebene until tiefste) {
                val (oben, obenDx) = q.auf(e)
                val xs = mutableListOf(oben.x + obenDx)
                ziele.filter { it.ziel.ebene == e + 1 }.forEach { xs += it.eintritt }
                q.kette[e + 1]?.let { xs += it.x }
                if (xs.max() - xs.min() > 0.5) Balken(xs.min(), xs.max()).also { balken[q to e] = it; jeRaum.getOrPut(e) { mutableListOf() } += it }
            }
        }
        val umwegBalken = umwege.associateWith { v ->
            val g = gasse.getValue(v)
            val unten = Balken(g, v.quelle.startX).also { jeRaum.getOrPut(v.quelle.knoten.ebene) { mutableListOf() } += it }
            val oben = Balken(g, v.eintritt).also { jeRaum.getOrPut(v.ziel.ebene - 1) { mutableListOf() } += it }
            unten to oben
        }
        val spuren = HashMap<Int, Int>()
        for ((raum, l) in jeRaum) {
            val enden = mutableListOf<Double>()
            for (bk in l.sortedBy { it.von }) {
                val frei = enden.indexOfFirst { it + SPUR < bk.von }
                if (frei < 0) { bk.spur = enden.size; enden += bk.bis } else { bk.spur = frei; enden[frei] = bk.bis }
            }
            spuren[raum] = enden.size
        }

        // 7. Senkrechte Lage: je Ebene Raum fuer Bogen (oben) und Klammern (unten), dazwischen die Spuren
        fun klammern(g: Partnergruppe) = g.familien.count { !it.nebeneinander }
        fun raumHoehe(raum: Int): Double {
            val s = spuren[raum] ?: 0
            val innen = raum in 0 until ebenenzahl - 1
            return if (s == 0 && !innen) 0.0 else 2 * ZWISCHEN + max(0, s - 1) * SPUR
        }
        val kartenY = DoubleArray(ebenenzahl)
        val raumY = HashMap<Int, Double>()
        var lauf = 0.0
        raumY[-1] = lauf; lauf += raumHoehe(-1)
        for (e in 0 until ebenenzahl) {
            val gruppen = ebenen[e].mapNotNull { it.gruppe }
            if (gruppen.any { it.bogen }) lauf += BOGEN + 2
            kartenY[e] = lauf
            lauf += h + (gruppen.maxOfOrNull { klammern(it).let { k -> if (k > 0) k * KLAMMER + MARKE + 2 else 0.0 } } ?: 0.0)
            raumY[e] = lauf; lauf += raumHoehe(e)
        }
        fun spurY(raum: Int, spur: Int) = raumY.getValue(raum) + ZWISCHEN + spur * SPUR

        // 8. Karten und Markierungen
        val karten = mutableListOf<Beziehungskarte>()
        val marken = mutableListOf<Familienmarke>()
        for (k in knoten) {
            val g = k.gruppe!!
            val oben = kartenY[k.ebene]
            g.mitglieder.forEachIndexed { i, handle -> karten += Beziehungskarte(handle, k.x + i * (b + LUECKE), oben, k.ebene) }
            // Kuerzere Klammern liegen ueber laengeren
            val tiefe = g.familien.filter { !it.nebeneinander }.sortedBy { it.rechts - it.links }.withIndex().associate { (i, f) -> f to (i + 1) * KLAMMER }
            for (f in g.familien) {
                val x = k.x + familienStart(f)
                val my: Double
                if (f.nebeneinander) {
                    my = oben + h / 2
                    marken += Familienmarke(f.familie.handle, x, my, listOf(Punkt(k.x + f.links * (b + LUECKE) + b, my), Punkt(k.x + f.rechts * (b + LUECKE), my)), emptyList())
                } else {
                    my = oben + h + tiefe.getValue(f)
                    val innen = k.x + kartenMitte(if (f.aussen == f.links) f.rechts else f.links)
                    marken += Familienmarke(f.familie.handle, x, my, emptyList(), listOf(Punkt(innen, oben + h), Punkt(innen, my), Punkt(x, my), Punkt(x, oben + h)))
                }
                quellen["f:" + f.familie.handle]?.startY = my
            }
        }
        quellen.values.filter { it.familie == null }.forEach { it.startY = kartenY[it.knoten.ebene] + h }

        // 9. Linien
        val linien = verlaeufe.map { v ->
            val q = v.quelle
            val p = mutableListOf(Punkt(q.startX, q.startY))
            val zielOben = kartenY[v.ziel.ebene]
            when (v.art) {
                // Kind in der Gruppe der Eltern: Bogen ueber die Reihe (Quelle: readLayout, "arch")
                Art.Bogen -> { p += Punkt(q.startX, zielOben - BOGEN); p += Punkt(v.eintritt, zielOben - BOGEN) }
                Art.Normal -> {
                    var x = q.startX
                    for (e in q.knoten.ebene until v.ziel.ebene) {
                        val weiter = if (e == v.ziel.ebene - 1) v.eintritt else q.kette.getValue(e + 1).x
                        val sy = spurY(e, balken[q to e]?.spur ?: 0)
                        p += Punkt(x, sy); p += Punkt(weiter, sy)
                        x = weiter
                    }
                }
                // Kind steht nicht unter den Eltern (Kreis): aussen am Diagramm vorbei, damit keine Karte gekreuzt wird
                Art.Umweg -> {
                    val (unten, oben) = umwegBalken.getValue(v)
                    val g = gasse.getValue(v)
                    val y1 = spurY(q.knoten.ebene, unten.spur); val y2 = spurY(v.ziel.ebene - 1, oben.spur)
                    p += Punkt(q.startX, y1); p += Punkt(g, y1); p += Punkt(g, y2); p += Punkt(v.eintritt, y2)
                }
            }
            p += Punkt(v.eintritt, zielOben)
            Beziehungslinie(v.kante.kind, bereinigen(p), v.kante.beziehung != "Birth")
        }

        // 10. Alles in den Bereich ab (RAND, RAND) schieben
        val alleX = karten.flatMap { listOf(it.x, it.x + b) } + linien.flatMap { l -> l.punkte.map { it.x } } + marken.flatMap { listOf(it.x - MARKE, it.x + MARKE) }
        val alleY = karten.flatMap { listOf(it.y, it.y + h) } + linien.flatMap { l -> l.punkte.map { it.y } } + marken.flatMap { listOf(it.y - MARKE, it.y + MARKE) }
        val dx = RAND - alleX.min(); val dy = RAND - alleY.min()
        fun Punkt.verschoben() = Punkt(this.x + dx, this.y + dy)
        return Beziehungsplan(
            karten.map { it.copy(x = it.x + dx, y = it.y + dy) },
            marken.map { it.copy(x = it.x + dx, y = it.y + dy, partnerlinie = it.partnerlinie.map { p -> p.verschoben() }, klammer = it.klammer.map { p -> p.verschoben() }) },
            linien.map { it.copy(punkte = it.punkte.map { p -> p.verschoben() }) },
            alleX.max() + dx + RAND, alleY.max() + dy + RAND, masse, wurzel, beste,
        )
    }

    /**
     * Ausgangsreihenfolge der Gruppen wie die Reihenfolge, in der Gramps Web sie an Graphviz gibt (`declarationOrder`): in
     * der Breite von den Gruppen aus, zu denen keine andere fuehrt, die Linien einer Gruppe von links nach rechts.
     */
    private fun startfolge(m: Beziehungsmodell, quellgruppe: (Kindkante) -> Partnergruppe, familienStart: (Gruppenfamilie) -> Double,
                           kartenMitte: (Int) -> Double): Map<Int, Int> {
        fun startX(k: Kindkante): Double {
            val g = quellgruppe(k)
            val f = k.familie ?: return kartenMitte(g.mitglieder.indexOf(k.vonPerson))
            return familienStart(g.familien.first { it.familie.handle == f.handle })
        }
        val eigene = HashMap<Int, MutableList<IndexedValue<Kindkante>>>()
        m.kanten.withIndex().forEach { eigene.getOrPut(quellgruppe(it.value).index) { mutableListOf() } += it }
        val erreicht = m.kanten.filter { quellgruppe(it) !== m.gruppeVon.getValue(it.kind) }.map { m.gruppeVon.getValue(it.kind).index }.toSet()
        val saat = m.gruppen.filter { it.index !in erreicht } + m.gruppen
        val folge = mutableListOf<Int>()
        val gesehen = HashSet<Int>()
        var naechste = 0
        var i = 0
        while (true) {
            if (i == folge.size) {
                while (naechste < saat.size && saat[naechste].index in gesehen) naechste++
                if (naechste == saat.size) break
                saat[naechste].index.let { gesehen += it; folge += it }
            }
            eigene[folge[i]].orEmpty().sortedWith(compareBy({ startX(it.value) }, { it.index })).forEach { k ->
                val ziel = m.gruppeVon.getValue(k.value.kind).index
                if (gesehen.add(ziel)) folge += ziel
            }
            i++
        }
        return folge.withIndex().associate { (stelle, gruppe) -> gruppe to stelle }
    }

    /** Zahl der Paare i < j mit a[i] > a[j] (Kreuzungen zweier Strecken), durch Mischen gezaehlt. */
    internal fun umkehrungen(a: DoubleArray): Int {
        if (a.size < 2) return 0
        val hilf = DoubleArray(a.size)
        fun zaehlen(von: Int, bis: Int): Long {
            if (bis - von < 2) return 0
            val mitte = (von + bis) / 2
            var zahl = zaehlen(von, mitte) + zaehlen(mitte, bis)
            var i = von; var j = mitte; var k = von
            while (i < mitte && j < bis) {
                if (a[i] <= a[j]) hilf[k++] = a[i++] else { hilf[k++] = a[j++]; zahl += mitte - i }
            }
            while (i < mitte) hilf[k++] = a[i++]
            while (j < bis) hilf[k++] = a[j++]
            hilf.copyInto(a, von, von, bis)
            return zahl
        }
        return zaehlen(0, a.size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * Die aufsteigende Folge, die den Wuenschen im Mittel der Quadrate am naechsten kommt (zusammenlegen benachbarter
     * Verstoesse): so behalten die Knoten einer Ebene ihre Reihenfolge und ihren Mindestabstand.
     */
    internal fun entzerren(wunsch: DoubleArray): DoubleArray {
        val summe = DoubleArray(wunsch.size); val zahl = IntArray(wunsch.size)
        var bloecke = 0
        for (w in wunsch) {
            summe[bloecke] = w; zahl[bloecke] = 1; bloecke++
            while (bloecke > 1 && summe[bloecke - 2] / zahl[bloecke - 2] > summe[bloecke - 1] / zahl[bloecke - 1]) {
                summe[bloecke - 2] += summe[bloecke - 1]; zahl[bloecke - 2] += zahl[bloecke - 1]; bloecke--
            }
        }
        val ergebnis = DoubleArray(wunsch.size)
        var i = 0
        for (bl in 0 until bloecke) repeat(zahl[bl]) { ergebnis[i++] = summe[bl] / zahl[bl] }
        return ergebnis
    }

    /** Doppelte Punkte und Punkte mitten auf einer Geraden entfernen. */
    private fun bereinigen(p: List<Punkt>): List<Punkt> {
        val ohneDoppelte = p.filterIndexed { i, q -> i == 0 || abs(q.x - p[i - 1].x) > 1e-6 || abs(q.y - p[i - 1].y) > 1e-6 }
        return ohneDoppelte.filterIndexed { i, q ->
            if (i == 0 || i == ohneDoppelte.lastIndex) return@filterIndexed true
            val a = ohneDoppelte[i - 1]; val c = ohneDoppelte[i + 1]
            !((abs(a.x - q.x) < 1e-6 && abs(q.x - c.x) < 1e-6) || (abs(a.y - q.y) < 1e-6 && abs(q.y - c.y) < 1e-6))
        }
    }
}
