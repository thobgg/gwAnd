package de.bgghome.gwand.daten

import de.bgghome.gwand.api.Ereignis
import de.bgghome.gwand.api.GrampsDatum
import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.GrampsPerson
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/**
 * Ein unsicherer Abschnitt eines Balkens von [von] bis [bis] (Julianische Tageszahlen): [ein] wird von links nach rechts
 * deckend, sonst umgekehrt (Gramps Web, charts/LifespanChart.js:176-227, dort `fades` mit `kind` "in"/"out").
 */
data class Verlauf(val von: Double, val bis: Double, val ein: Boolean)

/** Ausdehnung eines Lebensbalkens auf der Zeitachse (Julianische Tageszahlen) mit seinen unsicheren Abschnitten. */
data class Lebensbalken(val start: Double, val ende: Double, val verlaeufe: List<Verlauf>)

/** Unsichere Ausdehnung eines Datums; bei einem genauen Datum sind [von] und [bis] gleich (LifespanChart.js:143-174). */
data class Datumsrand(val von: Double, val bis: Double, val unsicher: Boolean)

/** Tag, Monat und Jahr eines Datums; ein fehlender Tag oder Monat ist 0 (LifespanChart.js:99-111). */
data class Datumsteile(val tag: Int, val monat: Int, val jahr: Int)

/** Geburt eines Kindes auf dem Balken eines Elternteils: Zeitpunkt, Alter des Elternteils (null ohne dessen Geburtsdatum), Name des Kindes. */
data class Kindmarke(val tag: Double, val alter: Int?, val name: String)

/**
 * Eine Zeile des Diagramms.
 *
 * @param schluessel Stelle im Baum: "p" die Mittelperson, "pf" ihr Vater, "pfm" dessen Mutter …, Kinder "pc0", "pc1" …
 *   Wer mehrfach Vorfahr ist, hat je Stelle eine Zeile (LifespanChart.js:281-306).
 * @param generation 0 Mittelperson, 1 Eltern, 2 Grosseltern …, -1 Kinder
 * @param jahre "1900–1980", "1900–" bei Lebenden, "?–1980", "1900–?"; leer ohne jedes Datum (LifespanChart.js:533-549)
 * @param balken null, wenn es nichts zu zeichnen gibt (kein Datum)
 * @param alter Alter am Ende des Balkens: beim Tod oder heute; null ohne Geburtsdatum oder ohne Sterbedatum bei Verstorbenen
 * @param geburt Geburtstag als Tageszahl, fuer die Verbindungslinie zu den Eltern
 */
data class Spannenzeile(
    val schluessel: String,
    val generation: Int,
    val handle: String,
    val name: String,
    val jahre: String,
    val geschlecht: String,
    val privat: Boolean,
    val balken: Lebensbalken?,
    val lebt: Boolean,
    val alter: Int? = null,
    val alterUngefaehr: Boolean = false,
    val geburt: Double? = null,
    val kinder: List<Kindmarke> = emptyList(),
    val heiraten: List<Double> = emptyList(),
) {
    /** Text hinter dem Balken: Sterbezeichen und Alter beim Tod, bei Lebenden nur das Alter; "~" bei unsicheren Daten (LifespanChart.js:795-817). */
    fun endtext(todZeichen: String = "†"): String =
        if (alter == null) "" else (if (lebt) "" else "$todZeichen ") + (if (alterUngefaehr) "~" else "") + alter
}

/** Verbindung zwischen der Zeile eines Elternteils und der eines Kindes (gezeichnet am Geburtstag des Kindes). */
data class Spannenkante(val eltern: String, val kind: String)

/**
 * Das fertige Diagramm.
 *
 * @param zeilen von oben nach unten: aelteste Generation zuerst, darin Vaterseite vor Mutterseite, dann die Mittelperson,
 *   zuletzt ihre Kinder (LifespanChart.js:421-430)
 * @param von Anfang und [bis] Ende der Zeitachse ohne Zoom, mit 3 % Rand (LifespanChart.js:436-458)
 */
data class Spannendiagramm(
    val mitte: String,
    val zeilen: List<Spannenzeile>,
    val kanten: List<Spannenkante>,
    val von: Double,
    val bis: Double,
    val heute: Double,
)

/** Eine Marke der Zeitachse: [monat] 0 = Jahresmarke, sonst 1..12. */
data class Achsmarke(val tag: Double, val jahr: Int, val monat: Int)

/** Ueberschrift einer Generation in der Hoehe [y] (Mitte des Kopfstreifens). */
data class Spannenkopf(val y: Float, val generation: Int)

/**
 * Senkrechte Anordnung in dp.
 *
 * @param balkenMitte Mitte des Balkens je Zeile (Schluessel der Zeile)
 * @param bahnOben Oberkante der Bahn je Zeile; die Bahn ist [bahn] hoch
 */
data class Spannenplan(
    val schmal: Boolean,
    val links: Float,
    val rechts: Float,
    val bahn: Float,
    val balkenMitte: Map<String, Float>,
    val bahnOben: Map<String, Float>,
    val koepfe: List<Spannenkopf>,
    val hoehe: Float,
)

/**
 * Lebensspannen-Diagramm nach Gramps Web (charts/LifespanChart.js, components/GrampsjsLifespanChart.js): je Vorfahr ein
 * Balken auf einer gemeinsamen Zeitachse, nach Generationen gruppiert, dazu die Kinder der Mittelperson. Reine Rechnung:
 * Zeiten sind Julianische Tageszahlen (der Sortierwert `sortval` eines Gramps-Datums), auch gebrochen.
 */
object Lebensspannen {
    /** "Um"/geschaetzt: 25 Jahre nach beiden Seiten (LifespanChart.js:32-34). */
    const val UNGEFAEHR_JAHRE = 25
    /** Breite des Verlaufs bei "vor"/"nach" und bei einem ganz unbekannten Ende (LifespanChart.js:35-37). */
    const val FEHLEND_JAHRE = 50
    /** Ohne Sterbeereignis und vor mehr als so vielen Jahren geboren: gilt als verstorben (LifespanChart.js:38-40). */
    const val LEBENSGRENZE = 100
    /** Unter dieser Breite (dp) stehen Name und Jahre ueber dem Balken (LifespanChart.js:41, 380-389). */
    const val SCHMAL_UNTER = 560f
    const val BALKEN_HOEHE = 18f
    const val KOPF_HOEHE = 34f
    const val NAMENSSPALTE = 220f
    /** Platz fuer Zeichen und Alter einer Kindmarke (LifespanChart.js:43-44). */
    const val KINDMARKE_BREITE = 30f
    /** Zoom der Zeitachse (LifespanChart.js:908 `scaleExtent([1, 40])`), ein Schritt der Knoepfe (views/GrampsjsViewTree.js:60). */
    const val ZOOM_GROESST = 40f
    const val ZOOM_SCHRITT = 1.25f
    /** Vorfahren-Generationen: Vorgabe und kleinster Wert wie in Gramps Web (views/treeChartDefinitions.js:120-127, 498). */
    const val GENERATIONEN_VORGABE = 3
    const val GENERATIONEN_MIN = 1
    const val GENERATIONEN_MAX = 6

    // Modifikatoren und Qualitaet eines Gramps-Datums (gramps.gen.lib.date.Date; LifespanChart.js:47-53)
    private const val MOD_VOR = 1
    private const val MOD_NACH = 2
    private const val MOD_UM = 3
    private const val MOD_BEREICH = 4
    private const val MOD_SPANNE = 5
    private const val QUAL_GESCHAETZT = 1

    /** Tageszahl 2440588 ist der 1.1.1970 (LifespanChart.js:75-79). */
    private const val EPOCHE = 2440588L

    // ── Datumsrechnung ───────────────────────────────────────────────

    fun datum(tageszahl: Long): LocalDate = LocalDate.ofEpochDay(tageszahl - EPOCHE)
    fun tageszahl(datum: LocalDate): Long = datum.toEpochDay() + EPOCHE

    /** Kalenderjahr einer (auch gebrochenen) Tageszahl. */
    fun jahr(tag: Double): Int = datum(Math.floor(tag).toLong()).year

    /**
     * [jahre] Kalenderjahre weiter, der Bruchteil des Tages bleibt. Der 29.2. wird in einem Jahr ohne Schalttag zum 28.2.
     * (in Gramps Web zum 1.3., LifespanChart.js:81-85) - ein Tag Unterschied auf einem Verlauf ueber Jahrzehnte.
     */
    fun plusJahre(tag: Double, jahre: Int): Double {
        val ganz = Math.floor(tag)
        return tageszahl(datum(ganz.toLong()).plusYears(jahre.toLong())) + (tag - ganz)
    }

    /** Tageszahl zu Tag, Monat, Jahr; ein fehlender Tag oder Monat gilt als der erste (LifespanChart.js:91-97). */
    fun tageszahl(tag: Int, monat: Int, jahr: Int): Double =
        // Wie in JavaScript laufen zu grosse Werte in den naechsten Monat ueber, statt zu scheitern
        tageszahl(LocalDate.of(jahr, 1, 1).plusMonths((if (monat == 0) 1 else monat) - 1L).plusDays((if (tag == 0) 1 else tag) - 1L)).toDouble()

    fun ungefaehr(d: GrampsDatum): Boolean = d.modifier == MOD_UM || d.quality == QUAL_GESCHAETZT

    /** Tag, Monat, Jahr aus `dateval`; ohne Jahr dort aus dem Sortierwert (LifespanChart.js:99-111). */
    fun teile(d: GrampsDatum): Datumsteile {
        val jahr = d.teil(2)
        if (jahr != 0) return Datumsteile(d.teil(0), d.teil(1), jahr)
        return teile(datum(d.sortval))
    }

    fun teile(d: LocalDate) = Datumsteile(d.dayOfMonth, d.monthValue, d.year)

    /**
     * Alter in ganzen Jahren am Datum [bis] bei Geburt am Datum [von]. Ob der Geburtstag schon war, zaehlt nur, wenn beide
     * Daten einen Monat haben (und fuer den Tag: beide einen Tag) (LifespanChart.js:113-127).
     */
    fun alter(von: Datumsteile, bis: Datumsteile): Int {
        var alter = bis.jahr - von.jahr
        if (von.monat != 0 && bis.monat != 0) {
            val vorGeburtstag = bis.monat < von.monat || (bis.monat == von.monat && von.tag != 0 && bis.tag != 0 && bis.tag < von.tag)
            if (vorGeburtstag) alter -= 1
        }
        return alter
    }

    /**
     * Die unsichere Ausdehnung eines Datums: "vor" die 50 Jahre davor, "nach" die 50 Jahre danach, "zwischen"/"von–bis" der
     * Zeitraum selbst, "um" und geschaetzt 25 Jahre nach beiden Seiten (LifespanChart.js:143-174).
     */
    fun rand(d: GrampsDatum): Datumsrand {
        val anker = d.sortval.toDouble()
        if (d.modifier == MOD_VOR) return Datumsrand(plusJahre(anker, -FEHLEND_JAHRE), anker, true)
        if (d.modifier == MOD_NACH) return Datumsrand(anker, plusJahre(anker, FEHLEND_JAHRE), true)
        if (d.modifier == MOD_BEREICH || d.modifier == MOD_SPANNE) {
            val j1 = d.teil(2)
            val j2 = d.teil(6)
            if (j1 != 0 && j2 != 0) return Datumsrand(tageszahl(d.teil(0), d.teil(1), j1), tageszahl(d.teil(4), d.teil(5), j2), true)
        }
        if (ungefaehr(d)) return Datumsrand(plusJahre(anker, -UNGEFAEHR_JAHRE), plusJahre(anker, UNGEFAEHR_JAHRE), true)
        return Datumsrand(anker, anker, false)
    }

    fun unsicher(d: GrampsDatum?): Boolean = d != null && rand(d).unsicher

    /**
     * Ausdehnung des Balkens einer Person und seine unsicheren Abschnitte. Fehlt Geburt oder Tod, laeuft der Balken dort
     * ueber 50 Jahre aus; [lebt] laesst ihn [heute] enden. Null, wenn es nichts zu zeichnen gibt (LifespanChart.js:176-227).
     */
    fun balken(geburt: GrampsDatum?, tod: GrampsDatum?, lebt: Boolean, heute: Double): Lebensbalken? {
        val g = geburt?.let(::rand)
        if (lebt && g == null) return null
        val t = if (lebt) Datumsrand(heute, heute, false) else tod?.let(::rand)
        if (g == null && t == null) return null
        val verlaeufe = mutableListOf<Verlauf>()
        val start: Double
        val ende: Double
        if (g != null && t != null) {
            start = g.von
            ende = t.bis
            if (g.unsicher && t.unsicher && ((ungefaehr(geburt!!) && tod != null && ungefaehr(tod)) || g.bis > t.von)) {
                // Kein sicherer Teil: bis zur Mitte des Lebens ein, von dort aus
                val mitte = ((g.von + g.bis) / 2 + (t.von + t.bis) / 2) / 2
                verlaeufe += Verlauf(start, mitte, ein = true)
                verlaeufe += Verlauf(mitte, ende, ein = false)
            } else {
                if (g.unsicher) verlaeufe += Verlauf(g.von, g.bis, ein = true)
                if (t.unsicher) verlaeufe += Verlauf(t.von, t.bis, ein = false)
            }
        } else if (t != null) {
            // Nur der Tod ist bekannt
            ende = t.bis
            start = plusJahre(t.von, -FEHLEND_JAHRE)
            verlaeufe += Verlauf(start, t.von, ein = true)
            if (t.unsicher) verlaeufe += Verlauf(t.von, t.bis, ein = false)
        } else {
            // Nur die Geburt ist bekannt
            g!!
            start = g.von
            ende = plusJahre(g.bis, FEHLEND_JAHRE)
            if (g.unsicher) verlaeufe += Verlauf(g.von, g.bis, ein = true)
            verlaeufe += Verlauf(g.bis, ende, ein = false)
        }
        return Lebensbalken(start, ende, verlaeufe)
    }

    /** Deckkraft des Balkens zum Zeitpunkt [tag]: das Produkt seiner Verlaeufe (LifespanChart.js:229-242). */
    fun deckkraft(tag: Double, verlaeufe: List<Verlauf>): Float = verlaeufe.fold(1.0) { deckkraft, v ->
        val t = if (v.bis > v.von) ((tag - v.von) / (v.bis - v.von)).coerceIn(0.0, 1.0) else if (tag >= v.von) 1.0 else 0.0
        deckkraft * (if (v.ein) t else 1 - t)
    }.toFloat()

    /**
     * Stuetzstellen des Farbverlaufs ueber den Balken: Anteil der Breite (0..1) und Deckkraft dort, an den Enden und an
     * jeder Grenze eines Verlaufs im Inneren (LifespanChart.js:322-343).
     */
    fun stufen(b: Lebensbalken): List<Pair<Float, Float>> {
        val punkte = sortedSetOf(b.start, b.ende)
        b.verlaeufe.forEach { v -> listOf(v.von, v.bis).forEach { if (it > b.start && it < b.ende) punkte += it } }
        val breite = b.ende - b.start
        return punkte.map { (if (breite > 0) ((it - b.start) / breite).toFloat() else 0f) to deckkraft(it, b.verlaeufe) }
    }

    /** Die Abschnitte mit gestricheltem Umriss: die Verlaeufe, auf den Balken begrenzt und verschmolzen (LifespanChart.js:244-257, 761-766). */
    fun gestrichelt(b: Lebensbalken): List<Pair<Double, Double>> {
        val sortiert = b.verlaeufe.map { maxOf(b.start, it.von) to minOf(b.ende, it.bis) }.filter { it.second > it.first }.sortedBy { it.first }
        val aus = mutableListOf<Pair<Double, Double>>()
        for ((a, e) in sortiert) {
            val letzter = aus.lastOrNull()
            if (letzter != null && a <= letzter.second) aus[aus.lastIndex] = letzter.first to maxOf(letzter.second, e) else aus += a to e
        }
        return aus
    }

    /** Die Abschnitte mit durchgezogenem Umriss: der Rest des Balkens (LifespanChart.js:259-269). */
    fun durchgezogen(b: Lebensbalken): List<Pair<Double, Double>> {
        val aus = mutableListOf<Pair<Double, Double>>()
        var pos = b.start
        for ((a, e) in gestrichelt(b)) {
            if (a > pos) aus += pos to minOf(a, b.ende)
            pos = maxOf(pos, e)
        }
        if (pos < b.ende) aus += pos to b.ende
        return aus.filter { it.second > it.first }
    }

    // ── Aufbau aus den Personen ──────────────────────────────────────

    /** Datum des Geburts- oder Sterbeereignisses an der Stelle [index]; null ohne Ereignis oder ohne Sortierwert (LifespanChart.js:58-65). */
    internal fun ereignisdatum(p: GrampsPerson, index: Int): GrampsDatum? {
        if (index < 0) return null
        val roh = (p.extended?.events?.getOrNull(index) as? JsonObject)?.get("date") as? JsonObject ?: return null
        return runCatching { GrampsJson.decodeFromJsonElement(GrampsDatum.serializer(), roh) }.getOrNull()?.takeIf { it.sortval != 0L }
    }

    /** Name wie in Gramps Web in der Vorgabe "Nachname zuerst" (charts/util.js:12-16), sonst der Anzeigename, sonst die Gramps-ID. */
    internal fun name(p: GrampsPerson): String {
        val nachname = p.profile?.nachname.orEmpty().trim()
        val vorname = p.profile?.vorname.orEmpty().trim()
        return listOf(nachname, vorname).filter { it.isNotEmpty() }.joinToString(", ")
            .ifEmpty { p.profile?.anzeigename.orEmpty().trim() }.ifEmpty { p.grampsId }
    }

    /** Handles aller Ereignisse der Partnerfamilien: darunter sind die Heiraten (GrampsjsLifespanChart.js:160-166). */
    fun familienEreignisse(personen: List<GrampsPerson>): Set<String> =
        personen.flatMap { p -> p.extended?.families.orEmpty().flatMap { f -> f.ereignisse.map { it.ref } } }.filter { it.isNotEmpty() }.toSet()

    /**
     * Kinder der Mittelperson aus allen Familien, in denen sie Elternteil ist, jedes einmal: aus seiner Elternfamilie, wenn
     * die dabei ist, sonst aus der ersten (charts/model/FamilyGraph.js `childRelations`).
     */
    internal fun kinder(mitte: GrampsPerson, nachHandle: Map<String, GrampsPerson>): List<String> {
        val eintraege = mitte.extended?.families.orEmpty()
            .filter { it.vater == mitte.handle || it.mutter == mitte.handle }
            .flatMap { f -> f.kinder.map { f.handle to it.ref } }
        val gewaehlt = mutableMapOf<String, Pair<String, String>>()
        for (e in eintraege) {
            val eltern = nachHandle[e.second]?.extended?.elternfamilie?.handle
            if (e.second !in gewaehlt || e.first == eltern) gewaehlt[e.second] = e
        }
        return eintraege.filter { gewaehlt[it.second] === it }.map { it.second }
    }

    private class Knoten(val person: GrampsPerson, val generation: Int, val schluessel: String, val reihe: Int = 0)

    /**
     * @param mitte Handle der Mittelperson
     * @param personen Ergebnis von [de.bgghome.gwand.api.GwClient.spannenPersonen]
     * @param generationen Vorfahren-Generationen ueber der Mittelperson
     * @param ereignisse Familienereignisse nach Handle ([de.bgghome.gwand.api.GwClient.familienEreignisse]); leer = ohne Heiraten
     */
    fun bauen(mitte: String, personen: List<GrampsPerson>, generationen: Int, ereignisse: Map<String, Ereignis>, heute: LocalDate): Spannendiagramm {
        val nachHandle = personen.filter { it.handle.isNotEmpty() }.associateBy { it.handle }
        val knoten = mutableListOf<Knoten>()
        val kanten = mutableListOf<Pair<Knoten, Knoten>>()
        // Vorfahren ueber die Elternfamilie: erst der Vater, dann die Mutter (LifespanChart.js:287-306, charts/util.js getTree)
        fun besuchen(handle: String?, generation: Int, schluessel: String): Knoten? {
            val p = handle?.let { nachHandle[it] } ?: return null
            val k = Knoten(p, generation, schluessel)
            knoten += k
            if (generation < generationen) {
                val eltern = p.extended?.elternfamilie
                besuchen(eltern?.vater, generation + 1, schluessel + "f")?.let { kanten += it to k }
                besuchen(eltern?.mutter, generation + 1, schluessel + "m")?.let { kanten += it to k }
            }
            return k
        }
        val wurzel = besuchen(mitte, 0, "p")
        val heuteTag = tageszahl(heute).toDouble()
        if (wurzel == null) return Spannendiagramm(mitte, emptyList(), emptyList(), heuteTag, heuteTag, heuteTag)
        kinder(wurzel.person, nachHandle).forEachIndexed { i, h ->
            val p = nachHandle[h] ?: return@forEachIndexed
            val k = Knoten(p, -1, "pc$i", i)
            knoten += k
            kanten += wurzel to k
        }
        val sortiert = knoten.sortedWith { a, b ->
            when {
                a.generation != b.generation -> b.generation - a.generation
                a.generation < 0 -> a.reihe - b.reihe
                else -> a.schluessel.compareTo(b.schluessel)
            }
        }

        var von = heuteTag
        var bis = heuteTag
        val zeilen = sortiert.map { k ->
            val p = k.person
            val geburt = ereignisdatum(p, p.geburtIndex)
            val tod = ereignisdatum(p, p.todIndex)
            // Ohne Sterbeereignis lebt nur, wer vor hoechstens 100 Jahren geboren ist (LifespanChart.js:442-446)
            val lebt = p.todIndex == -1 && !(geburt != null && plusJahre(geburt.sortval.toDouble(), LEBENSGRENZE) < heuteTag)
            val balken = balken(geburt, tod, lebt, heuteTag)
            if (balken != null) { von = minOf(von, balken.start); bis = maxOf(bis, balken.ende) }
            val geburtTeile = geburt?.let(::teile)
            val jahre = if (geburt == null && tod == null) "" else
                (geburt?.let { "${datum(it.sortval).year}" } ?: "?") + "–" + (if (lebt) "" else tod?.let { "${datum(it.sortval).year}" } ?: "?")
            val mitAlter = geburtTeile != null && (lebt || tod != null)
            val kindmarken = kanten.filter { it.first === k }.mapNotNull { (_, kind) ->
                val g = ereignisdatum(kind.person, kind.person.geburtIndex) ?: return@mapNotNull null
                Kindmarke(g.sortval.toDouble(), geburtTeile?.let { alter(it, teile(g)) }, name(kind.person))
            }.sortedBy { it.tag }
            // Je Partnerfamilie das erste Ereignis der Art "Marriage" (LifespanChart.js:869-886)
            val heiraten = p.extended?.families.orEmpty().mapNotNull { f ->
                f.ereignisse.mapNotNull { ereignisse[it.ref] }.firstOrNull { it.type == "Marriage" }?.date?.sortval?.takeIf { it != 0L }?.toDouble()
            }
            Spannenzeile(
                schluessel = k.schluessel, generation = k.generation, handle = p.handle, name = name(p), jahre = jahre,
                geschlecht = Anzeige.geschlecht(p), privat = p.private, balken = balken, lebt = lebt,
                alter = if (mitAlter) alter(geburtTeile!!, if (lebt) teile(heute) else teile(tod!!)) else null,
                alterUngefaehr = if (lebt) unsicher(geburt) else unsicher(geburt) || unsicher(tod),
                geburt = geburt?.sortval?.toDouble(), kinder = kindmarken, heiraten = heiraten,
            )
        }
        val spanne = (bis - von).takeIf { it != 0.0 } ?: 1.0
        return Spannendiagramm(
            mitte = mitte, zeilen = zeilen, kanten = kanten.map { Spannenkante(it.first.schluessel, it.second.schluessel) },
            von = von - spanne * 0.03, bis = bis + spanne * 0.03, heute = heuteTag,
        )
    }

    // ── Anordnung und Achse ──────────────────────────────────────────

    /**
     * Senkrechte Anordnung (LifespanChart.js:383-391, 472-491): je Generation ein Kopfstreifen, darunter je Person eine Bahn.
     * Schmal stehen Name und Jahre ueber dem Balken in derselben, hoeheren Bahn; sonst links in einer Spalte.
     *
     * @param breite verfuegbare Breite in dp
     * @param oben freier Rand ueber der ersten Zeile, [unten] unter der letzten (dp)
     */
    fun anordnen(zeilen: List<Spannenzeile>, breite: Float, oben: Float = 24f, unten: Float = 36f): Spannenplan {
        val schmal = breite < SCHMAL_UNTER
        val bahn = if (schmal) 56f else 40f
        val mitten = mutableMapOf<String, Float>()
        val bahnen = mutableMapOf<String, Float>()
        val koepfe = mutableListOf<Spannenkopf>()
        var y = oben
        var vorher: Int? = null
        for (z in zeilen) {
            if (z.generation != vorher) {
                koepfe += Spannenkopf(y + KOPF_HOEHE / 2, z.generation)
                y += KOPF_HOEHE
                vorher = z.generation
            }
            bahnen[z.schluessel] = y
            mitten[z.schluessel] = if (schmal) y + bahn - BALKEN_HOEHE / 2 - 4 else y + bahn / 2
            y += bahn
        }
        return Spannenplan(schmal, links = if (schmal) 10f else NAMENSSPALTE, rechts = if (schmal) 40f else 50f, bahn = bahn,
            balkenMitte = mitten, bahnOben = bahnen, koepfe = koepfe, hoehe = y + unten)
    }

    /** Schrittweiten der Achse in Monaten. */
    private val SCHRITTE = listOf(1, 3, 6, 12, 24, 60, 120, 240, 600, 1200, 2400, 6000, 12000)

    /**
     * Marken der Zeitachse zwischen [von] und [bis]: hoechstens etwa [anzahl], auf runden Jahren (1, 2, 5, 10 …) oder, weit
     * hineingezoomt, auf Monaten. Gramps Web ueberlaesst das der Zeitskala von d3 (LifespanChart.js:513-519); die Schritte
     * hier sind eigene, mit derselben Zielzahl (eine Marke je 90 Bildpunkte).
     */
    fun achse(von: Double, bis: Double, anzahl: Int): List<Achsmarke> {
        if (!(bis > von)) return emptyList()
        val monate = (bis - von) / 30.436875
        val schritt = SCHRITTE.firstOrNull { monate / it <= maxOf(1, anzahl) } ?: SCHRITTE.last()
        val start = datum(Math.floor(von).toLong())
        // Erste Marke: der Monatsanfang auf einem Vielfachen des Schritts, gezaehlt ab dem Jahr 0
        var index = Math.floorDiv(start.year * 12L + (start.monthValue - 1), schritt.toLong()) * schritt
        val aus = mutableListOf<Achsmarke>()
        while (aus.size < 500) {
            val jahr = Math.floorDiv(index, 12L).toInt()
            val monat = Math.floorMod(index, 12L).toInt() + 1
            val tag = tageszahl(LocalDate.of(jahr, monat, 1)).toDouble()
            if (tag > bis) break
            if (tag >= von) aus += Achsmarke(tag, jahr, if (schritt >= 12 || monat == 1) 0 else monat)
            index += schritt
        }
        return aus
    }

    /**
     * Zoom [k] (1..40) um den Bildpunkt [um] (gemessen ab dem linken Rand der Zeichenflaeche der Breite [breite]) und
     * Verschieben um [schub]: liefert den neuen Zoom und den neuen Versatz. Der Versatz bleibt so begrenzt, dass die
     * Zeitachse die Flaeche immer fuellt (LifespanChart.js:907-916 `translateExtent`).
     */
    fun zoomen(k: Float, versatz: Float, faktor: Float, um: Float, schub: Float, breite: Float): Pair<Float, Float> {
        val neu = (k * faktor).coerceIn(1f, ZOOM_GROESST)
        val v = um - (um - versatz) * (neu / k) + schub
        return neu to v.coerceIn(-(neu - 1) * breite, 0f)
    }
}
