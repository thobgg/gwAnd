package de.bgghome.gwand.daten

import de.bgghome.webtrees.nativ.data.DateForm
import de.bgghome.webtrees.nativ.data.DatePart
import de.bgghome.webtrees.nativ.data.DateQualifier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom

/**
 * Bausteine fuer Gramps-Objekte in der vereinfachten JSON-Form der Gramps Web API: Typen als englische Grundnamen
 * ("Birth", "Primary"), `_class` nur, wo der Server sonst nicht weiss, was gemeint ist. Alle Aenderungen arbeiten auf
 * dem Objekt, wie der Server es geliefert hat, und fassen nur die genannten Felder an. Reine Rechnung, siehe
 * SchreibhilfeTest.
 */
object Schreibhilfe {

    // ── Handles ──────────────────────────────────────────────────────

    private val zufall = SecureRandom()

    /** Neues Handle nach Art von Gramps (Zeit in Zehntelmillisekunden plus Zufall, hexadezimal). */
    fun neuesHandle(): String =
        "%x%08x".format(System.currentTimeMillis() * 10, zufall.nextInt().toLong() and 0xffffffffL)

    // ── Datum ────────────────────────────────────────────────────────

    /** Gramps-Modifikatoren (gramps.gen.lib.Date). */
    const val MOD_KEINER = 0
    const val MOD_VOR = 1
    const val MOD_NACH = 2
    const val MOD_ETWA = 3
    const val MOD_ZWISCHEN = 4
    const val MOD_SPANNE = 5
    const val MOD_TEXT = 6
    const val MOD_AB = 7

    /** Gramps-Qualitaet: geschaetzt, berechnet. */
    const val QUAL_GESCHAETZT = 1
    const val QUAL_BERECHNET = 2

    /** Datumseingabe (Genauigkeit plus Tag/Monat/Jahr) als Gramps-Datum; null = kein Datum, Fehler = unvollstaendig. */
    fun datum(form: DateForm): JsonObject? {
        if (form.isEmpty) return null
        val erstes = teil(form.first) ?: throw IllegalArgumentException("Datum unvollständig")
        val modifikator = when (form.qualifier) {
            DateQualifier.EXACT -> MOD_KEINER
            DateQualifier.ABOUT -> MOD_ETWA
            DateQualifier.BEFORE -> MOD_VOR
            DateQualifier.AFTER -> MOD_NACH
            DateQualifier.BETWEEN -> MOD_ZWISCHEN
            DateQualifier.CALCULATED, DateQualifier.ESTIMATED -> MOD_KEINER
            // von … bis; ohne Enddatum nur "von"
            DateQualifier.FROM_TO -> if (teil(form.second) == null) MOD_AB else MOD_SPANNE
        }
        val qualitaet = when (form.qualifier) {
            DateQualifier.ESTIMATED -> QUAL_GESCHAETZT
            DateQualifier.CALCULATED -> QUAL_BERECHNET
            else -> 0
        }
        val werte = if (modifikator == MOD_ZWISCHEN || modifikator == MOD_SPANNE) {
            erstes + (teil(form.second) ?: throw IllegalArgumentException("Datum unvollständig"))
        } else erstes
        return buildJsonObject {
            put("_class", "Date")
            put("calendar", 0)
            put("modifier", modifikator)
            put("quality", qualitaet)
            put("newyear", 0)
            put("text", "")
            put("sortval", 0)
            put("dateval", JsonArray(werte))
        }
    }

    /** Tag, Monat, Jahr, Doppeljahr-Kennzeichen; Tag und Monat 0 = unbekannt. */
    private fun teil(p: DatePart): List<JsonElement>? {
        val jahr = p.year.trim().toIntOrNull()?.takeIf { it in 1..9999 } ?: return null
        val tag = p.day.trim().toIntOrNull() ?: 0
        if (p.month !in 0..12 || tag !in 0..31 || (tag > 0 && p.month == 0)) return null
        return listOf(JsonPrimitive(tag), JsonPrimitive(p.month), JsonPrimitive(jahr), JsonPrimitive(false))
    }

    /**
     * Gramps-Datum als Eingabe, wenn es sich verlustfrei so darstellen laesst (gregorianisch, genau, kein Zeitraum
     * "von … bis", kein Text); sonst null - dann bleibt das Datum beim Bearbeiten unangetastet.
     */
    fun eingabe(datum: JsonObject?): DateForm? {
        if (datum == null) return DateForm()
        val int = { k: String -> (datum[k] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0 }
        val werte = (datum["dateval"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.content }
        if (int("calendar") != 0 || werte.getOrNull(3) == "true") return null
        val leer = werte.take(3).all { it == "0" || it == null }
        if (leer) return if ((datum["text"] as? JsonPrimitive)?.content.isNullOrBlank()) DateForm() else null
        fun part(i: Int) = DatePart(
            day = werte.getOrNull(i)?.takeIf { it != "0" }.orEmpty(),
            month = werte.getOrNull(i + 1)?.toIntOrNull() ?: 0,
            year = werte.getOrNull(i + 2)?.takeIf { it != "0" }.orEmpty(),
        )
        // geschaetzt und berechnet nur als einfaches Datum; "geschaetzt um 1850" o. ae. bleibt unangetastet
        when (int("quality")) {
            0 -> Unit
            QUAL_GESCHAETZT -> return if (int("modifier") == MOD_KEINER) DateForm(DateQualifier.ESTIMATED, part(0)) else null
            QUAL_BERECHNET -> return if (int("modifier") == MOD_KEINER) DateForm(DateQualifier.CALCULATED, part(0)) else null
            else -> return null
        }
        return when (int("modifier")) {
            MOD_KEINER -> DateForm(DateQualifier.EXACT, part(0))
            MOD_ETWA -> DateForm(DateQualifier.ABOUT, part(0))
            MOD_VOR -> DateForm(DateQualifier.BEFORE, part(0))
            MOD_NACH -> DateForm(DateQualifier.AFTER, part(0))
            MOD_ZWISCHEN -> if (werte.size >= 7) DateForm(DateQualifier.BETWEEN, part(0), part(4)) else null
            MOD_SPANNE -> if (werte.size >= 7) DateForm(DateQualifier.FROM_TO, part(0), part(4)) else null
            MOD_AB -> DateForm(DateQualifier.FROM_TO, part(0))
            else -> null
        }
    }

    /** Ist das Attribut vom Typ "Alter"? Gramps: AttributeType.AGE = 10, als Objekt oder als Text "Age". */
    private fun istAlter(a: JsonElement): Boolean {
        val typ = (a as? JsonObject)?.get("type") ?: return false
        return when (typ) {
            is JsonPrimitive -> typ.content == "Age"
            is JsonObject -> (typ["value"] as? JsonPrimitive)?.content == "10" || (typ["string"] as? JsonPrimitive)?.content == "Age"
            else -> false
        }
    }

    /** Alter am Verweis der Person auf [ereignis] (Attribut "Age"), leer ohne. */
    fun alterAmVerweis(person: JsonObject, ereignis: String): String {
        val ref = person.liste("event_ref_list").firstOrNull { it.ref() == ereignis } as? JsonObject ?: return ""
        val a = (ref["attribute_list"] as? JsonArray).orEmpty().firstOrNull(::istAlter) as? JsonObject ?: return ""
        return (a["value"] as? JsonPrimitive)?.content.orEmpty()
    }

    /**
     * Alter am Verweis setzen, wie der GEDCOM-Import von Gramps es ablegt: Attribut "Age" am EventRef, Wert in GEDCOM-Form.
     * Leeres [alter] entfernt die Angabe; andere Attribute bleiben.
     */
    fun alterSetzen(person: JsonObject, ereignis: String, alter: String): JsonObject {
        val refs = person.liste("event_ref_list").map { r ->
            val o = r as? JsonObject
            if (o == null || r.ref() != ereignis) return@map r
            val ohne = (o["attribute_list"] as? JsonArray).orEmpty().filterNot(::istAlter)
            val neu = if (alter.isBlank()) ohne else ohne + alterAttribut(alter)
            o.mit("attribute_list", JsonArray(neu))
        }
        return person.mit("event_ref_list", JsonArray(refs))
    }

    /** Alter als Attribut am Ereignisverweis, wie beim GEDCOM-Import von Gramps (AttributeType AGE = 10). */
    private fun alterAttribut(alter: String): JsonObject = buildJsonObject {
        put("_class", "Attribute")
        put("private", false)
        put("type", buildJsonObject { put("_class", "AttributeType"); put("value", 10); put("string", "") })
        put("value", alter)
        put("citation_list", JsonArray(emptyList()))
        put("note_list", JsonArray(emptyList()))
    }

    private val MONATE = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /** Ein genaues Datum der Eingabe in GEDCOM-Form ("11 DEC 1831", "1831") fuer die Rechnung mit dem Alter; sonst null. */
    fun gedcomDatum(f: DateForm?): String? {
        if (f == null || f.qualifier != DateQualifier.EXACT) return null
        val jahr = f.first.year.trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        val monat = f.first.month.takeIf { it in 1..12 } ?: return "$jahr"
        val tag = f.first.day.trim().toIntOrNull()?.takeIf { it > 0 }
        return listOfNotNull(tag?.toString(), MONATE[monat - 1], "$jahr").joinToString(" ")
    }

    /** "CAL 1768" oder "CAL 12 MAR 1768" als berechnetes Datum der Eingabe; anderer Kalender oder Unlesbares: null. */
    fun ausGedcomBerechnet(gedcom: String): DateForm? {
        val m = Regex("""^CAL (?:(\d{1,2}) )?(?:([A-Z]{3}) )?(\d{1,4})$""").matchEntire(gedcom.trim()) ?: return null
        val monat = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { MONATE.indexOf(it) + 1 } ?: 0
        if (m.groupValues[2].isNotEmpty() && monat == 0) return null
        return DateForm(DateQualifier.CALCULATED, DatePart(m.groupValues[1], monat, m.groupValues[3]))
    }

    /** Handle der Geburt bzw. des Todes, auf die `birth_ref_index`/`death_ref_index` der Person zeigt, sonst null. */
    fun hauptereignis(person: JsonObject, typ: String): String? {
        val schluessel = when (typ) { "Birth" -> "birth_ref_index"; "Death" -> "death_ref_index"; else -> return null }
        val i = (person[schluessel] as? JsonPrimitive)?.content?.toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val ref = (person["event_ref_list"] as? JsonArray)?.getOrNull(i) as? JsonObject ?: return null
        return (ref["ref"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
    }

    /** Ereignis ohne Datum, Ort und Beschreibung (nur "es gab es"). */
    fun ereignisLeer(e: JsonObject): Boolean {
        val text = { o: JsonObject?, k: String -> (o?.get(k) as? JsonPrimitive)?.content.orEmpty() }
        val d = e["date"] as? JsonObject
        val ohneDatum = d == null || ((d["dateval"] as? JsonArray).orEmpty().take(3)
            .all { (it as? JsonPrimitive)?.content.let { v -> v == null || v == "0" } } && text(d, "text").isBlank())
        return ohneDatum && text(e, "place").isBlank() && text(e, "description").isBlank()
    }

    // ── Neue Objekte ─────────────────────────────────────────────────

    fun ereignis(handle: String, typ: String, datum: JsonObject?, ort: String?, beschreibung: String): JsonObject = buildJsonObject {
        put("_class", "Event")
        put("handle", handle)
        put("type", typ)
        if (datum != null) put("date", datum)
        put("place", ort.orEmpty())
        put("description", beschreibung)
    }

    /** Geschlecht wie Gramps: 0 weiblich, 1 maennlich, 2 unbekannt. */
    fun person(handle: String, vorname: String, nachname: String, geschlecht: Int, rufname: String = ""): JsonObject = buildJsonObject {
        put("_class", "Person")
        put("handle", handle)
        put("gender", geschlecht)
        put("primary_name", name(vorname, nachname, rufname))
    }

    private fun name(vorname: String, nachname: String, rufname: String): JsonObject = buildJsonObject {
        put("_class", "Name")
        put("type", "Birth Name")
        put("first_name", vorname.trim())
        put("call", rufname.trim())
        put("surname_list", buildJsonArray {
            add(buildJsonObject { put("_class", "Surname"); put("surname", nachname.trim()); put("primary", true) })
        })
    }

    fun familie(handle: String, vater: String?, mutter: String?, kinder: List<String> = emptyList()): JsonObject = buildJsonObject {
        put("_class", "Family")
        put("handle", handle)
        put("father_handle", vater?.let { JsonPrimitive(it) } ?: JsonNull)
        put("mother_handle", mutter?.let { JsonPrimitive(it) } ?: JsonNull)
        put("type", "Married")
        put("child_ref_list", JsonArray(kinder.map(::kindverweis)))
    }

    fun ort(handle: String, name: String): JsonObject = buildJsonObject {
        put("_class", "Place")
        put("handle", handle)
        put("title", name.trim())
        put("name", buildJsonObject { put("_class", "PlaceName"); put("value", name.trim()) })
        put("place_type", "Unknown")
    }

    /** Vertrauensgrad 0 sehr gering … 4 sehr hoch, 2 normal. */
    fun zitat(handle: String, quelle: String, seite: String, vertrauen: Int): JsonObject = buildJsonObject {
        put("_class", "Citation")
        put("handle", handle)
        put("source_handle", quelle)
        put("page", seite.trim())
        put("confidence", vertrauen.coerceIn(0, 4))
    }

    fun notiz(handle: String, text: String, typ: String = "General"): JsonObject = buildJsonObject {
        put("_class", "Note")
        put("handle", handle)
        put("type", typ)
        put("text", buildJsonObject { put("_class", "StyledText"); put("string", text); put("tags", JsonArray(emptyList())) })
    }

    fun notizAn(obj: JsonObject, notiz: String): JsonObject {
        val alt = obj.liste("note_list").mapNotNull { (it as? JsonPrimitive)?.content }
        return if (notiz in alt) obj else obj.mit("note_list", JsonArray((alt + notiz).map { JsonPrimitive(it) }))
    }

    private fun kindverweis(kind: String): JsonObject = buildJsonObject {
        put("_class", "ChildRef")
        put("ref", kind)
        put("frel", "Birth")
        put("mrel", "Birth")
    }

    // ── Aenderungen an vorhandenen Objekten ──────────────────────────

    private fun JsonObject.mit(schluessel: String, wert: JsonElement): JsonObject = JsonObject(this + (schluessel to wert))
    private fun JsonObject.liste(schluessel: String): List<JsonElement> = (this[schluessel] as? JsonArray).orEmpty()
    private fun JsonElement.ref(): String? = ((this as? JsonObject)?.get("ref") as? JsonPrimitive)?.content
    private fun JsonObject.zahl(schluessel: String): Int = (this[schluessel] as? JsonPrimitive)?.content?.toIntOrNull() ?: -1

    /**
     * Ereignisverweis an eine Person haengen. Ist es die erste Geburt bzw. der erste Tod, merkt Gramps sich den Index
     * (birth_ref_index/death_ref_index) - sonst zeigte das Profil die Lebensdaten nicht.
     */
    fun ereignisAnPerson(person: JsonObject, ereignis: String, typ: String, rolle: String = "Primary", alter: String? = null): JsonObject {
        val alt = person.liste("event_ref_list")
        if (alt.any { it.ref() == ereignis }) return person
        val verweis = buildJsonObject {
            put("_class", "EventRef"); put("ref", ereignis); put("role", rolle)
            if (!alter.isNullOrBlank()) put("attribute_list", JsonArray(listOf(alterAttribut(alter))))
        }
        var neu = person.mit("event_ref_list", JsonArray(alt + verweis))
        if (rolle == "Primary" && typ == "Birth" && person.zahl("birth_ref_index") < 0) neu = neu.mit("birth_ref_index", JsonPrimitive(alt.size))
        if (rolle == "Primary" && typ == "Death" && person.zahl("death_ref_index") < 0) neu = neu.mit("death_ref_index", JsonPrimitive(alt.size))
        return neu
    }

    /** Ereignisverweis entfernen und die Indizes fuer Geburt und Tod nachziehen. */
    fun ereignisVonPerson(person: JsonObject, ereignis: String): JsonObject {
        val alt = person.liste("event_ref_list")
        val i = alt.indexOfFirst { it.ref() == ereignis }
        if (i < 0) return person
        fun neuIndex(k: String): Int = person.zahl(k).let { when { it == i -> -1; it > i -> it - 1; else -> it } }
        return person.mit("event_ref_list", JsonArray(alt.filterIndexed { j, _ -> j != i }))
            .mit("birth_ref_index", JsonPrimitive(neuIndex("birth_ref_index")))
            .mit("death_ref_index", JsonPrimitive(neuIndex("death_ref_index")))
    }

    /** Typ, Datum, Ort, Beschreibung eines Ereignisses; ein nicht darstellbares Datum ([datum] = null bei [datumAendern] false) bleibt. */
    fun ereignisAendern(ereignis: JsonObject, typ: String, datum: JsonObject?, datumAendern: Boolean, ort: String?, beschreibung: String): JsonObject {
        var neu = ereignis.mit("type", JsonPrimitive(typ)).mit("place", JsonPrimitive(ort.orEmpty())).mit("description", JsonPrimitive(beschreibung))
        if (datumAendern) neu = neu.mit("date", datum ?: leeresDatum())
        return neu
    }

    private fun leeresDatum(): JsonObject = buildJsonObject {
        put("_class", "Date"); put("calendar", 0); put("modifier", 0); put("quality", 0); put("newyear", 0); put("text", ""); put("sortval", 0)
        put("dateval", JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(0), JsonPrimitive(0), JsonPrimitive(false))))
    }

    /** Vorname, Nachname (der primaere), Rufname und Geschlecht; weitere Namensteile und Namen bleiben. */
    fun personAendern(person: JsonObject, vorname: String, nachname: String, rufname: String, geschlecht: Int): JsonObject {
        val name = person["primary_name"] as? JsonObject ?: name(vorname, nachname, rufname)
        val nachnamen = name.liste("surname_list")
        val iPrimaer = nachnamen.indexOfFirst { ((it as? JsonObject)?.get("primary") as? JsonPrimitive)?.content == "true" }.takeIf { it >= 0 } ?: 0
        val neueNachnamen = if (nachnamen.isEmpty()) {
            listOf(buildJsonObject { put("_class", "Surname"); put("surname", nachname.trim()); put("primary", true) })
        } else nachnamen.mapIndexed { i, s -> if (i == iPrimaer) (s as JsonObject).mit("surname", JsonPrimitive(nachname.trim())) else s }
        val neuerName = name.mit("first_name", JsonPrimitive(vorname.trim())).mit("call", JsonPrimitive(rufname.trim()))
            .mit("surname_list", JsonArray(neueNachnamen))
        return person.mit("primary_name", neuerName).mit("gender", JsonPrimitive(geschlecht))
    }

    fun kindHinzu(familie: JsonObject, kind: String): JsonObject {
        val alt = familie.liste("child_ref_list")
        if (alt.any { it.ref() == kind }) return familie
        return familie.mit("child_ref_list", JsonArray(alt + kindverweis(kind)))
    }

    fun kindEntfernen(familie: JsonObject, kind: String): JsonObject =
        familie.mit("child_ref_list", JsonArray(familie.liste("child_ref_list").filter { it.ref() != kind }))

    /** Kind um [schritt] Plaetze verschieben (-1 nach vorn, +1 nach hinten). */
    fun kindVerschieben(familie: JsonObject, kind: String, schritt: Int): JsonObject {
        val liste = familie.liste("child_ref_list").toMutableList()
        val i = liste.indexOfFirst { it.ref() == kind }
        val j = i + schritt
        if (i < 0 || j !in liste.indices) return familie
        liste.add(j, liste.removeAt(i))
        return familie.mit("child_ref_list", JsonArray(liste))
    }

    /** Elternteil setzen (Vater oder Mutter) oder mit null entfernen. */
    fun elternteil(familie: JsonObject, vater: Boolean, person: String?): JsonObject =
        familie.mit(if (vater) "father_handle" else "mother_handle", person?.let { JsonPrimitive(it) } ?: JsonNull)

    fun hatElternteil(familie: JsonObject, vater: Boolean): Boolean =
        ((familie[if (vater) "father_handle" else "mother_handle"] as? JsonPrimitive)?.content).let { !it.isNullOrEmpty() && it != "null" }

    /** Medienverweis anhaengen; mit [vorn] als erstes Bild (das zeigt Gramps als Portraet). */
    fun medienverweis(obj: JsonObject, medium: String, vorn: Boolean = false, rect: List<Int>? = null): JsonObject {
        val alt = obj.liste("media_list").filter { it.ref() != medium }
        val verweis = buildJsonObject {
            put("_class", "MediaRef"); put("ref", medium)
            put("rect", JsonArray((rect ?: emptyList()).map { JsonPrimitive(it) }))
        }
        return obj.mit("media_list", JsonArray(if (vorn) listOf(verweis) + alt else alt + verweis))
    }

    /**
     * Ausschnitt (Gesicht) einer Person in einem Bild setzen: Haengt die Person schon am Bild, bekommt dieser Verweis
     * den Ausschnitt (Stelle und Zitate bleiben), sonst kommt ein neuer Verweis ans Ende.
     */
    fun ausschnittSetzen(obj: JsonObject, medium: String, rect: List<Int>): JsonObject {
        val liste = obj.liste("media_list")
        val r = JsonArray(rect.map { JsonPrimitive(it.coerceIn(0, 100)) })
        val i = liste.indexOfFirst { it.ref() == medium }
        return if (i >= 0) {
            obj.mit("media_list", JsonArray(liste.mapIndexed { j, v -> if (j == i) (v as JsonObject).mit("rect", r) else v }))
        } else medienverweis(obj, medium, vorn = liste.isEmpty(), rect = rect)
    }

    /** Ausschnitt entfernen: der Verweis bleibt, zeigt dann das ganze Bild. */
    fun ausschnittEntfernen(obj: JsonObject, medium: String): JsonObject {
        val liste = obj.liste("media_list")
        return obj.mit("media_list", JsonArray(liste.map { v -> if (v.ref() == medium) (v as JsonObject).mit("rect", JsonArray(emptyList())) else v }))
    }

    /** Vorhandenen Medienverweis an die erste Stelle (Hauptbild). */
    fun hauptbild(obj: JsonObject, medium: String): JsonObject {
        val liste = obj.liste("media_list")
        val i = liste.indexOfFirst { it.ref() == medium }
        if (i <= 0) return obj
        return obj.mit("media_list", JsonArray(listOf(liste[i]) + liste.filterIndexed { j, _ -> j != i }))
    }

    fun beschreibung(medium: JsonObject, text: String): JsonObject = medium.mit("desc", JsonPrimitive(text.trim()))

    fun zitatAn(obj: JsonObject, zitat: String): JsonObject {
        val alt = obj.liste("citation_list").mapNotNull { (it as? JsonPrimitive)?.content }
        return if (zitat in alt) obj else obj.mit("citation_list", JsonArray((alt + zitat).map { JsonPrimitive(it) }))
    }

    /** Beziehung zu einer anderen Person (Pate, Zeuge …) als Personenverweis mit Beschreibung. */
    fun beziehung(person: JsonObject, andere: String, art: String): JsonObject {
        val alt = person.liste("person_ref_list")
        val verweis = buildJsonObject { put("_class", "PersonRef"); put("ref", andere); put("rel", art.trim()) }
        return person.mit("person_ref_list", JsonArray(alt + verweis))
    }

    // ── DNA-Treffer (wie die Web-Oberflaeche: GrampsjsViewDnaMatches.js) ──

    /** Beziehungsart, an der Gramps Web einen DNA-Treffer erkennt. */
    const val DNA = "DNA"

    /** Notiz mit den Segmentdaten eines Treffers, so wie eingefuegt; den Typ vergibt der Server. */
    fun dnaNotiz(handle: String, rohdaten: String, privat: Boolean): JsonObject = buildJsonObject {
        put("_class", "Note")
        put("handle", handle)
        put("text", buildJsonObject { put("_class", "StyledText"); put("string", rohdaten) })
        put("private", privat)
    }

    /** DNA-Treffer: Beziehung "DNA" zur anderen Person mit der Notiz der Segmentdaten, gleiche Privatheit wie die Notiz. */
    fun dnaBeziehung(person: JsonObject, andere: String, notiz: String, privat: Boolean): JsonObject {
        val verweis = buildJsonObject {
            put("_class", "PersonRef")
            put("ref", andere)
            put("rel", DNA)
            put("note_list", JsonArray(listOf(JsonPrimitive(notiz))))
            put("private", privat)
        }
        return person.mit("person_ref_list", JsonArray(person.liste("person_ref_list") + verweis))
    }

    fun beziehungEntfernen(person: JsonObject, andere: String, art: String): JsonObject =
        person.mit("person_ref_list", JsonArray(person.liste("person_ref_list").filterNot {
            it.ref() == andere && (((it as? JsonObject)?.get("rel") as? JsonPrimitive)?.content.orEmpty() == art)
        }))

    /** Ereignis innerhalb der Person um [schritt] verschieben, Indizes fuer Geburt und Tod wandern mit. */
    fun ereignisVerschieben(person: JsonObject, ereignis: String, schritt: Int): JsonObject {
        val liste = person.liste("event_ref_list").toMutableList()
        val i = liste.indexOfFirst { it.ref() == ereignis }
        val j = i + schritt
        if (i < 0 || j !in liste.indices) return person
        val geburt = liste.getOrNull(person.zahl("birth_ref_index"))?.ref()
        val tod = liste.getOrNull(person.zahl("death_ref_index"))?.ref()
        liste.add(j, liste.removeAt(i))
        return person.mit("event_ref_list", JsonArray(liste))
            .mit("birth_ref_index", JsonPrimitive(geburt?.let { g -> liste.indexOfFirst { it.ref() == g } } ?: -1))
            .mit("death_ref_index", JsonPrimitive(tod?.let { t -> liste.indexOfFirst { it.ref() == t } } ?: -1))
    }
}
