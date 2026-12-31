package de.bgghome.gwand.daten

import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.webtrees.nativ.api.DescendantNode
import de.bgghome.webtrees.nativ.api.Pedigree
import de.bgghome.webtrees.nativ.api.Person
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Faecherdiagramm: Anordnung, Farbschemata und Treffer als reine Rechnung (siehe FaecherTest). Uebernommen aus Gramps Web
 * v26.12.1: charts/layout/fanLayout.js (Winkel, Ringe, 2-Wege-Faecher) und charts/FanChart.js (Farbschemata, Legenden).
 */

/** Wie ein Farbschema Werte in Farben uebersetzt (FanChart.js, `type` in `fanColorModes`). */
enum class Farbart { Achtel, Anzahl, Mehrfach, Zahl, Kategorie }

/**
 * Wonach die Felder gefaerbt werden; Reihenfolge wie im Menue von Gramps Web (views/treeChartDefinitions.js:138-147),
 * davor die Vorgabe ohne Auswahl. [brauchtDaten]: liest Felder, die nur mit `farbdaten` abgefragt werden.
 */
enum class FaecherFarbe(val art: Farbart, val brauchtDaten: Boolean = true) {
    Standard(Farbart.Achtel, brauchtDaten = false),
    Ereignisse(Farbart.Anzahl),
    Notizen(Farbart.Anzahl),
    Geburtsjahr(Farbart.Zahl),
    Sterbejahr(Farbart.Zahl),
    Alter(Farbart.Zahl),
    Nachname(Farbart.Kategorie),
    Religion(Farbart.Kategorie),
    /** Wie oft dieselbe Person im Diagramm steht (Ahnenschwund), in Gramps Web `nPaths` "Ancestor frequency". */
    Haeufigkeit(Farbart.Mehrfach, brauchtDaten = false),
}

/**
 * Die Werte einer Person fuer die Farbschemata (FanChart.js:23-88). Null oder 0 heisst "ohne Wert": so gilt auch alles,
 * was der Server nicht geliefert hat.
 */
data class FaecherWerte(
    val ereignisse: Int = 0,
    val notizen: Int = 0,
    val geburtsjahr: Int? = null,
    val sterbejahr: Int? = null,
    /** Alter in Jahren, nur aus genauen Daten (kein "um", "vor", "zwischen", nicht geschaetzt). */
    val alter: Double? = null,
    val nachname: String? = null,
    val religion: String? = null,
) {
    fun zahl(farbe: FaecherFarbe): Double? = when (farbe) {
        FaecherFarbe.Geburtsjahr -> geburtsjahr?.toDouble()
        FaecherFarbe.Sterbejahr -> sterbejahr?.toDouble()
        FaecherFarbe.Alter -> alter
        else -> null
    }

    fun anzahl(farbe: FaecherFarbe): Int = when (farbe) {
        FaecherFarbe.Ereignisse -> ereignisse
        FaecherFarbe.Notizen -> notizen
        else -> 0
    }

    fun kategorie(farbe: FaecherFarbe): String? = when (farbe) {
        FaecherFarbe.Nachname -> nachname
        FaecherFarbe.Religion -> religion
        else -> null
    }

    companion object {
        /**
         * Liest die Werte aus einer Person, wie sie mit `extend=event_ref_list` und den Feldern
         * [de.bgghome.gwand.api.GwClient.FARB_FELDER] kommt. Fehlt etwas oder hat es eine unerwartete Form, bleibt der Wert leer.
         */
        fun aus(p: GrampsPerson): FaecherWerte {
            val ereignisse = p.extended?.events.orEmpty()
            val geburt = (ereignisse.getOrNull(p.geburtIndex) as? JsonObject)?.get("date") as? JsonObject
            val tod = (ereignisse.getOrNull(p.todIndex) as? JsonObject)?.get("date") as? JsonObject
            val von = genauerTag(geburt)
            val bis = genauerTag(tod)
            return FaecherWerte(
                ereignisse = p.ereignisse.size,
                notizen = p.notizen.size,
                geburtsjahr = jahr(geburt),
                sterbejahr = jahr(tod),
                alter = if (von != null && bis != null) (bis - von) / 365.25 else null,
                nachname = nachname(p),
                // Beschreibung des ersten Ereignisses der Art "Religion" (FanChart.js:82-87)
                religion = ereignisse.firstOrNull { (it as? JsonObject)?.text("type") == "Religion" }
                    ?.let { (it as JsonObject).text("description") }?.trim()?.ifEmpty { null },
            )
        }

        private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
        private fun JsonObject.zahl(name: String): Double? = (get(name) as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

        /** `date.year`, 0 gilt als kein Jahr (FanChart.js:36-47). */
        private fun jahr(datum: JsonObject?): Int? = datum?.zahl("year")?.toInt()?.takeIf { it != 0 }

        /** Sortierwert (Tageszahl) eines genauen Datums: `modifier` 0 und `quality` nicht 1 = geschaetzt (FanChart.js:48-67). */
        private fun genauerTag(datum: JsonObject?): Double? {
            if (datum == null || datum.zahl("modifier") != 0.0 || datum.zahl("quality") == 1.0) return null
            return datum.zahl("sortval")?.takeIf { it != 0.0 }
        }

        /** Nachname des Geburtsnamens, sonst des Hauptnamens, mit Vorsatz ("von") (FanChart.js:68-81). */
        private fun nachname(p: GrampsPerson): String? {
            val haupt = p.hauptname as? JsonObject
            val namen = listOfNotNull(haupt) + (p.weitereNamen as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            val name = namen.firstOrNull { it.text("type") == "Birth Name" } ?: haupt
            val erster = ((name?.get("surname_list") as? JsonArray)?.firstOrNull() as? JsonObject) ?: return null
            return "${erster.text("prefix").orEmpty()} ${erster.text("surname").orEmpty()}".trim().ifEmpty { null }
        }
    }
}

/**
 * Ein Feld des Faechers. Winkel [x0] bis [x1] im Bogenmass, im Uhrzeigersinn von links gezaehlt (vor der Drehung des
 * Diagramms), Radien [y0] bis [y1] in Diagrammeinheiten (fanLayout.js:154-165).
 *
 * @param schluessel eindeutig: Vorfahren "p", "pf", "pm", "pff" … (f = Vater, m = Mutter), Partner "d0", Kinder "d0c0" …
 * @param person null beim unbekannten Partner ([unbekannt])
 * @param radial der Name laeuft entlang des Radius statt quer dazu
 */
data class FaecherFeld(
    val schluessel: String,
    val person: Person?,
    val generation: Int,
    val x0: Double,
    val x1: Double,
    val y0: Double,
    val y1: Double,
    val nachkomme: Boolean = false,
    val radial: Boolean = false,
    val unbekannt: Boolean = false,
)

/** Umriss in Diagrammeinheiten, Mittelpunkt des Faechers bei 0/0, y nach unten. */
data class FaecherRahmen(val xMin: Double, val yMin: Double, val xMax: Double, val yMax: Double) {
    val breite: Double get() = xMax - xMin
    val hoehe: Double get() = yMax - yMin
}

/**
 * Der angeordnete Faecher: zuerst die Vorfahren nach Generation, dann Partner und Kinder (nur 2-Wege-Faecher).
 *
 * @param oeffnung Winkel, den die Vorfahren fuellen
 * @param drehung um diesen Winkel ist das Diagramm gegen den Uhrzeigersinn gedreht
 * @param ringe Zahl der Vorfahren-Generationen einschliesslich der Mittelperson (auch leere Ringe innerhalb)
 * @param radialAb ab dieser Generation laufen die Namen der Vorfahren entlang des Radius, die Ringe sind doppelt breit
 * @param familien Zahl der Partnerfamilien der Mittelperson, [familie] die gezeigte
 * @param kinder alle Kinder der gezeigten Familie; im Diagramm stehen hoechstens [FaecherLayout.KINDER_PLAETZE]
 */
data class FaecherPlan(
    val felder: List<FaecherFeld>,
    val oeffnung: Double,
    val drehung: Double,
    val ringe: Int,
    val radialAb: Int,
    val rahmen: FaecherRahmen,
    val familien: Int = 0,
    val familie: Int = 0,
    val kinder: List<Person> = emptyList(),
) {
    val mehrKinder: Boolean get() = kinder.size > FaecherLayout.KINDER_PLAETZE

    /** Bildschirmwinkel (0 = rechts, im Uhrzeigersinn) zu einem Diagrammwinkel (fanLayout.js:75-77). */
    fun winkel(x: Double): Double = x - PI - drehung

    /** Innenradius des Vorfahren-Rings [generation] (fanLayout.js:47-50). */
    fun ring(generation: Int): Double = FaecherLayout.ringAnfang(generation, radialAb)

    /** Winkel des Vorfahren-Feldes mit der Kekule-Nummer [n] (fanLayout.js:31-45). */
    fun ahnenWinkel(n: Int): Pair<Double, Double> = FaecherLayout.ahnenWinkel(n, oeffnung)

    /** Das Feld am Punkt [x]/[y] (Diagrammeinheiten um den Mittelpunkt), null neben dem Faecher. */
    fun feldBei(x: Double, y: Double): FaecherFeld? {
        val r = hypot(x, y)
        felder.firstOrNull { it.generation == 0 }?.let { if (r <= it.y1) return it }
        var w = (atan2(y, x) + PI + drehung) % (2 * PI)
        if (w < 0) w += 2 * PI
        return felder.firstOrNull { it.generation > 0 && r >= it.y0 && r < it.y1 && w >= it.x0 && w < it.x1 }
    }
}

object FaecherLayout {
    /** Breite des Rings einer Generation (fanLayout.js:5-7). */
    const val RING = 60.0
    /** Plaetze fuer Kinder im 2-Wege-Faecher (fanLayout.js:87). */
    const val KINDER_PLAETZE = 5
    /** Ab dieser Generation stehen die Namen der Vorfahren entlang des Radius (2-Wege-Faecher: fanLayout.js:230). */
    const val RADIAL_AB = 3

    /** Innenradius eines Rings; Ringe ab [radialAb] sind doppelt so breit (fanLayout.js:47-50). */
    fun ringAnfang(generation: Int, radialAb: Int): Double = (generation + maxOf(0, generation - radialAb)) * RING

    /** Jeder Elternteil bekommt die Haelfte des Bogens seines Kindes, der Vater die erste (fanLayout.js:31-45). */
    fun ahnenWinkel(n: Int, oeffnung: Double): Pair<Double, Double> {
        val g = BaumBau.generation(n)
        if (g == 0) return 0.0 to 2 * PI
        val teil = oeffnung / (1 shl g)
        val i = n - (1 shl g)
        return i * teil to (i + 1) * teil
    }

    /** Schluessel wie in Gramps Web: "p" fuer die Mittelperson, je Generation "f" oder "m" angehaengt. */
    fun schluessel(n: Int): String = "p" + n.toString(2).drop(1).map { if (it == '0') 'f' else 'm' }.joinToString("")

    /**
     * @param tafel Vorfahren mit Kekule-Nummern
     * @param nachkommen die Mittelperson mit ihren Familien; nur fuer [zweiWege] gelesen
     * @param zweiWege Vorfahren oben auf 216 Grad, darunter auf 100 Grad der Partner (Ring 1) und bis zu fuenf Kinder
     *   (Ring 2, doppelt breit) der Familie [familie] (fanLayout.js:90-141, 214-232). Sonst der Halbkreis der Vorfahren
     *   (Gramps Web zeichnet hier einen Vollkreis, fanLayout.js:167-169; der Halbkreis ist die Form dieser App).
     */
    fun bauen(tafel: Pedigree, nachkommen: DescendantNode? = null, zweiWege: Boolean = false, familie: Int = 0): FaecherPlan {
        val oeffnung = if (zweiWege) 1.2 * PI else PI
        val drehung = (oeffnung - PI) / 2
        val felder = mutableListOf<FaecherFeld>()
        for (a in tafel.ancestors.sortedBy { it.n }) {
            val g = BaumBau.generation(a.n)
            val (x0, x1) = ahnenWinkel(a.n, oeffnung)
            felder += FaecherFeld(schluessel(a.n), a.person, g, x0, x1, ringAnfang(g, RADIAL_AB), ringAnfang(g + 1, RADIAL_AB), radial = g >= RADIAL_AB)
        }
        val ringe = maxOf(2, (felder.maxOfOrNull { it.generation } ?: 0) + 1)
        val familien = if (zweiWege) nachkommen?.families.orEmpty() else emptyList()
        val gezeigt = familien.getOrNull(minOf(familie, familien.size - 1))
        if (gezeigt != null) {
            // Der Sektor unten: Mitte bei 3π/2 vor der Drehung, 100 Grad breit; Plaetze von links nach rechts
            val mitte = 1.5 * PI + drehung
            val spanne = 100.0 / 180.0 * PI
            fun winkel(p0: Int, p1: Int) = (mitte + spanne / 2 - p1.toDouble() / KINDER_PLAETZE * spanne) to (mitte + spanne / 2 - p0.toDouble() / KINDER_PLAETZE * spanne)
            // Der Partner ist Generation 1, der Ring der Kinder doppelt so breit
            fun ring(g: Int) = ringAnfang(g, 2)
            val (p0, p1) = winkel(0, KINDER_PLAETZE)
            felder += FaecherFeld("d0", gezeigt.spouse, 1, p0, p1, ring(1), ring(2), nachkomme = true, unbekannt = gezeigt.spouse == null)
            gezeigt.children.take(KINDER_PLAETZE).forEachIndexed { j, kind ->
                val (k0, k1) = winkel(j, j + 1)
                felder += FaecherFeld("d0c$j", kind.person, 2, k0, k1, ring(2), ring(3), nachkomme = true, radial = true)
            }
        }
        return FaecherPlan(
            felder = felder, oeffnung = oeffnung, drehung = drehung, ringe = ringe, radialAb = RADIAL_AB,
            rahmen = rahmen(felder, oeffnung, drehung, ringe),
            familien = familien.size, familie = if (gezeigt == null) 0 else minOf(familie, familien.size - 1),
            kinder = gezeigt?.children.orEmpty().map { it.person },
        )
    }

    /** Umriss aller Ringe (auch der leeren Felder innerhalb von [ringe]) und der Scheibe in der Mitte. */
    private fun rahmen(felder: List<FaecherFeld>, oeffnung: Double, drehung: Double, ringe: Int): FaecherRahmen {
        var xMin = -RING; var yMin = -RING; var xMax = RING; var yMax = RING
        fun bogen(x0: Double, x1: Double, r: Double) {
            val schritte = 24
            for (i in 0..schritte) {
                val w = x0 + (x1 - x0) * i / schritte - PI - drehung
                val x = r * cos(w); val y = r * sin(w)
                xMin = minOf(xMin, x); xMax = maxOf(xMax, x); yMin = minOf(yMin, y); yMax = maxOf(yMax, y)
            }
        }
        bogen(0.0, oeffnung, ringAnfang(ringe, RADIAL_AB))
        felder.filter { it.nachkomme }.forEach { bogen(it.x0, it.x1, it.y1) }
        return FaecherRahmen(xMin, yMin, xMax, yMax)
    }
}

/** Fuellung eines Feldes: eine feste Farbe (0xRRGGBB), "ohne Wert" oder die Farbe der Mittelperson (palette.js:20-21). */
sealed interface Fuellung {
    data class Farbe(val rgb: Int) : Fuellung
    data object OhneWert : Fuellung
    data object Mitte : Fuellung
}

sealed interface FaecherLegende {
    data object Keine : FaecherLegende
    /** Einzelne Farbfelder mit Beschriftung; [sonstige]: am Ende folgt "Sonstige" in [FaecherFarben.SONSTIGE]. */
    data class Stufen(val eintraege: List<Pair<String, Fuellung>>, val sonstige: Boolean = false) : FaecherLegende
    /** Farbverlauf von [von] bis [bis] ueber [FaecherFarben.warm]. */
    data class Balken(val von: Double, val bis: Double) : FaecherLegende
}

/** Farben aller Felder eines Plans: [fuellung] je Schluessel des Feldes, [deckkraft] der Fuellung. */
data class FaecherSchema(val fuellung: Map<String, Fuellung>, val deckkraft: Float, val legende: FaecherLegende, val legendeDeckkraft: Float = 0.5f)

object FaecherFarben {
    /** d3 `schemePaired` (d3-scale-chromatic, categorical/Paired.js). */
    val PAARE = listOf(0xa6cee3, 0x1f78b4, 0xb2df8a, 0x33a02c, 0xfb9a99, 0xe31a1c, 0xfdbf6f, 0xff7f00, 0xcab2d6, 0x6a3d9a, 0xffff99, 0xb15928)
    /** d3 `schemeYlOrRd[9]` (d3-scale-chromatic, sequential-multi/YlOrRd.js). */
    val GELB_ROT = listOf(0xffffcc, 0xffeda0, 0xfed976, 0xfeb24c, 0xfd8d3c, 0xfc4e2a, 0xe31a1c, 0xbd0026, 0x800026)
    /** Farben der Kategorien in fester Reihenfolge (charts/palette.js:28-37), danach [SONSTIGE] (palette.js:40). */
    val KATEGORIEN = listOf(0x2a78d6, 0xeb6834, 0x1baf7a, 0xeda100, 0xe87ba4, 0x008300, 0x6250d6, 0xe34948)
    const val SONSTIGE = 0x999999

    /** Farbe einer Anzahl ab 1; 8 und mehr teilen sich die letzte (FanChart.js:95). */
    fun anzahlFarbe(anzahl: Int): Int = GELB_ROT[if (anzahl > 8) 8 else anzahl]

    /**
     * d3 `interpolateWarm` fuer t von 0 bis 1: Cubehelix von (-100°, 0,75, 0,35) nach (80°, 1,5, 0,8), geradlinig in Farbton,
     * Saettigung und Helligkeit (d3-scale-chromatic sequential-multi/rainbow.js, d3-interpolate cubehelix.js `cubehelixLong`,
     * Umrechnung nach RGB aus d3-color cubehelix.js).
     */
    fun warm(t: Double): Int {
        val u = t.coerceIn(0.0, 1.0)
        val h = (-100.0 + 180.0 * u + 120.0) * PI / 180.0
        val s = 0.75 + 0.75 * u
        val l = 0.35 + 0.45 * u
        val a = s * l * (1 - l)
        val c = cos(h); val si = sin(h)
        fun kanal(v: Double) = (255 * v).roundToInt().coerceIn(0, 255)
        val r = kanal(l + a * (-0.14861 * c + 1.78277 * si))
        val g = kanal(l + a * (-0.29227 * c - 0.90649 * si))
        val b = kanal(l + a * (1.97294 * c))
        return (r shl 16) or (g shl 8) or b
    }

    /** Legende der Anzahlen 0 bis "≥ 8"; 0 hat die Farbe "ohne Wert" (FanChart.js:116-129). */
    private val anzahlLegende = FaecherLegende.Stufen(
        (0..7).map { "$it" to (if (it == 0) Fuellung.OhneWert else Fuellung.Farbe(GELB_ROT[it])) } + ("≥ 8" to Fuellung.Farbe(GELB_ROT[8])),
    )

    /**
     * Farben der Felder von [plan] nach [farbe] (FanChart.js:131-229, `colorScheme`).
     *
     * @param werte Werte je Handle; wer fehlt, gilt als "ohne Wert"
     */
    fun schema(plan: FaecherPlan, farbe: FaecherFarbe, werte: Map<String, FaecherWerte>): FaecherSchema {
        val felder = plan.felder
        fun wert(f: FaecherFeld): FaecherWerte? = f.person?.let { werte[it.xref] }
        return when (farbe.art) {
            Farbart.Zahl -> {
                val zahlen = felder.mapNotNull { wert(it)?.zahl(farbe) }
                val min = zahlen.minOrNull(); val max = zahlen.maxOrNull()
                FaecherSchema(
                    felder.associate { f ->
                        val x = wert(f)?.zahl(farbe)
                        f.schluessel to if (x == null || min == null || max == null) Fuellung.OhneWert
                        else Fuellung.Farbe(warm(if (max == min) 0.5 else (x - min) / (max - min)))
                    },
                    0.5f, if (min != null && max != null) FaecherLegende.Balken(min, max) else FaecherLegende.Keine,
                )
            }
            Farbart.Anzahl -> FaecherSchema(
                felder.associate { f ->
                    val n = wert(f)?.anzahl(farbe) ?: 0
                    f.schluessel to if (n > 0) Fuellung.Farbe(anzahlFarbe(n)) else Fuellung.OhneWert
                },
                0.5f, anzahlLegende,
            )
            Farbart.Mehrfach -> {
                // Wie oft dieselbe Person im Diagramm steht; die Mittelperson bleibt ohne Wert (FanChart.js:170-187)
                val oft = felder.mapNotNull { it.person?.xref }.groupingBy { it }.eachCount()
                FaecherSchema(
                    felder.associate { f ->
                        val n = f.person?.let { oft[it.xref] } ?: 0
                        f.schluessel to if (f.generation == 0 || n == 0) Fuellung.OhneWert else Fuellung.Farbe(anzahlFarbe(n))
                    },
                    0.5f, anzahlLegende,
                )
            }
            Farbart.Kategorie -> {
                // Kategorien vom groessten zum kleinsten Anteil am Diagramm: Summe der Winkel ihrer Felder (FanChart.js:97-114)
                val anteile = LinkedHashMap<String, Double>()
                for (f in felder) wert(f)?.kategorie(farbe)?.let { anteile[it] = (anteile[it] ?: 0.0) + f.x1 - f.x0 }
                val reihe = anteile.entries.sortedByDescending { it.value }.map { it.key }
                val stelle = reihe.withIndex().associate { it.value to it.index }
                FaecherSchema(
                    felder.associate { f ->
                        val i = wert(f)?.kategorie(farbe)?.let { stelle[it] }
                        f.schluessel to when {
                            i == null -> Fuellung.OhneWert
                            i >= KATEGORIEN.size -> Fuellung.Farbe(SONSTIGE)
                            else -> Fuellung.Farbe(KATEGORIEN[i])
                        }
                    },
                    0.3f,
                    FaecherLegende.Stufen(reihe.take(KATEGORIEN.size).mapIndexed { i, k -> k to Fuellung.Farbe(KATEGORIEN[i]) }, sonstige = reihe.size > KATEGORIEN.size),
                    legendeDeckkraft = 0.4f,
                )
            }
            // Jedes Achtel der Vorfahren hat seine Farbe; Mittelperson, Partner und Kinder die der Mitte (FanChart.js:218-229)
            Farbart.Achtel -> FaecherSchema(
                felder.associate { f ->
                    f.schluessel to if (f.generation == 0 || f.nachkomme) Fuellung.Mitte
                    else Fuellung.Farbe(PAARE[floor(f.x0 / plan.oeffnung * 8).toInt().coerceIn(0, 8)])
                },
                0.2f, FaecherLegende.Keine,
            )
        }
    }

    /** Beschriftung der Enden des Farbbalkens: Jahre ohne Nachkommastellen, das Alter ebenso gerundet. */
    fun balkenText(wert: Double): String = wert.roundToInt().toString()
}
