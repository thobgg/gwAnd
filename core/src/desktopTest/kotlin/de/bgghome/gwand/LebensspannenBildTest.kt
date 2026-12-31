package de.bgghome.gwand

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import de.bgghome.gwand.daten.Kindmarke
import de.bgghome.gwand.daten.Lebensbalken
import de.bgghome.gwand.daten.Lebensspannen
import de.bgghome.gwand.daten.Spannendiagramm
import de.bgghome.gwand.daten.Spannenkante
import de.bgghome.gwand.daten.Spannenzeile
import de.bgghome.gwand.daten.Verlauf
import de.bgghome.gwand.ui.SpannenFlaeche
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

/** Die Lebensspannen lassen sich zeichnen: Handy hoch (Name ueber dem Balken) und Tablet quer (Name in der linken Spalte). */
class LebensspannenBildTest {
    private fun tz(jahr: Int, monat: Int = 1, tag: Int = 1) = Lebensspannen.tageszahl(LocalDate.of(jahr, monat, tag)).toDouble()
    private val heute = tz(2026, 12, 31)
    private val namen = listOf("Falkenrath", "Brinkmann", "Oltmanns", "von Hagen", "Meyer", "Schulte-Derne-Wesselhöft", "Lüders", "Thomsen")

    /** Vier Generationen mit allen Arten von Balken: genau, "um", ohne Ende, ohne Geburt, ohne jedes Datum, lebend. */
    private fun diagramm(): Spannendiagramm {
        val zeilen = mutableListOf<Spannenzeile>()
        val kanten = mutableListOf<Spannenkante>()
        fun bauen(schluessel: String, generation: Int, geburtsjahr: Int) {
            if (generation < 3) {
                bauen(schluessel + "f", generation + 1, geburtsjahr - 31); bauen(schluessel + "m", generation + 1, geburtsjahr - 27)
                kanten += Spannenkante(schluessel + "f", schluessel); kanten += Spannenkante(schluessel + "m", schluessel)
            }
            val n = zeilen.size
            val geburt = tz(geburtsjahr, 1 + n % 12, 1 + n % 28)
            val lebt = geburtsjahr > 1940
            val tod = tz(geburtsjahr + 55 + n % 30, 6)
            val balken = when {
                n % 7 == 3 -> null
                lebt -> Lebensbalken(geburt, heute, emptyList())
                n % 5 == 1 -> Lebensbalken(geburt - 9131, tod, listOf(Verlauf(geburt - 9131, geburt + 9131, true)))
                n % 5 == 2 -> Lebensbalken(geburt, geburt + 18262, listOf(Verlauf(geburt, geburt + 18262, false)))
                n % 5 == 4 -> Lebensbalken(tod - 18262, tod, listOf(Verlauf(tod - 18262, tod, true)))
                else -> Lebensbalken(geburt, tod, emptyList())
            }
            zeilen += Spannenzeile(
                schluessel = schluessel, generation = generation, handle = "h$schluessel", name = "${namen[n % namen.size]}, Vorname$n",
                jahre = if (balken == null) "" else "$geburtsjahr–" + if (lebt) "" else "${geburtsjahr + 55 + n % 30}", geschlecht = if (schluessel.endsWith("m")) "F" else "M",
                privat = false, balken = balken, lebt = lebt, alter = if (balken == null || n % 5 == 2) null else 55 + n % 30, alterUngefaehr = n % 5 == 1, geburt = geburt,
                kinder = if (generation > 0) listOf(Kindmarke(geburt + 9800, 26, "Kind"), Kindmarke(geburt + 10300, 28, "Kind"), Kindmarke(geburt + 12500, 34, "Kind")) else emptyList(),
                heiraten = if (generation > 0) listOf(geburt + 8800) else emptyList(),
            )
        }
        bauen("p", 0, 1985)
        repeat(3) { i ->
            val geburt = tz(2012 + 3 * i, 4, 2)
            zeilen += Spannenzeile("pc$i", -1, "hpc$i", "Falkenrath, Kind$i", "${2012 + 3 * i}–", "F", false, Lebensbalken(geburt, heute, emptyList()), true, alter = 14 - 3 * i, geburt = geburt)
            kanten += Spannenkante("p", "pc$i")
        }
        val sortiert = zeilen.sortedWith(compareByDescending<Spannenzeile> { it.generation }.thenBy { it.schluessel })
        val von = sortiert.mapNotNull { it.balken?.start }.min()
        return Spannendiagramm("hp", sortiert, kanten, von - (heute - von) * 0.03, heute + (heute - von) * 0.03, heute)
    }

    private fun bild(name: String, breite: Int, hoehe: Int, dichte: Float) {
        val d = diagramm()
        ImageComposeScene(breite, hoehe, Density(dichte)) {
            MaterialTheme { Surface { SpannenFlaeche(d, vollbild = false, onPerson = {}, onVollbild = {}) } }
        }.use { szene ->
            val daten = szene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            System.getProperty("gwand.bilder")?.let { File(it).apply { mkdirs() }.resolve("$name.png").writeBytes(daten) }
            // Ein leeres Bild (eine Farbe) liesse sich viel kleiner packen
            assertTrue(daten.size > 20_000, "$name: Bild ist leer (${daten.size} Bytes)")
        }
    }

    @Test fun handyHoch() = bild("spannen-handy", 1080, 1900, 2.75f)
    @Test fun tabletQuer() = bild("spannen-tablet", 1600, 1000, 1.5f)
}
