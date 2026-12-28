package de.bgghome.gwand

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import de.bgghome.gwand.api.Formatangabe
import de.bgghome.gwand.api.Text
import de.bgghome.gwand.ui.GrampsVerweis
import de.bgghome.gwand.ui.Notizteil
import de.bgghome.gwand.ui.notizGliedern
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NotiztextTest {
    private fun gliedern(t: Text) = notizGliedern(t, Color.Blue) {}

    @Test
    fun fettInCodepunkten() {
        // "🙂" ist ein Codepunkt (wie in Python), aber zwei UTF-16-Einheiten
        val t = Text("🙂 Anna lebte", listOf(Formatangabe("bold", listOf(listOf(2, 6)))))
        val a = assertIs<Notizteil.Absatz>(gliedern(t).single()).text
        val fett = a.spanStyles.single { it.item.fontWeight == FontWeight.Bold }
        assertEquals("Anna", a.text.substring(fett.start, fett.end))
    }

    @Test
    fun personenLinkUndWebLink() {
        val t = Text("Siehe Anna und gramps-project.org", listOf(
            Formatangabe("link", listOf(listOf(6, 10)), JsonPrimitive("gramps://Person/handle/abc123")),
            Formatangabe("link", listOf(listOf(15, 33)), JsonPrimitive("https://gramps-project.org")),
        ))
        var getippt: GrampsVerweis? = null
        val a = assertIs<Notizteil.Absatz>(notizGliedern(t, Color.Blue) { getippt = it }.single()).text
        val links = a.getLinkAnnotations(0, a.length)
        assertEquals(2, links.size)
        val gramps = links.single { it.item is LinkAnnotation.Clickable }
        assertEquals("Anna", a.text.substring(gramps.start, gramps.end))
        (gramps.item as LinkAnnotation.Clickable).linkInteractionListener!!.onClick(gramps.item)
        assertEquals(GrampsVerweis("Person", "handle", "abc123"), getippt)
        assertEquals("https://gramps-project.org", (links.single { it.item is LinkAnnotation.Url }.item as LinkAnnotation.Url).url)
    }

    @Test
    fun bildImTextTeiltAbsaetze() {
        val t = Text("Vorher\n\uFFFC\nNachher", listOf(
            Formatangabe("link", listOf(listOf(7, 8)), JsonPrimitive("gramps://Media/handle/m1")),
        ))
        val teile = gliedern(t)
        assertEquals(3, teile.size)
        assertEquals("Vorher", (teile[0] as Notizteil.Absatz).text.text)
        assertEquals("m1", (teile[1] as Notizteil.Bild).medium)
        assertEquals("Nachher", (teile[2] as Notizteil.Absatz).text.text)
    }

    @Test
    fun bereicheAusserhalbWerdenAbgeschnitten() {
        val t = Text("kurz", listOf(Formatangabe("italic", listOf(listOf(2, 99))), Formatangabe("bold", listOf(listOf(5, 9)))))
        val a = assertIs<Notizteil.Absatz>(gliedern(t).single()).text
        assertEquals(1, a.spanStyles.size)
        assertEquals(2 to 4, a.spanStyles[0].start to a.spanStyles[0].end)
    }

    @Test
    fun antwortVonGrampsWebLesbar() {
        // Form wie /api/notes/ von Gramps Web 3.26 (am Testserver abgefragt)
        val json = """{"string":"Records\n","tags":[{"name":"fontface","ranges":[[0,7]],"value":"Monospace"},
            {"name":"fontsize","ranges":[[0,3]],"value":14},{"name":"bold","ranges":[[0,2]],"value":null}]}"""
        val t = Json { ignoreUnknownKeys = true }.decodeFromString(Text.serializer(), json)
        assertEquals(3, t.tags.size)
        val a = assertIs<Notizteil.Absatz>(gliedern(t).single()).text
        assertTrue(a.spanStyles.size == 3)
    }
}
