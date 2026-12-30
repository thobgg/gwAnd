package de.bgghome.gwand

import de.bgghome.gwand.api.Quelle
import de.bgghome.gwand.daten.Blog
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Blogbeitraege wie Gramps Web: Datum aus „Date" oder letzter Aenderung, neueste zuerst, erste Notiz, Bilder. */
class BlogTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val utc = ZoneOffset.UTC

    // Form wie die Antwort von Gramps Web 3.26.0 (Testserver, extend=all), gekuerzt
    private val beitrag = json.decodeFromString(Quelle.serializer(), """
        {"handle":"s1","gramps_id":"S0208","title":"Die Werkstatt","author":"Redaktion","private":false,"change":1798623712,
         "attribute_list":[{"private":false,"type":"Date","value":"2026-12-20"}],
         "media_list":[{"ref":"m1","rect":null,"private":false},{"ref":"m2","private":true},{"ref":"m3"}],
         "note_list":["n9","n1","n2"],
         "extended":{"notes":[{"handle":"n2","text":{"string":"zweite"}},{"handle":"n1","text":{"string":"erste","tags":[]}}],
                     "media":[{"handle":"m1","mime":"image/jpeg"},{"handle":"m2","mime":"image/jpeg"},{"handle":"m3","mime":"application/pdf"}],
                     "repositories":[],"tags":[]}}""")

    private fun kopf(h: String, datum: String?, change: Long, privat: Boolean = false) = Quelle(handle = h, change = change, private = privat,
        attribute = listOfNotNull(datum?.let { de.bgghome.gwand.api.QuellAttribut("Date", it) }))

    @Test
    fun datumAusAttributSonstAenderung() {
        assertEquals(LocalDate.of(2026, 12, 20), Blog.datum(beitrag, utc))
        assertEquals(LocalDate.of(2026, 12, 30), Blog.datum(kopf("x", null, 1798623712), utc))
        assertEquals(LocalDate.of(2026, 12, 30), Blog.datum(kopf("x", "2026-13-40", 1798623712), utc), "ungueltiges Datum wird uebergangen")
        assertNull(Blog.datum(Quelle(), utc))
    }

    @Test
    fun neuesteZuerstPrivateWeg() {
        val liste = listOf(kopf("alt", "2025-01-01", 5), kopf("neu", "2026-06-01", 1), kopf("gleicherTagSpaeter", "2026-06-01", 9),
            kopf("privat", "2027-01-01", 1, privat = true))
        assertEquals(listOf("gleicherTagSpaeter", "neu", "alt"), Blog.sortiert(liste, utc).map { it.handle })
    }

    @Test
    fun ersteVorhandeneNotizUndNurBilder() {
        assertEquals("erste", Blog.text(beitrag)?.text?.string)
        assertEquals(listOf("m1"), Blog.bilder(beitrag).map { it.first.handle }, "private und Nicht-Bilder fallen weg")
    }

    @Test
    fun regelnWieGrampsWeb() {
        assertEquals("""{"rules":[{"name":"HasTag","values":["Blog"]}]}""", Blog.REGELN)
    }
}
