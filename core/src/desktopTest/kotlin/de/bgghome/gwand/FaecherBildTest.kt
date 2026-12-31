package de.bgghome.gwand

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import de.bgghome.gwand.daten.FaecherFarbe
import de.bgghome.gwand.daten.FaecherFarben
import de.bgghome.gwand.daten.FaecherLayout
import de.bgghome.gwand.daten.FaecherWerte
import de.bgghome.gwand.ui.FaecherFlaeche
import de.bgghome.webtrees.nativ.api.Ancestor
import de.bgghome.webtrees.nativ.api.DescendantFamily
import de.bgghome.webtrees.nativ.api.DescendantNode
import de.bgghome.webtrees.nativ.api.Pedigree
import de.bgghome.webtrees.nativ.api.Person
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Der Faecher laesst sich zeichnen: Handy hoch (schmal) und Tablet quer, einfach und als 2-Wege-Faecher, mit Farbschema und Legende. */
class FaecherBildTest {
    private val namen = listOf("Falkenrath", "Brinkmann", "Oltmanns", "von Hagen", "Meyer", "Schulte-Derne", "Lüders", "Thomsen", "Achterberg")
    private fun p(n: Int) = Person(xref = "h$n", name = "Vorname$n ${namen[n % namen.size]}", given = "Vorname$n", surname = namen[n % namen.size],
        sex = if (n == 1 || n % 2 == 0) "M" else "F", lifespanServer = "${1990 - 30 * (31 - Integer.numberOfLeadingZeros(n))}–")
    // Sechs Generationen, in den aeusseren fehlt ein Ast
    private val tafel = Pedigree(root = "h1", ancestors = (1..127).filter { it < 64 || it % 8 != 3 }.filter { it !in 40..47 }.map { Ancestor(n = it, person = p(it)) })
    private val unten = DescendantNode(p(1), families = listOf(
        DescendantFamily("f1", spouse = p(200), children = (201..207).map { DescendantNode(p(it)) }),
        DescendantFamily("f2", spouse = null),
    ))

    private fun bild(name: String, breite: Int, hoehe: Int, dichte: Float, zweiWege: Boolean, farbe: FaecherFarbe, kompakt: Boolean) {
        val plan = FaecherLayout.bauen(tafel, unten, zweiWege)
        val werte = plan.felder.mapNotNull { it.person }.associate { q ->
            val n = q.xref.drop(1).toInt()
            q.xref to FaecherWerte(ereignisse = n % 11, geburtsjahr = 1990 - 3 * n, nachname = q.surname)
        }
        val schema = FaecherFarben.schema(plan, farbe, werte)
        ImageComposeScene(breite, hoehe, Density(dichte)) {
            MaterialTheme { Surface { FaecherFlaeche(plan, schema, farbe, vollbild = false, kompakt = kompakt, onPerson = {}, onMitte = {}, onVollbild = {}, onFarbe = {}, onFamilie = {}) } }
        }.use { szene ->
            val daten = szene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            System.getProperty("gwand.bilder")?.let { File(it).apply { mkdirs() }.resolve("$name.png").writeBytes(daten) }
            // Ein leeres Bild (eine Farbe) liesse sich viel kleiner packen
            assertTrue(daten.size > 20_000, "$name: Bild ist leer (${daten.size} Bytes)")
        }
    }

    @Test fun handyHalbkreis() = bild("handy-halbkreis", 1080, 1900, 2.75f, zweiWege = false, farbe = FaecherFarbe.Standard, kompakt = true)
    @Test fun handyZweiWegeMitNachnamen() = bild("handy-zweiwege", 1080, 1900, 2.75f, zweiWege = true, farbe = FaecherFarbe.Nachname, kompakt = true)
    @Test fun tabletZweiWegeMitGeburtsjahr() = bild("tablet-zweiwege", 1600, 1000, 1.5f, zweiWege = true, farbe = FaecherFarbe.Geburtsjahr, kompakt = false)
    @Test fun tabletHalbkreisMitEreignissen() = bild("tablet-halbkreis", 1600, 1000, 1.5f, zweiWege = false, farbe = FaecherFarbe.Ereignisse, kompakt = false)
}
