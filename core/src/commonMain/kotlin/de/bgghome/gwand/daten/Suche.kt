package de.bgghome.gwand.daten

import de.bgghome.gwand.api.FamilienProfil
import de.bgghome.gwand.api.GrampsJson
import de.bgghome.gwand.api.PersonProfil
import de.bgghome.gwand.api.ProfilEreignis
import de.bgghome.gwand.api.Suchtreffer
import de.bgghome.gwand.api.ZitatProfil
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Suche über alles wie in Gramps Web (Ansicht „Suche", `/api/search/`): alle neun Objektarten, Notiztexte
 * eingeschlossen. Gramps Web hängt an ein Wort am Ende ein `*` an, damit auch Wortanfänge gefunden werden.
 */
object Suche {
    /** Die Objektarten der Suche in der Reihenfolge von Gramps Web, mit der Klasse für Typnamen.klasse. */
    val ARTEN = listOf(
        "person" to "Person", "family" to "Family", "event" to "Event", "place" to "Place", "source" to "Source",
        "citation" to "Citation", "repository" to "Repository", "note" to "Note", "media" to "Media",
    )

    fun klasse(art: String): String = ARTEN.firstOrNull { it.first == art }?.second ?: art

    /** Suchtext für den Server: endet er auf Buchstabe oder Ziffer, wird `*` angehängt (wie prefixSearchQuery). */
    fun anfrage(text: String): String {
        val t = text.trim()
        return if (t.isNotEmpty() && t.last().isLetterOrDigit()) "$t*" else t
    }

    /** Titel und Zusatzzeile eines Treffers. [typ] übersetzt Grundnamen ("General", "Birth"). */
    data class Zeile(val titel: String, val zusatz: String)

    fun zeile(t: Suchtreffer, typ: (String) -> String = { it }): Zeile {
        val o = t.objekt
        val p = o["profile"] as? JsonObject
        return when (t.art) {
            "person" -> {
                val pp = lesen(p, PersonProfil.serializer()) ?: PersonProfil()
                Zeile(personName(pp), Anzeige.lebensdaten(pp.birth, pp.death))
            }
            "family" -> {
                val f = lesen(p, FamilienProfil.serializer()) ?: FamilienProfil()
                Zeile(familienName(f), f.marriage.date.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }.orEmpty())
            }
            "event" -> {
                val e = lesen(p, ProfilEreignis.serializer()) ?: ProfilEreignis()
                Zeile(e.summary.ifBlank { e.type.ifBlank { text(o, "gramps_id") } },
                    listOf(e.date.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }, e.ortsname.ifBlank { e.place })
                        .filter { !it.isNullOrBlank() }.joinToString(" · "))
            }
            "place" -> Zeile(text(p, "name").ifBlank { text(o, "title") }, text(p, "type"))
            "source" -> Zeile(text(o, "title"), text(o, "author"))
            "citation" -> {
                val z = lesen(p, ZitatProfil.serializer()) ?: ZitatProfil()
                Zeile(text(o, "page").ifBlank { text(o, "gramps_id") }, z.source.title)
            }
            "repository" -> Zeile(text(o, "name"), text(p, "type"))
            "note" -> {
                val s = ((o["text"] as? JsonObject)?.get("string") as? JsonPrimitive)?.content.orEmpty()
                Zeile(anriss(s), typ(text(o, "type")))
            }
            "media" -> Zeile(text(o, "desc").ifBlank { text(o, "path").substringAfterLast('/') }, text(p, "date").let { if (it.isBlank()) "" else Anzeige.anzeigeDatum(it) })
            else -> Zeile(text(o, "gramps_id"), "")
        }.let { if (it.titel.isBlank()) it.copy(titel = text(o, "gramps_id")) else it }
    }

    fun personName(p: PersonProfil): String =
        p.anzeigename.ifBlank { listOf(p.vorname, p.nachname).filter { it.isNotBlank() }.joinToString(" ") }

    /** „Vater & Mutter" wie in Gramps; fehlt einer, nur der andere. */
    fun familienName(f: FamilienProfil): String =
        listOfNotNull(f.father?.takeIf { it.vorhanden }?.let(::personName), f.mother?.takeIf { it.vorhanden }?.let(::personName))
            .filter { it.isNotBlank() }.joinToString(" & ")

    /** Die erste Zeile eines Textes, höchstens [laenge] Zeichen. */
    fun anriss(text: String, laenge: Int = 120): String {
        val erste = text.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (erste.length <= laenge) erste else erste.take(laenge - 1).trimEnd() + "…"
    }

    private fun text(o: JsonObject?, feld: String): String = (o?.get(feld) as? JsonPrimitive)?.content.orEmpty()

    private fun <T> lesen(e: JsonElement?, s: KSerializer<T>): T? =
        e?.let { runCatching { GrampsJson.decodeFromJsonElement(s, it) }.getOrNull() }
}

/** Die Listen unter „Mehr", die Gramps Web als eigene Ansichten hat. */
enum class Listenart { Ereignisse, Familien, Notizen }

/** Filter einer Liste wie in Gramps Web: Tag, Art, Jahre (nur Ereignisse) und Text (Beschreibung bzw. Notiztext). */
data class Listenfilter(
    val tag: String? = null,
    val typ: String? = null,
    val vonJahr: String = "",
    val bisJahr: String = "",
    val text: String = "",
    /** Sortierschlüssel der angetippten Spalte, mit „-" davor absteigend; leer = Vorgabe der Liste. */
    val sortierung: String = "",
) {
    val aktiv: Boolean get() = tag != null || typ != null || vonJahr.isNotBlank() || bisJahr.isNotBlank() || text.isNotBlank()
}

object Listen {
    /**
     * Die Regeln für `rules=` in der Form von Gramps Web (filterDefinitions.js): Tag `HasTag`, Art `HasType`
     * (Familien `HasRelType`), Jahre und Beschreibung bei Ereignissen `HasData` (Datum an Stelle 1 als
     * „between A and B", Beschreibung an Stelle 3), Notiztext `MatchesRegexpOf` (ohne `regex`: Teiltext, Groß-/Kleinschreibung egal). Null, wenn kein Filter gesetzt ist.
     */
    fun regeln(art: Listenart, f: Listenfilter): String? {
        val regeln = mutableListOf<Pair<String, List<String>>>()
        f.tag?.let { regeln += "HasTag" to listOf(it) }
        f.typ?.let { regeln += (if (art == Listenart.Familien) "HasRelType" else "HasType") to listOf(it) }
        if (art == Listenart.Ereignisse) {
            val a = f.vonJahr.trim().toIntOrNull()
            val b = f.bisJahr.trim().toIntOrNull()
            // Vertauscht eingegeben: als Zeitraum in der richtigen Reihenfolge
            val von = if (a != null && b != null) minOf(a, b) else a
            val bis = if (a != null && b != null) maxOf(a, b) else b
            val datum = if (von != null || bis != null) "between ${von ?: 1} and ${bis ?: 9999}" else ""
            val beschreibung = f.text.trim()
            if (datum.isNotEmpty() || beschreibung.isNotEmpty()) regeln += "HasData" to listOf("", datum, "", beschreibung)
        }
        if (art == Listenart.Notizen && f.text.isNotBlank()) regeln += "MatchesRegexpOf" to listOf(f.text.trim())
        if (regeln.isEmpty()) return null
        return buildJsonObject {
            put("function", "and")
            put("rules", JsonArray(regeln.map { (name, werte) ->
                buildJsonObject { put("name", name); put("values", JsonArray(werte.map { JsonPrimitive(it) })) }
            }))
        }.toString()
    }

    /**
     * Sortierung für `sort=`: die angetippte Spalte, sonst die Vorgabe. Ereignisse beginnen mit den neuesten
     * (aufsteigend stünden die undatierten vorn), Familien nach Nachname, Notizen nach ID.
     */
    fun sortierung(art: Listenart, f: Listenfilter = Listenfilter()): String = f.sortierung.ifEmpty {
        when (art) {
            Listenart.Ereignisse -> "-date"
            Listenart.Familien -> "surname"
            Listenart.Notizen -> "gramps_id"
        }
    }

    /** Antippen einer Spalte wie in Gramps Web: zuerst aufsteigend, beim zweiten Mal absteigend. */
    fun umsortiert(aktuell: String, schluessel: String): String = if (aktuell == schluessel) "-$schluessel" else schluessel
}

/**
 * Externe Suche wie in Gramps Web (GrampsjsFormExternalSearch.js): feste Adressvorlagen, gefüllt mit Vor- und
 * Nachname, Geburts- und Sterbejahr und dem Ort der Geburt (sonst des Todes).
 */
object ExterneSuche {
    data class Seite(val name: String, val vorlage: String, val anmeldung: Boolean = false, val abo: Boolean = false)

    val SEITEN = listOf(
        Seite("CompGen", "https://meta.genealogy.net/search?lastname={{name_surname}}&placename={{place_name}}"),
        Seite("WikiTree", "https://plus.wikitree.com/function/WTWebProfileSearch/Profiles.htm?Query={{name_given}}+{{name_surname}}&MaxProfiles=500&SortOrder=Default&PageSize=10"),
        Seite("Human Lineage", "https://humanlineage.org/search?given={{name_given}}&surname={{name_surname}}&birthYearFrom={{birth_year}}&birthYearTo={{birth_year}}&birthPlace={{place_name}}"),
        Seite("FamilySearch", "https://familysearch.org/search/record/results?q.birthLikeDate.from={{birth_year}}&q.birthLikeDate.to={{birth_year}}&q.deathLikeDate.from={{death_year}}&q.deathLikeDate.to={{death_year}}&q.givenName={{name_given}}&q.surname={{name_surname}}", anmeldung = true),
        Seite("Ancestry", "https://www.ancestry.com/search?name={{name_given}}_{{name_surname}}&birth={{birth_year}}_{{place_name}}&death={{death_year}}&searchMode=advanced", abo = true),
        Seite("Find A Grave", "https://www.findagrave.com/memorial/search?firstname={{name_given}}&middlename={{name_middle}}&lastname={{name_surname}}&birthyear={{birth_year}}&birthyearfilter=&deathyear={{death_year}}&deathyearfilter="),
        Seite("GenealogieOnline.nl", "https://www.genealogieonline.nl/zoeken/index.php?vn={{name_given}}&q={{name_surname}}&gv={{birth_year}}&gt={{birth_year}}&ov={{death_year}}&ot={{death_year}}&pn={{place_name}}"),
        Seite("Geneanet", "https://en.geneanet.org/fonds/individus/?size=10&nom={{name_surname}}&prenom={{name_given}}", abo = true),
    )

    /** Die Werte wie in GrampsjsPerson.js: Vorname, zweiter Vorname, Nachname, Ort, Geburts- und Sterbejahr. */
    fun werte(p: PersonProfil): Map<String, String> = mapOf(
        "name_given" to p.vorname,
        "name_surname" to p.nachname,
        "name_middle" to (p.vorname.split(' ').getOrNull(1) ?: ""),
        "place_name" to p.birth.ortsname.ifBlank { p.birth.place }.ifBlank { p.death.ortsname.ifBlank { p.death.place } },
        "birth_year" to Anzeige.jahr(p.birth.date).takeIf { it > 0 }?.toString().orEmpty(),
        "death_year" to Anzeige.jahr(p.death.date).takeIf { it > 0 }?.toString().orEmpty(),
    )

    /** Adresse einer Seite; die Werte werden für die Adresse kodiert (Leerzeichen als %20). */
    fun adresse(seite: Seite, werte: Map<String, String>): String =
        Regex("""\{\{(\w+)\}\}""").replace(seite.vorlage) { m ->
            // Die Fassung mit Zeichensatz-Objekt gibt es auf Android erst ab API 33
            java.net.URLEncoder.encode(werte[m.groupValues[1]].orEmpty(), "UTF-8").replace("+", "%20")
        }
}
