package de.bgghome.gwand

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import de.bgghome.gwand.api.Familie
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.api.Kindverweis
import de.bgghome.gwand.api.PersonErweitert
import de.bgghome.gwand.daten.Beziehung
import de.bgghome.gwand.daten.Beziehungsmasse
import de.bgghome.gwand.ui.BeziehungFlaeche
import de.bgghome.gwand.ui.Verbindungswahl
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.webtrees.nativ.ui.tree.TreeLayout
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Das Beziehungsdiagramm laesst sich zeichnen: Handy hoch und Tablet quer, mit Mehrfachehe, Adoptivkind und Verbindungs-Chip. */
class BeziehungBildTest {
    private val familien = listOf(
        fam("FV", "opaV", "omaV", "vater", "onkel"), fam("FM", "opaM", "omaM", "mutter"),
        fam("F", "vater", "mutter", "ich", "schwester", "bruder", adoptiert = "bruder"), fam("F2", "vater", "zweite", "halb"),
        fam("FO", "onkel", "tante", "cousine"), fam("FI", "ich", "partnerin", "tochter", "sohn"), fam("F3", "vater", "dritte"),
    )
    private fun fam(h: String, v: String?, m: String?, vararg k: String, adoptiert: String? = null) =
        Familie(handle = h, vater = v, mutter = m, kinder = k.map { Kindverweis(ref = it, frel = if (it == adoptiert) "Adopted" else "Birth", mrel = if (it == adoptiert) "Adopted" else "Birth") })

    private val namen = (familien.flatMap { listOfNotNull(it.vater, it.mutter) + it.kinder.map { k -> k.ref } }).distinct()
    private val weiblich = setOf("omaV", "omaM", "mutter", "zweite", "dritte", "tante", "cousine", "schwester", "partnerin", "tochter")

    private fun bild(name: String, breite: Int, hoehe: Int, dichte: Float, kompakt: Boolean) {
        val roh = namen.map { h ->
            val eltern = familien.filter { f -> f.kinder.any { it.ref == h } }
            GrampsPerson(handle = h, extended = PersonErweitert(elternfamilie = eltern.firstOrNull(), elternfamilien = eltern, families = familien.filter { it.vater == h || it.mutter == h }))
        }
        val plan = Beziehung.bauen(roh, "ich", Beziehungsmasse(TreeLayout.BOX_W.toDouble(), TreeLayout.BOX_H.toDouble()))
        val personen = namen.withIndex().associate { (i, h) ->
            h to Person(xref = h, name = h.replaceFirstChar { it.uppercase() } + " Falkenrath-Oltmanns", sex = if (h in weiblich) "F" else "M", lifespanServer = "${1900 + 7 * i}–${1970 + 5 * i}")
        }
        ImageComposeScene(breite, hoehe, Density(dichte)) {
            MaterialTheme { Surface { Box {
                BeziehungFlaeche(plan, personen, hervor = setOf("ich", "cousine"), gewaehlt = "mutter", vollbild = false, kompakt = kompakt, onPerson = {}, onMitte = {}, onVollbild = {})
                Verbindungswahl(personen["cousine"], nurBlut = true, blutFilter = true, onSuchen = {}, onEntfernen = {}, onNurBlut = {})
            } } }
        }.use { szene ->
            val daten = szene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            System.getProperty("gwand.bilder")?.let { File(it).apply { mkdirs() }.resolve("$name.png").writeBytes(daten) }
            // Ein leeres Bild (eine Farbe) liesse sich viel kleiner packen
            assertTrue(daten.size > 20_000, "$name: Bild ist leer (${daten.size} Bytes)")
        }
    }

    /**
     * Ein sehr breites Diagramm (600 Kinder in einer Ebene, bei Dichte 3 ueber 370000 Bildpunkte): mehr, als Compose als
     * Groesse einer Flaeche angeben kann. Es muss sich trotzdem zeichnen lassen.
     */
    @Test
    fun sehrBreit() {
        val kinder = (1..600).map { "k$it" }
        val f = fam("F", "vater", "mutter", *kinder.toTypedArray())
        val roh = (listOf("vater", "mutter") + kinder).map { h ->
            GrampsPerson(handle = h, extended = PersonErweitert(elternfamilie = f.takeIf { h in kinder }, elternfamilien = listOfNotNull(f.takeIf { h in kinder }),
                families = listOfNotNull(f.takeIf { h !in kinder })))
        }
        val plan = Beziehung.bauen(roh, "vater", Beziehungsmasse(TreeLayout.BOX_W.toDouble(), TreeLayout.BOX_H.toDouble()))
        assertTrue(plan.breite * 3 > 262143, "Das Diagramm ist nicht breit genug fuer die Pruefung: ${plan.breite}")
        val personen = roh.associate { it.handle to Person(xref = it.handle, name = it.handle, sex = "M", lifespanServer = "1900–1970") }
        ImageComposeScene(1080, 1900, Density(3f)) {
            MaterialTheme { Surface { BeziehungFlaeche(plan, personen, hervor = setOf("vater"), gewaehlt = null, vollbild = false, kompakt = true, onPerson = {}, onMitte = {}, onVollbild = {}) } }
        }.use { szene ->
            val daten = szene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            System.getProperty("gwand.bilder")?.let { File(it).apply { mkdirs() }.resolve("beziehung-breit.png").writeBytes(daten) }
            assertTrue(daten.size > 5_000, "Bild ist leer (${daten.size} Bytes)")
        }
    }

    @Test fun handyHoch() = bild("beziehung-handy", 1080, 1900, 2.75f, kompakt = true)
    @Test fun tabletQuer() = bild("beziehung-tablet", 1600, 1000, 1.5f, kompakt = false)
}
