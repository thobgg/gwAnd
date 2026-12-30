package de.bgghome.gwand.daten

import de.bgghome.gwand.api.Medienverweis
import de.bgghome.gwand.api.Medium
import de.bgghome.gwand.api.Notiz
import de.bgghome.gwand.api.Quelle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Blogbeitraege wie in Gramps Web (src/blog.js): Quellen mit dem Tag „Blog"; Titel und Autor der Quelle, die erste Notiz als Text,
 * die Bilder der Quelle. Das Datum steht im Attribut „Date" als JJJJ-MM-TT, sonst gilt der Tag der letzten Aenderung.
 */
object Blog {
    /** Filter wie `blogRules` in Gramps Web. */
    const val REGELN = """{"rules":[{"name":"HasTag","values":["Blog"]}]}"""

    const val DATUM_ATTRIBUT = "Date"

    private val iso = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

    private fun isoDatum(wert: String): LocalDate? {
        val m = iso.matchEntire(wert.trim()) ?: return null
        val (j, mo, t) = m.destructured
        return runCatching { LocalDate.of(j.toInt(), mo.toInt(), t.toInt()) }.getOrNull()
    }

    /** Tag des Beitrags: das Attribut „Date", sonst die letzte Aenderung in der Zeitzone des Geraets; null ohne beides. */
    fun datum(q: Quelle, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        q.attribute.firstNotNullOfOrNull { a -> if (a.type == DATUM_ATTRIBUT) isoDatum(a.value) else null }
            ?: q.change.takeIf { it > 0 }?.let { Instant.ofEpochSecond(it).atZone(zone).toLocalDate() }

    /** Neueste zuerst nach dem Tag; am selben Tag die zuletzt geaenderten zuerst (wie `sortBlogPosts`). Private fallen weg. */
    fun sortiert(liste: List<Quelle>, zone: ZoneId = ZoneId.systemDefault()): List<Quelle> =
        liste.filter { !it.private }.sortedWith(
            compareByDescending<Quelle> { datum(it, zone)?.toEpochDay() ?: Long.MIN_VALUE }.thenByDescending { it.change },
        )

    /** Die erste vorhandene, nicht private Notiz in der Reihenfolge der Notizliste (wie `blogPostNote`). */
    fun text(q: Quelle): Notiz? {
        val notizen = q.extended?.notes.orEmpty().associateBy { it.handle }
        return q.notizListe.firstNotNullOfOrNull { notizen[it] }?.takeIf { !it.private }
    }

    /** Die nicht privaten Bilder der Quelle in ihrer Reihenfolge, mit Verweis (fuer den Ausschnitt). */
    fun bilder(q: Quelle): List<Pair<Medium, Medienverweis>> {
        val medien = q.extended?.media.orEmpty().associateBy { it.handle }
        return q.medien.filter { !it.private }.mapNotNull { v -> medien[v.ref]?.takeIf { it.istBild && !it.private }?.let { it to v } }
    }
}
