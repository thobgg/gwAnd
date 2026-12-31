package de.bgghome.gwand.daten

/**
 * Darstellung des Baums. Sanduhr, Vorfahren und Nachkommen zeichnet dieselbe Baumansicht (in Gramps Web eine Komponente fuer
 * `ancestor`, `descendant` und `hourglass`, views/treeChartDefinitions.js:309-402), der Faecher hat seine eigene, die
 * Lebensspannen ebenso (dort `lifespan`, views/treeChartDefinitions.js:496-519) und das Beziehungsdiagramm (dort
 * `relationship`, views/treeChartDefinitions.js:404-447).
 */
enum class BaumArt { Sanduhr, Vorfahren, Nachkommen, Faecher, Lebensspannen, Beziehung }

/**
 * Was eine Diagrammart vom Server braucht.
 *
 * @param ahnen Generationen ueber der Mittelperson; 0 = keine Abfrage, nur die Mittelperson
 * @param nachkommen Generationen unter der Mittelperson (0 = nur die Partner, wie bisher in der Sanduhr)
 * @param familien false: unter der Mittelperson steht nichts, auch kein Partner
 * @param geschwister Geschwister und Cousins der Vorfahren (nur Sanduhr)
 * @param farbdaten Ereignisse, Notizen und Namen fuer die Farbschemata des Faechers
 * @param spannen Lebensspannen: eigene Abfrage (Vorfahren und Kinder mit Ereignissen), kein Baum
 * @param beziehung Beziehungsdiagramm: eigene Abfrage (Trennungsgrad oder Verbindung zweier Personen), kein Baum
 */
data class Baumbedarf(val ahnen: Int, val nachkommen: Int, val familien: Boolean, val geschwister: Boolean, val farbdaten: Boolean = false,
                      val spannen: Boolean = false, val beziehung: Boolean = false) {
    companion object {
        /** Kleinste Zahl der Nachkommen-Generationen im Nachkommenbaum (Gramps Web: `min: 1`, treeChartDefinitions.js:129-136). */
        const val NACHKOMMEN_MIN = 1

        /**
         * @param ahnen gewaehlte Vorfahren-Generationen, [nachkommen] gewaehlte Nachkommen-Generationen
         * @param zweiWege Faecher mit Partner und Kindern unten (dafuer holt Gramps Web die Kinder, treeChartDefinitions.js:469-476)
         * @param spannenAhnen Vorfahren-Generationen der Lebensspannen: eine eigene Einstellung wie in Gramps Web (`lifespanChartAnc`)
         */
        fun fuer(art: BaumArt, ahnen: Int, nachkommen: Int, geschwister: Boolean, zweiWege: Boolean = false, farbe: FaecherFarbe = FaecherFarbe.Standard,
                 spannenAhnen: Int = Lebensspannen.GENERATIONEN_VORGABE): Baumbedarf =
            when (art) {
                BaumArt.Sanduhr -> Baumbedarf(ahnen, nachkommen, familien = true, geschwister = geschwister)
                BaumArt.Vorfahren -> Baumbedarf(ahnen, 0, familien = false, geschwister = false)
                BaumArt.Nachkommen -> Baumbedarf(0, maxOf(NACHKOMMEN_MIN, nachkommen), familien = true, geschwister = false)
                BaumArt.Faecher -> Baumbedarf(ahnen, if (zweiWege) 1 else 0, familien = zweiWege, geschwister = false, farbdaten = farbe.brauchtDaten)
                BaumArt.Lebensspannen -> Baumbedarf(spannenAhnen, 1, familien = false, geschwister = false, spannen = true)
                BaumArt.Beziehung -> Baumbedarf(0, 0, familien = false, geschwister = false, beziehung = true)
            }
    }
}
