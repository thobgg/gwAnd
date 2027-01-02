package de.bgghome.gwand.api

import de.bgghome.webtrees.nativ.api.Heimnetz
import de.bgghome.webtrees.nativ.data.Ablage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Der Server hat mit einem Fehler geantwortet; [status] ist der HTTP-Status, [text] die Meldung des Servers.
 * [adresse] und [roh] (die ungekuerzte Antwort) fuer "Details" in der Fehlermeldung.
 */
class ApiFehler(val status: Int, val text: String, val adresse: String = "", val roh: String = "") : IOException("HTTP $status: $text")

/** Das Bild ist groesser, als der Server annimmt ([grenze] Bytes); es wurde nichts gesendet. */
class FotoZuGross(val grenze: Long) : IOException("Bild groesser als $grenze Bytes")

/** Die Antwort war erfolgreich, aber kein JSON in der erwarteten Form (leer, HTML-Seite, andere Software unter der Adresse). */
class UnerwarteteAntwort(val adresse: String, val status: Int, val roh: String, ursache: Throwable) :
    RuntimeException("Unerwartete Antwort von $adresse", ursache)

/** Die Anmeldung gilt nicht mehr (Refresh-Token abgelaufen oder widerrufen). */
class AnmeldungAbgelaufen : IOException("Anmeldung abgelaufen")

/** Der Datensatz wurde seit dem Laden von jemand anderem geaendert; gespeichert wurde nichts. */
class Konflikt : IOException("Inzwischen geaendert")

/** Ein vom Server angelegtes Objekt: Handle, Klasse ("Person", "Event" …) und vergebene Gramps-ID. */
data class Angelegt(val handle: String, val klasse: String, val grampsId: String)

/** http:// zu einem Server ausserhalb des Heimnetzes. */
class KlartextAusserhalb : IOException("http:// nur im Heimnetz")

/**
 * Client fuer die Gramps Web API (3.x).
 *
 * Anmeldung mit JWT: `/token/` liefert Access-Token (15 Minuten) und Refresh-Token. Gespeichert wird nur das
 * Refresh-Token, nie das Passwort. Laeuft das Access-Token ab (HTTP 401), holt der Client einmal ein neues und
 * wiederholt die Anfrage. Derselbe OkHttp-Client ([http]) laedt auch die Bilder: Er haengt das Token an jede Anfrage
 * an den eigenen Server, sonst an nichts.
 */
class GwClient(private val ablage: Ablage, val userAgent: String, private val cacheOrdner: java.io.File? = null) {

    /**
     * Offline-Lesecache: jede erfolgreiche Leseabfrage landet als Datei im privaten Cache der App, je Server und Konto.
     * Ohne Netz liefert [sendenMitKopf] die zuletzt geladene Antwort und meldet ueber [offline], dass es Altstand ist.
     * Schreiben geht ohne Netz nicht; beim Abmelden wird der Cache geloescht (er enthaelt Daten lebender Personen).
     */
    var offline: (Boolean) -> Unit = {}

    /** Nur fuer Tests: wirkt wie ein fehlendes Netz. */
    internal var netzGesperrt = false

    private fun cacheDatei(adresse: HttpUrl): java.io.File? {
        val ordner = cacheOrdner ?: return null
        val schluessel = "$benutzername|" + adresse.newBuilder().removeAllQueryParameters("jwt").build().toString()
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(schluessel.toByteArray()).joinToString("") { "%02x".format(it) }
        return java.io.File(ordner, "api/${hash.take(2)}/$hash")
    }

    private fun cacheSchreiben(adresse: HttpUrl, gesamt: Int?, text: String) {
        val f = cacheDatei(adresse) ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.writeText("${gesamt ?: -1}\n$text")
            if (Math.random() < 0.02) cacheAufraeumen()
        }
    }

    private fun cacheLesen(adresse: HttpUrl): Pair<Int?, String>? {
        val f = cacheDatei(adresse)?.takeIf { it.exists() } ?: return null
        val inhalt = runCatching { f.readText() }.getOrNull() ?: return null
        val gesamt = inhalt.substringBefore('\n').toIntOrNull()?.takeIf { it >= 0 }
        return gesamt to inhalt.substringAfter('\n')
    }

    /** Hoechstens 100 MB: die aeltesten Eintraege gehen zuerst. */
    private fun cacheAufraeumen() {
        val dateien = java.io.File(cacheOrdner ?: return, "api").walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }.toList()
        var summe = dateien.sumOf { it.length() }
        for (f in dateien) { if (summe <= 100L * 1024 * 1024) break; summe -= f.length(); f.delete() }
    }

    fun cacheLeeren() { cacheOrdner?.let { java.io.File(it, "api").deleteRecursively() } }

    @Volatile private var access: String? = null

    /**
     * Zufaellige Kennung dieser Installation, einmal erzeugt (UUID v4, SecureRandom) und gespeichert; verraet nichts vom Geraet.
     * Mobile Access ersetzt damit beim erneuten Koppeln den alten Eintrag; Gramps Web ignoriert den Header.
     */
    val geraetekennung: String
        get() = ablage.getString(K_GERAET, null)?.takeIf { it.isNotBlank() }
            ?: java.util.UUID.randomUUID().toString().also { ablage.putString(K_GERAET, it) }

    var basisUrl: String
        get() = ablage.getString(K_BASIS, "").orEmpty()
        private set(value) = ablage.putString(K_BASIS, value)

    var benutzername: String
        get() = ablage.getString(K_BENUTZER, "").orEmpty()
        private set(value) = ablage.putString(K_BENUTZER, value)

    /** Zuletzt ueber OIDC angemeldet: der Benutzername stammt dann vom Anbieter und gehoert nicht ins Anmeldefeld. */
    var perOidc: Boolean
        get() = ablage.getBoolean(K_OIDC, false)
        private set(value) = ablage.putBoolean(K_OIDC, value)

    /** Vorschlag fuer das Feld Benutzername der Anmeldemaske. */
    val namensvorschlag: String get() = if (perOidc) "" else benutzername

    private var refresh: String?
        get() = ablage.getString(K_REFRESH, null)
        set(value) = ablage.putString(K_REFRESH, value)

    /** Gibt es eine gespeicherte Anmeldung, mit der die App ohne Passwort starten kann? */
    val hatAnmeldung: Boolean get() = basisUrl.isNotEmpty() && !refresh.isNullOrEmpty()

    private val eigenerServer: HttpUrl? get() = basisUrl.toHttpUrlOrNull()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain -> mitToken(chain) })
        .build()

    private fun mitToken(chain: Interceptor.Chain): Response {
        val anfrage = chain.request()
        if (netzGesperrt) throw IOException("Netz gesperrt (Test)")
        if (anfrage.url.scheme == "http" && !Heimnetz.hostAufgeloest(anfrage.url.host)) throw KlartextAusserhalb()
        // Token nur an den eigenen Server: gleiches Schema, gleicher Host, gleicher Port
        val eigen = eigenerServer?.let { anfrage.url.scheme == it.scheme && anfrage.url.host == it.host && anfrage.url.port == it.port } == true
        val ohneToken = anfrage.header(KEIN_TOKEN) != null
        val gebaut = anfrage.newBuilder().removeHeader(KEIN_TOKEN).header("User-Agent", userAgent).apply {
            if (eigen && !ohneToken) access?.let { header("Authorization", "Bearer $it") }
        }.build()
        // Im Heimnetz steht die Verbindung sofort oder gar nicht (anderes WLAN, Dienst aus, Firewall): nicht 20 s warten
        val kette = if (Heimnetz.host(anfrage.url.host)) chain.withConnectTimeout(HEIMNETZ_VERBINDEN_SEKUNDEN, TimeUnit.SECONDS) else chain
        val antwort = kette.proceed(gebaut)
        if (antwort.code != 401 || !eigen || ohneToken) return antwort
        if (refresh.isNullOrEmpty()) {
            // Die Anmeldung ist schon verworfen (Refresh-Token abgelehnt, etwa bei einer Anfrage im Hintergrund):
            // jede weitere 401 heisst "neu anmelden", nicht "Serverfehler".
            antwort.close()
            throw AnmeldungAbgelaufen()
        }
        // Access-Token abgelaufen: einmal erneuern und wiederholen.
        antwort.close()
        erneuernBlockierend()
        return kette.proceed(gebaut.newBuilder().header("Authorization", "Bearer $access").build())
    }

    /**
     * Neues Access-Token mit dem Refresh-Token holen. Die Anmeldung wird nur verworfen, wenn der Server das Token
     * ablehnt ([ABGELEHNT]: abgelaufen, ungueltig, widerrufen, Konto weg). Bei 429 (der Server erlaubt eine Erneuerung
     * je Sekunde) wird nach 1 bis 2 Sekunden wiederholt, wie in der Web-Oberflaeche; andere Fehler (Server startet neu,
     * Proxy 502/503) gelten als voruebergehend: Token bleibt, die App arbeitet offline weiter.
     */
    @Synchronized
    private fun erneuernBlockierend() {
        var wiederholt = 0
        while (true) {
            val r = refresh ?: throw AnmeldungAbgelaufen()
            val anfrage = Request.Builder().url(url("/token/refresh/"))
                .header("Authorization", "Bearer $r").header(KEIN_TOKEN, "1")
                .post(ByteArray(0).toRequestBody(null)).build()
            http.newCall(anfrage).execute().use { a ->
                when {
                    a.isSuccessful -> {
                        val text = a.body?.string().orEmpty()
                        access = try {
                            GrampsJson.decodeFromString(Token.serializer(), text).access
                        } catch (e: kotlinx.serialization.SerializationException) {
                            throw UnerwarteteAntwort(anfrage.url.toString(), a.code, text, e)
                        }
                        return
                    }
                    a.code in ABGELEHNT -> {
                        refresh = null
                        throw AnmeldungAbgelaufen()
                    }
                    a.code == 429 && wiederholt < 2 -> Unit
                    else -> throw IOException("Token-Erneuerung voruebergehend nicht moeglich (HTTP ${a.code})")
                }
            }
            wiederholt++
            Thread.sleep(warten429())
        }
    }

    /** Nur fuer Tests verkuerzbar: Wartezeit vor einem neuen Versuch nach 429. */
    internal var warten429: () -> Long = { 1000L + kotlin.random.Random.nextLong(1000L) }

    // ── Anmeldung ────────────────────────────────────────────────────

    suspend fun anmelden(adresse: String, name: String, passwort: String) {
        val basis = normalisieren(adresse)
        basisUrl = basis
        val rumpf = buildJsonObject { put("username", name); put("password", passwort) }.toString()
        val token = senden(Request.Builder().url(url("/token/")).header(KEIN_TOKEN, "1").header("X-Device-Id", geraetekennung)
            .post(rumpf.toRequestBody(JSON_TYP)).build(), Token.serializer())
        access = token.access
        refresh = token.refresh
        benutzername = name
        perOidc = false
    }

    /**
     * Anbieter fuer die Anmeldung ueber OIDC. Server ohne OIDC (oder vor API 3.4) liefern `enabled = false` bzw. 404;
     * beides heisst: nur Passwort.
     */
    suspend fun oidcKonfig(adresse: String): OidcKonfig {
        val basis = normalisieren(adresse).toHttpUrlOrNull() ?: return OidcKonfig()
        val u = basis.newBuilder().addPathSegments("api/oidc/config/").build()
        return try {
            senden(Request.Builder().url(u).header(KEIN_TOKEN, "1").get().build(), OidcKonfig.serializer())
        } catch (e: ApiFehler) {
            OidcKonfig()
        }
    }

    /** Adresse, unter der die Anmeldung bei [anbieter] beginnt (die Seite des Anbieters oeffnet sich danach). */
    fun oidcStartUrl(adresse: String, anbieter: OidcAnbieter): String =
        anbieter.loginUrl.takeIf { it.startsWith("http") }
            ?: (normalisieren(adresse) + "/api/oidc/login/?provider=" + java.net.URLEncoder.encode(anbieter.id, "UTF-8"))

    /**
     * Nach der Anmeldung beim Anbieter leitet der Server auf `…/oidc/complete#code=…` um. Den Code (einmalig, kurz
     * gueltig) gegen Access- und Refresh-Token tauschen; ab API 3.21.
     */
    suspend fun oidcAnmelden(adresse: String, code: String, verifier: String? = null) {
        basisUrl = normalisieren(adresse)
        val rumpf = buildJsonObject {
            put("code", code)
            // Code fuer die App-Adresse: nur mit dem passenden PKCE-Verifier einloesbar
            if (verifier != null) put("code_verifier", verifier)
        }.toString()
        val token = senden(Request.Builder().url(url("/oidc/tokens/")).header(KEIN_TOKEN, "1")
            .post(rumpf.toRequestBody(JSON_TYP)).build(), Token.serializer())
        access = token.access
        refresh = token.refresh
        benutzername = ich().name
        perOidc = true
    }

    /**
     * Startadresse fuer die Anmeldung im Systembrowser: das Ergebnis geht an die App-Adresse [APP_RUECKSPRUNG]
     * (App Link von gwAnd), gebunden an die PKCE-Challenge.
     */
    fun oidcAppStartUrl(startUrl: String, challenge: String): String =
        startUrl.toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("redirect_uri", APP_RUECKSPRUNG)
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .build().toString()

    /**
     * Kann der Server das Ergebnis an die App schicken? Nur dann leitet er beim Start zum Anmeldedienst weiter. Ein
     * Server ohne diese Funktion lehnt die Parameter ab (422), einer ohne die App-Adresse in seiner Liste mit 400.
     */
    suspend fun oidcAppMoeglich(appStartUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            http.newBuilder().followRedirects(false).followSslRedirects(false).build()
                .newCall(Request.Builder().url(appStartUrl).header(KEIN_TOKEN, "1").get().build())
                .execute().use { it.code in 300..399 }
        }.getOrDefault(false)
    }

    /** Mit dem gespeicherten Refresh-Token ein frisches Access-Token holen (App-Start). */
    suspend fun fortsetzen() = withContext(Dispatchers.IO) { erneuernBlockierend() }

    fun abmelden() {
        access = null
        refresh = null
        cacheLeeren()
    }

    // ── Lesen ────────────────────────────────────────────────────────

    suspend fun metadaten(): Metadaten = holen("/metadata/", Metadaten.serializer()).also {
        apiVersion = it.api.version
        mobileAccessVersion = if (it.server.name == "api4gramps-desktop") it.server.version else ""
        desktopModus = it.server.name == "api4gramps-desktop"
        vorschlaegeAbrufbar = desktopModus && "proposals" in it.server.features
        nachschlagbar = !desktopModus || "lookup" in it.server.features
        faehigkeiten = it.server.features.toSet()
        fotoGrenze = if (desktopModus && it.server.maxUpload > 0) it.server.maxUpload else FOTO_GRENZE
    }

    /**
     * Groesste Bilddatei in Bytes: Mobile Access meldet sie in `server.max_upload`; ohne Angabe und mit Gramps Web 4 MiB.
     * Mobile Access schliesst bei einem groesseren Rumpf die Verbindung, ohne ihn zu lesen - deshalb vorher einhalten.
     */
    @Volatile var fotoGrenze: Long = FOTO_GRENZE

    /** Was der Server in `server.features` meldet (Mobile Access: "proposals", "lookup", spaeter z. B. "relations"). */
    @Volatile var faehigkeiten: Set<String> = emptySet()

    /**
     * Gramps Web kann alles; Mobile Access nur, was es unter diesem Namen meldet ("relations", "export", "bookmarks", "history").
     * Bericht, DNA, Zusammenfuehren und Loeschen haben dort noch keinen Namen und bleiben mit Desktop aus.
     */
    fun kann(faehigkeit: String): Boolean = !desktopModus || faehigkeit in faehigkeiten

    /** Mit Gramps Desktop ohne "bookmarks": gemerkte Personen nur auf diesem Geraet, je Server und Konto. */
    private val lesezeichenLokal: Boolean get() = !kann("bookmarks")
    private val kLesezeichen: String get() = "lesezeichen|$basisUrl|$benutzername"
    private fun lokaleLesezeichen(): List<String> = ablage.getString(kLesezeichen, null).orEmpty().split(',').filter { it.isNotBlank() }

    /** Orte, Quellen, Archive, Zitate lesbar: Gramps Web immer, Mobile Access ab "lookup" (davor 501). Den Verlauf hat Mobile Access nie. */
    @Volatile var nachschlagbar: Boolean = true

    /** Mobile Access ab Stufe 2: wartende Vorschlaege lassen sich abfragen (aeltere Versionen antworten 501). */
    @Volatile var vorschlaegeAbrufbar: Boolean = false

    suspend fun wartendeVorschlaege(): List<WartenderVorschlag> =
        if (!vorschlaegeAbrufbar) emptyList() else holen("/desktop/proposals/", ListSerializer(WartenderVorschlag.serializer()))

    /** Nur Mobile Access mit der Faehigkeit "lookat"; Gramps Web kennt den Pfad nicht. */
    val schauAbrufbar: Boolean get() = desktopModus && "lookat" in faehigkeiten

    suspend fun schauListe(): SchauListe =
        if (!schauAbrufbar) SchauListe() else holen("/desktop/lookat/", SchauListe.serializer())

    /**
     * Gegenueber ist die Erweiterung api4gramps-desktop in Gramps Desktop: Schreiben legt dort nur einen Vorschlag an, den der Besitzer
     * erst mit „Uebernehmen" in den Baum schreibt.
     */
    @Volatile var desktopModus: Boolean = false

    /** Version der Gramps Web API, sobald [metadaten] einmal geladen wurde (sonst leer). */
    @Volatile var apiVersion: String = ""

    /** Version von Mobile Access in Gramps Desktop, wie es sie meldet (ab 0.8.0); sonst leer. */
    @Volatile var mobileAccessVersion: String = ""

    /**
     * Abfragen ueber die Regel `MatchesQuery` (GOQL) statt des Parameters `gql`: GOQL gibt es ab API 3.23, `gql` faellt
     * mit 3.26 weg. Solange die Version unbekannt ist, bleibt es beim alten Weg.
     */
    val mitGoql: Boolean get() = versionMindestens(apiVersion, 3, 23)

    /** Filter "eines dieser Objekte" fuer Listenabfragen, je nach Server-Version. */
    private fun nachHandles(handles: List<String>): Pair<String, String> =
        if (mitGoql) "rules" to regel("MatchesQuery", "handle in [" + handles.joinToString(",") { "\"$it\"" } + "]")
        else "gql" to handles.joinToString(" or ") { "handle = \"$it\"" }

    suspend fun ich(): Benutzer = holen("/users/-/", Benutzer.serializer())

    suspend fun baeume(): List<Baum> = holen("/trees/", ListSerializer(Baum.serializer()))

    /** Einstellungen des eigenen Baums, z. B. `frontend.primaryColor`; leer, wenn der Betreiber nichts gesetzt hat. */
    suspend fun baumEinstellungen(): Map<String, String> =
        holen("/trees/-/config", JsonObject.serializer()).mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap()

    /** Personenliste fuer Auswahl und Suche, nach Namen sortiert. Mit [suche] ueber die Regel `SearchName`. */
    suspend fun personen(suche: String, seite: Int, groesse: Int = 50): Seite<GrampsPerson> {
        val p = mutableMapOf(
            "page" to "$seite", "pagesize" to "$groesse", "sort" to "name", "profile" to "self", "locale" to sprache,
            "keys" to LISTE_FELDER,
        )
        if (suche.isNotBlank()) p["rules"] = namensuche(suche)
        val (gesamt, liste) = sendenMitKopf(Request.Builder().url(url("/people/", p)).get().build(),
            ListSerializer(GrampsPerson.serializer()))
        return Seite(liste, seite, groesse, gesamt ?: liste.size)
    }

    suspend fun person(handle: String): GrampsPerson =
        holen("/people/$handle", GrampsPerson.serializer(), mapOf("profile" to "all", "extend" to "all", "locale" to sprache))

    /** Vorfahren samt Mittelperson ueber [generationen] Generationen, jede mit ihrer Elternfamilie. */
    // Mit [farbdaten] (Faecher mit Farbschema) kommen wie in Gramps Web (views/treeChartDefinitions.js:53) die Ereignisse
    // dazu und die Felder aus [FARB_FELDER]; Mobile Access kennt `extend` als Liste und `keys` ebenso.
    suspend fun vorfahren(grampsId: String, generationen: Int, farbdaten: Boolean = false): List<GrampsPerson> = holen(
        "/people/", ListSerializer(GrampsPerson.serializer()), mapOf(
            "rules" to regel("IsLessThanNthGenerationAncestorOf", grampsId, "${generationen + 1}"),
            "profile" to "self", "extend" to erweitern("primary_parent_family", farbdaten), "keys" to felder(farbdaten), "locale" to sprache,
        ),
    )

    private fun erweitern(grund: String, farbdaten: Boolean) = if (farbdaten) "$grund,event_ref_list" else grund
    private fun felder(farbdaten: Boolean) = if (farbdaten) "$LISTE_FELDER,extended,$FARB_FELDER" else "$LISTE_FELDER,extended"

    /** Nachkommen ohne die Mittelperson ueber [generationen] Generationen, jede mit ihren Partnerfamilien. */
    // Anders als bei den Vorfahren zaehlt die Regel die Person selbst nicht mit: N=1 sind die Kinder.
    suspend fun nachkommen(grampsId: String, generationen: Int, farbdaten: Boolean = false): List<GrampsPerson> = if (generationen <= 0) emptyList() else holen(
        "/people/", ListSerializer(GrampsPerson.serializer()), mapOf(
            "rules" to regel("IsLessThanNthGenerationDescendantOf", grampsId, "$generationen"),
            "profile" to "self", "extend" to erweitern("family_list", farbdaten), "keys" to felder(farbdaten), "locale" to sprache,
        ),
    )

    /**
     * Die Personen des Lebensspannen-Diagramms in einer Abfrage, wie Gramps Web sie stellt (views/treeChartDefinitions.js:53-86,
     * 504-507): Vorfahren samt Mittelperson ODER Nachkommen, je mit Ereignissen, Elternfamilie und Partnerfamilien. Gramps Web
     * fragt die Nachkommen mit dem Wert 2 ab und zeichnet davon nur die Kinder; hier 1, das sind genau die Kinder.
     * Mobile Access kennt die Verknuepfung "or" und `extend` als Liste seit seinen ersten Baumabfragen.
     */
    suspend fun spannenPersonen(grampsId: String, generationen: Int): List<GrampsPerson> = holen(
        "/people/", ListSerializer(GrampsPerson.serializer()), mapOf(
            "rules" to buildJsonObject {
                put("function", "or")
                put("rules", JsonArray(listOf(
                    buildJsonObject { put("name", "IsLessThanNthGenerationAncestorOf"); put("values", JsonArray(listOf(JsonPrimitive(grampsId), JsonPrimitive("${generationen + 1}")))) },
                    buildJsonObject { put("name", "IsLessThanNthGenerationDescendantOf"); put("values", JsonArray(listOf(JsonPrimitive(grampsId), JsonPrimitive("1")))) },
                )))
            }.toString(),
            "profile" to "self", "extend" to "event_ref_list,primary_parent_family,family_list",
            "keys" to "$LISTE_FELDER,extended,event_ref_list,birth_ref_index,death_ref_index", "locale" to sprache,
        ),
    )

    /**
     * Ab Gramps Web API 3.27 gibt es die schnelle Regel `ConnectionPathBetween`; davor nur `RelationshipPathBetween`
     * (Gramps Web: components/GrampsjsPersonRelationship.js:15-17, `hasConnectionRule`).
     */
    val mitVerbindungsregel: Boolean get() = versionMindestens(apiVersion, 3, 27)

    /**
     * Beziehungsdiagramm: alle Personen bis zum Trennungsgrad [grad] um die Person, wie Gramps Web sie holt
     * (views/treeChartDefinitions.js:421-433): Regel `DegreesOfSeparation [grampsId, grad]`, dazu Elternfamilie,
     * Partnerfamilien und alle Elternfamilien (`parent_family_list`, fuer Adoptiveltern). Die Ereignisse, die Gramps Web
     * mit abfragt (`event_ref_list`), braucht die Karte hier nicht.
     *
     * Mit Gramps Desktop nur bei kann("connections") - der Name ist vorlaeufig. Der Server muss dafuer koennen:
     * die Regeln `DegreesOfSeparation [grampsId, grad]` und, je nach gemeldeter API-Version, `ConnectionPathBetween
     * [id1, id2, "1"|"0"]` (ab 3.27) oder `RelationshipPathBetween [id1, id2]`, jeweils in der Form
     * `{"function":"or","rules":[…]}`; dazu `extend=primary_parent_family,family_list,parent_family_list`, das je Person
     * `extended.primary_parent_family`, `extended.families` und `extended.parent_families` als ganze Familien liefert
     * (mit `father_handle`, `mother_handle`, `child_ref_list` samt `frel`/`mrel`), und `keys` samt `profile=self`.
     */
    suspend fun beziehungPersonen(grampsId: String, grad: Int): List<GrampsPerson> =
        beziehungAbfrage("DegreesOfSeparation", JsonPrimitive(grampsId), JsonPrimitive(grad))

    /**
     * Die Personen auf den Ketten zwischen zwei Personen (components/GrampsjsConnectionChart.js:34-46, `connectionRule`):
     * `ConnectionPathBetween [id1, id2, "1"|"0"]`, mit [nurBlut] nur ueber Blutsverwandte; vor API 3.27
     * `RelationshipPathBetween [id1, id2]` (kennt [nurBlut] nicht). ConnectionPathBetween antwortet leer, wenn nichts die
     * beiden verbindet; RelationshipPathBetween liefert dann nur die beiden Personen selbst.
     */
    suspend fun verbindungPersonen(grampsId1: String, grampsId2: String, nurBlut: Boolean): List<GrampsPerson> =
        if (mitVerbindungsregel) beziehungAbfrage("ConnectionPathBetween", JsonPrimitive(grampsId1), JsonPrimitive(grampsId2), JsonPrimitive(if (nurBlut) "1" else "0"))
        else beziehungAbfrage("RelationshipPathBetween", JsonPrimitive(grampsId1), JsonPrimitive(grampsId2))

    private suspend fun beziehungAbfrage(regel: String, vararg werte: JsonPrimitive): List<GrampsPerson> = holen(
        "/people/", ListSerializer(GrampsPerson.serializer()), mapOf(
            "rules" to beziehungRegel(regel, *werte),
            "profile" to "self", "extend" to "primary_parent_family,family_list,parent_family_list",
            "keys" to "$LISTE_FELDER,extended", "locale" to sprache,
        ),
    )

    /**
     * Ereignisse der Familien (Heiraten) nach Handle, nur Art und Datum: Gramps Web fragt
     * `/events/?handles=…&keys=handle,type,date` (components/GrampsjsLifespanChart.js:156-180). Mobile Access wertet `handles`
     * nicht aus und gaebe alle Ereignisse zurueck; dort darum der Filter nach Handle, den es von den Zitaten her kennt.
     */
    suspend fun familienEreignisse(handles: Collection<String>): Map<String, Ereignis> {
        if (handles.isEmpty()) return emptyMap()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/events/", ListSerializer(Ereignis.serializer()), mapOf(
                if (desktopModus) nachHandles(teil) else "handles" to teil.joinToString(","),
                "keys" to "handle,type,date",
            ))
        }.associateBy { it.handle }
    }

    /** Mehrere Personen nach Handle in einer Abfrage (Abfragesprache von Gramps Web). */
    suspend fun personenNachHandle(handles: Collection<String>, mitFamilien: Boolean = false, farbdaten: Boolean = false): List<GrampsPerson> {
        if (handles.isEmpty()) return emptyList()
        val ergebnis = mutableListOf<GrampsPerson>()
        for (teil in handles.distinct().chunked(40)) {
            val p = mutableMapOf(
                nachHandles(teil),
                "profile" to "self", "keys" to if (mitFamilien || farbdaten) felder(farbdaten) else LISTE_FELDER, "locale" to sprache,
                "pagesize" to "${teil.size}",
            )
            listOfNotNull("family_list".takeIf { mitFamilien }, "event_ref_list".takeIf { farbdaten }).takeIf { it.isNotEmpty() }
                ?.let { p["extend"] = it.joinToString(",") }
            ergebnis += holen("/people/", ListSerializer(GrampsPerson.serializer()), p)
        }
        return ergebnis
    }

    suspend fun personNachId(grampsId: String): GrampsPerson? = holen(
        "/people/", ListSerializer(GrampsPerson.serializer()),
        mapOf("gramps_id" to grampsId, "profile" to "self", "keys" to LISTE_FELDER, "locale" to sprache),
    ).firstOrNull()

    /** Familien in aufbereiteter Form (Heirat, Eltern, Kinder) nach Handle. */
    suspend fun familienProfile(handles: Collection<String>): List<FamilienProfil> {
        if (handles.isEmpty()) return emptyList()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/families/", ListSerializer(Familienzeile.serializer()), mapOf(
                nachHandles(teil), "profile" to "self", "keys" to "handle,profile", "locale" to sprache,
            )).mapNotNull { it.profile }
        }
    }

    /** Ereignisse nach Handle samt ihren Zitaten (fuer den Reiter Quellen im Profil). */
    suspend fun ereignisZitate(handles: Collection<String>): List<String> {
        if (handles.isEmpty()) return emptyList()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/events/", ListSerializer(Ereigniszitate.serializer()), mapOf(
                nachHandles(teil), "keys" to "handle,citation_list",
            )).flatMap { it.zitate }
        }
    }

    suspend fun zeitleiste(handle: String): List<ZeitleistenEintrag> =
        holen("/people/$handle/timeline", ListSerializer(ZeitleistenEintrag.serializer()), mapOf("locale" to sprache))

    /**
     * Ereignisse an bestimmten Tagen (Monat, Tag), jedes Jahr. Je Monat eine Abfrage mit der Datumsmaske "Stern/Monat/Stern":
     * die Suchsprache GQL prueft jedes Ereignis einzeln und brauchte fuer 14 Tage ueber eine Minute, die Maske eine Sekunde.
     */
    suspend fun ereignisseAnTagen(tage: List<Pair<Int, Int>>): List<Ereignis> {
        if (tage.isEmpty()) return emptyList()
        val gesucht = tage.toSet()
        return tage.map { it.first }.distinct().flatMap { monat ->
            holen("/events/", ListSerializer(Ereignis.serializer()), mapOf(
                "dates" to "*/$monat/*", "profile" to "all", "keys" to "handle,gramps_id,type,date,private,profile", "locale" to sprache,
            ))
        }.filter { (it.date.monat to it.date.tag) in gesucht }.distinctBy { it.handle }
    }

    suspend fun zuletztGeaendert(anzahl: Int = 10): List<GrampsPerson> = holen(
        "/people/", ListSerializer(GrampsPerson.serializer()),
        mapOf("sort" to "-change", "page" to "1", "pagesize" to "$anzahl", "profile" to "self", "keys" to LISTE_FELDER, "locale" to sprache),
    )

    suspend fun lesezeichen(): List<String> =
        if (lesezeichenLokal) lokaleLesezeichen() else holen("/bookmarks/people", ListSerializer(kotlinx.serialization.serializer<String>()))

    suspend fun lesezeichenSetzen(handle: String, an: Boolean) {
        if (lesezeichenLokal) {
            val l = lokaleLesezeichen().filter { it != handle } + (if (an) listOf(handle) else emptyList())
            ablage.putString(kLesezeichen, l.joinToString(","))
            return
        }
        lesezeichenAmServer(handle, an)
    }

    private suspend fun lesezeichenAmServer(handle: String, an: Boolean) = withContext(Dispatchers.IO) {
        val anfrage = Request.Builder().url(url("/bookmarks/people/$handle")).apply {
            if (an) put(ByteArray(0).toRequestBody(null)) else delete()
        }.build()
        http.newCall(anfrage).execute().use { a ->
            if (!a.isSuccessful) a.body?.string().orEmpty().let { throw ApiFehler(a.code, meldung(it), anfrage.url.toString(), it) }
        }
    }

    /**
     * Seitenweise Liste einer Objektart; mit [suche] ueber die Abfragesprache des Servers: ab API 3.23 GOQL
     * (`like(feld, '%text%')`, Feld [goqlFeld]), sonst Gramps QL (`feld ~ "text"`, Feld [suchfeld]).
     */
    private suspend fun <T> liste(pfad: String, s: KSerializer<T>, seite: Int, groesse: Int, sort: String, suchfeld: String?, suche: String, extra: Map<String, String> = emptyMap(), goqlFeld: String? = suchfeld): Seite<T> {
        val p = mutableMapOf("page" to "$seite", "pagesize" to "$groesse", "sort" to sort, "locale" to sprache) + extra
        // Anfuehrungszeichen und Platzhalter aus der Eingabe entfernen: sie gehoeren nicht zum gesuchten Text
        val text = suche.trim().replace(Regex("[\"'%_\\\\]"), "")
        val mitSuche = when {
            suchfeld == null || text.isEmpty() -> p
            mitGoql -> p + ("rules" to regel("MatchesQuery", "like($goqlFeld, '%$text%')"))
            else -> p + ("gql" to "$suchfeld ~ \"$text\"")
        }
        val (gesamt, eintraege) = sendenMitKopf(Request.Builder().url(url(pfad, mitSuche)).get().build(), ListSerializer(s))
        return Seite(eintraege, seite, groesse, gesamt ?: eintraege.size)
    }

    // ── Suche über alles, Listen, Detailseiten (wie Gramps Web) ─────

    /** Volltextsuche über die gewählten Objektarten (leer: alle), mit Profil für die Anzeige; Gesamtzahl aus X-Total-Count. */
    suspend fun suche(text: String, arten: Collection<String>, seite: Int, groesse: Int = 20): Seite<Suchtreffer> {
        val p = mapOf(
            "query" to de.bgghome.gwand.daten.Suche.anfrage(text), "locale" to sprache, "profile" to "all",
            "page" to "$seite", "pagesize" to "$groesse",
            "type" to arten.ifEmpty { de.bgghome.gwand.daten.Suche.ARTEN.map { it.first } }.joinToString(","),
        )
        val (gesamt, liste) = sendenMitKopf(Request.Builder().url(url("/search/", p)).get().build(), ListSerializer(Suchtreffer.serializer()))
        return Seite(liste, seite, groesse, gesamt ?: liste.size)
    }

    private suspend fun <T> objektliste(pfad: String, s: KSerializer<T>, art: de.bgghome.gwand.daten.Listenart, filter: de.bgghome.gwand.daten.Listenfilter,
                                        seite: Int, groesse: Int, extra: Map<String, String>): Seite<T> {
        val p = mutableMapOf("page" to "$seite", "pagesize" to "$groesse", "sort" to de.bgghome.gwand.daten.Listen.sortierung(art, filter), "locale" to sprache) + extra
        val mitRegeln = de.bgghome.gwand.daten.Listen.regeln(art, filter)?.let { p + ("rules" to it) } ?: p
        val (gesamt, eintraege) = sendenMitKopf(Request.Builder().url(url(pfad, mitRegeln)).get().build(), ListSerializer(s))
        return Seite(eintraege, seite, groesse, gesamt ?: eintraege.size)
    }

    suspend fun ereignisListe(filter: de.bgghome.gwand.daten.Listenfilter, seite: Int, groesse: Int = 60): Seite<EreignisVoll> =
        objektliste("/events/", EreignisVoll.serializer(), de.bgghome.gwand.daten.Listenart.Ereignisse, filter, seite, groesse,
            mapOf("profile" to "participants", "keys" to "handle,gramps_id,type,description,place,private,change,profile,extended", "extend" to "tag_list"))

    suspend fun familienListe(filter: de.bgghome.gwand.daten.Listenfilter, seite: Int, groesse: Int = 60): Seite<FamilieVoll> =
        objektliste("/families/", FamilieVoll.serializer(), de.bgghome.gwand.daten.Listenart.Familien, filter, seite, groesse,
            mapOf("profile" to "self", "keys" to "handle,gramps_id,private,change,profile,extended", "extend" to "tag_list"))

    suspend fun notizenListe(filter: de.bgghome.gwand.daten.Listenfilter, seite: Int, groesse: Int = 60): Seite<NotizVoll> =
        objektliste("/notes/", NotizVoll.serializer(), de.bgghome.gwand.daten.Listenart.Notizen, filter, seite, groesse,
            mapOf("keys" to "handle,gramps_id,type,text,private,change,extended", "extend" to "tag_list"))

    private val voll get() = mapOf("profile" to "all", "extend" to "all", "locale" to sprache)

    suspend fun ereignisVoll(handle: String): EreignisVoll = holen("/events/$handle", EreignisVoll.serializer(), voll)
    suspend fun familieVoll(handle: String): FamilieVoll = holen("/families/$handle", FamilieVoll.serializer(), voll)
    suspend fun notizVoll(handle: String): NotizVoll = holen("/notes/$handle", NotizVoll.serializer(), voll)
    suspend fun zitatVoll(handle: String): ZitatVoll = holen("/citations/$handle", ZitatVoll.serializer(), voll)

    suspend fun schlagworte(): List<Schlagwort> = holen("/tags/", ListSerializer(Schlagwort.serializer()))

    /** Grundnamen einer Typliste ("note_types", "family_relation_types" …), englisch. */
    suspend fun standardTypen(name: String): List<String> = holen("/types/default/$name", ListSerializer(kotlinx.serialization.serializer<String>()))

    suspend fun medien(seite: Int, groesse: Int = 60): Seite<Medium> =
        liste("/media/", Medium.serializer(), seite, groesse, "-change", null, "", mapOf("keys" to "handle,gramps_id,desc,mime,path,private"))

    suspend fun notiz(handle: String): Notiz = holen("/notes/$handle", Notiz.serializer())

    suspend fun medium(handle: String): Medium =
        holen("/media/$handle", Medium.serializer(), mapOf("profile" to "all", "locale" to sprache))

    suspend fun orte(suche: String, seite: Int, groesse: Int = 60): Seite<Ort> =
        liste("/places/", Ort.serializer(), seite, groesse, "title", "title", suche, mapOf("profile" to "self"), goqlFeld = "name.value")

    suspend fun ort(handle: String): Ort = holen("/places/$handle", Ort.serializer(), mapOf("profile" to "all", "locale" to sprache))

    suspend fun quellen(suche: String, seite: Int, groesse: Int = 60): Seite<Quelle> =
        liste("/sources/", Quelle.serializer(), seite, groesse, "title", "title", suche)

    suspend fun quelle(handle: String): Quelle =
        holen("/sources/$handle", Quelle.serializer(), mapOf("profile" to "all", "extend" to "all", "locale" to sprache))

    suspend fun archive(suche: String, seite: Int, groesse: Int = 60): Seite<Archiv> =
        liste("/repositories/", Archiv.serializer(), seite, groesse, "name", "name", suche)

    suspend fun archiv(handle: String): Archiv =
        holen("/repositories/$handle", Archiv.serializer(), mapOf("backlinks" to "true", "locale" to sprache))

    /** Alle Blogbeitraege, nur Kopfdaten zum Sortieren (Gramps Web sortiert ebenso selbst, die API kann nicht nach dem Attribut sortieren). */
    suspend fun blogKoepfe(): List<Quelle> = holen("/sources/", ListSerializer(Quelle.serializer()),
        mapOf("rules" to de.bgghome.gwand.daten.Blog.REGELN, "keys" to "handle,gramps_id,attribute_list,change,private"))

    /** Blogbeitraege vollstaendig: Notizen und Bilder ueber extend=all. */
    suspend fun blogBeitraege(handles: Collection<String>): List<Quelle> {
        if (handles.isEmpty()) return emptyList()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/sources/", ListSerializer(Quelle.serializer()), mapOf(nachHandles(teil), "locale" to sprache, "profile" to "all", "extend" to "all"))
        }
    }

    suspend fun quellenNachHandle(handles: Collection<String>): List<Quelle> {
        if (handles.isEmpty()) return emptyList()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/sources/", ListSerializer(Quelle.serializer()), mapOf(nachHandles(teil), "locale" to sprache))
        }
    }

    suspend fun zitate(handles: Collection<String>): List<Zitat> {
        if (handles.isEmpty()) return emptyList()
        return handles.distinct().chunked(40).flatMap { teil ->
            holen("/citations/", ListSerializer(Zitat.serializer()), mapOf(
                nachHandles(teil), "profile" to "self", "locale" to sprache,
            ))
        }
    }

    /** Uebersetzung der englischen Grundnamen einer Typenliste (`repository_types`, `place_types` …) in die App-Sprache. */
    suspend fun typen(art: String): Map<String, String> =
        holen("/types/default/$art/map", JsonObject.serializer(), mapOf("locale" to sprache))
            .mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }.toMap()

    /** Volles Bild (Datei) eines Mediums; der Bildlader haengt das Token an. */
    fun dateiUrl(medium: String): String = url("/media/$medium/file").toString()

    suspend fun verwandtschaft(von: String, zu: String): Verwandtschaft =
        holen("/relations/$von/$zu", Verwandtschaft.serializer(), mapOf("locale" to sprache))

    /** Vorschaubild eines Mediums; der Bildlader haengt das Token an. Mit [rect] der Ausschnitt (z. B. ein Gesicht). */
    fun bildUrl(medium: String, rect: List<Int>?, groesse: Int = 200): String {
        val ganz = rect == null || rect.size != 4 || rect == listOf(0, 0, 100, 100)
        val pfad = if (ganz) "/media/$medium/thumbnail/$groesse"
        else "/media/$medium/cropped/${rect!![0]}/${rect[1]}/${rect[2]}/${rect[3]}/thumbnail/$groesse"
        return url(pfad).newBuilder().addQueryParameter("square", "true").build().toString()
    }

    /**
     * Adresse der Person in Gramps Web (zum Teilen und fuer "Im Browser oeffnen").
     * Mit Gramps Desktop leer: Mobile Access hat keine Webseiten, ein Link auf das Heimnetz hilft niemandem.
     */
    fun webUrl(grampsId: String): String = if (desktopModus) "" else "$basisUrl/person/$grampsId"

    // ── Schreiben ────────────────────────────────────────────────────
    //
    // Neue Objekte gehen gebuendelt an /objects/ (ein Vorgang; der Server vergibt Gramps-IDs und traegt bei neuen
    // Familien die Verweise in den Personen nach). Aenderungen holen das Objekt frisch, pruefen den Aenderungszeitpunkt
    // gegen den Stand beim Oeffnen des Dialogs und schicken das ganze Objekt zurueck - nur die geaenderten Felder sind
    // anders, alles Uebrige bleibt, wie der Server es geliefert hat.

    /** Ein Objekt in der Form, die PUT zurueckerwartet (ohne profile/extend). [art] ist der Pfad: people, events … */
    suspend fun roh(art: String, handle: String): JsonObject = holen("/$art/$handle", JsonObject.serializer())

    /**
     * Objekt aendern: frisch holen, [stand] (Feld `change` beim Oeffnen) pruefen, [aendern] anwenden, zuruecksenden.
     * @throws Konflikt wenn jemand anderes das Objekt inzwischen geaendert hat
     */
    suspend fun aendern(art: String, handle: String, stand: Long? = null, aendern: (JsonObject) -> JsonObject): JsonObject {
        val alt = roh(art, handle)
        if (stand != null && (alt["change"] as? JsonPrimitive)?.content?.toLongOrNull() != stand) throw Konflikt()
        val neu = aendern(alt)
        if (neu == alt) return alt
        senden(Request.Builder().url(url("/$art/$handle")).put(neu.toString().toRequestBody(JSON_TYP)).build(), kotlinx.serialization.json.JsonElement.serializer())
        return neu
    }

    /** Mehrere neue Objekte in einem Vorgang; Handles vergibt der Client ([neuesHandle]), damit sie sich verweisen koennen. */
    suspend fun anlegen(objekte: List<JsonObject>): List<Angelegt> {
        if (objekte.isEmpty()) return emptyList()
        val antwort = senden(Request.Builder().url(url("/objects/")).post(JsonArray(objekte).toString().toRequestBody(JSON_TYP)).build(), JsonArray.serializer())
        return antwort.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if ((o["type"] as? JsonPrimitive)?.content != "add") return@mapNotNull null
            val neu = o["new"] as? JsonObject
            Angelegt(
                handle = (o["handle"] as? JsonPrimitive)?.content.orEmpty(),
                klasse = (o["_class"] as? JsonPrimitive)?.content.orEmpty(),
                grampsId = (neu?.get("gramps_id") as? JsonPrimitive)?.content.orEmpty(),
            )
        }
    }

    suspend fun loeschen(art: String, handle: String) {
        senden(Request.Builder().url(url("/$art/$handle")).delete().build(), kotlinx.serialization.json.JsonElement.serializer())
    }

    /** Wer auf ein Objekt verweist (Klasse to Handles). */
    suspend fun verweiseAuf(art: String, handle: String): Map<String, List<String>> {
        val o = holen("/$art/$handle", JsonObject.serializer(), mapOf("backlinks" to "true", "keys" to "backlinks"))
        val b = o["backlinks"] as? JsonObject ?: return emptyMap()
        return b.mapValues { (_, v) -> (v as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content } }
    }

    /**
     * Foto mit Gramps Desktop (Mobile Access ab "media_upload"): Bild, Person, Beschreibung und Hauptbild in einer
     * Anfrage an `/api/desktop/media/`. Dort wartet es als Vorschlag, bis der Besitzer es uebernimmt; ein Medien-Handle
     * gibt es bis dahin nicht. Ergebnis: Kennung des Vorschlags. Die Beschreibung darf hoechstens 500 Zeichen haben.
     * @throws FotoZuGross wenn das Bild groesser als [fotoGrenze] ist (nichts wird gesendet)
     */
    suspend fun desktopFoto(person: String, daten: ByteArray, mime: String, beschreibung: String, hauptbild: Boolean): String {
        if (daten.size > fotoGrenze) throw FotoZuGross(fotoGrenze)
        val parameter = buildMap {
            put("person", person)
            put("primary", if (hauptbild) "1" else "0")
            beschreibung.trim().take(DESKTOP_FOTO_TEXT).takeIf { it.isNotEmpty() }?.let { put("desc", it) }
        }
        val antwort = senden(Request.Builder().url(url("/desktop/media/", parameter)).post(daten.toRequestBody(mime.toMediaType())).build(), JsonObject.serializer())
        return (antwort["proposal"] as? JsonPrimitive)?.content.orEmpty()
    }

    /** Bild hochladen; der Server legt dafuer ein Medienobjekt an. Ergebnis: dessen Handle. */
    suspend fun hochladen(daten: ByteArray, mime: String): String {
        val antwort = senden(Request.Builder().url(url("/media/")).post(daten.toRequestBody(mime.toMediaType())).build(), JsonArray.serializer())
        return antwort.mapNotNull { it as? JsonObject }.firstOrNull { (it["_class"] as? JsonPrimitive)?.content == "Media" }
            ?.let { (it["handle"] as? JsonPrimitive)?.content } ?: throw ApiFehler(500, "kein Medienobjekt angelegt")
    }

    /** Vom Server erkannte Gesichter eines Bildes: je links, oben, rechts, unten in Prozent. */
    suspend fun gesichter(medium: String): List<List<Double>> =
        holen("/media/$medium/face_detection", ListSerializer(ListSerializer(kotlinx.serialization.serializer<Double>())))

    /** Personen, die auf ein Bild verweisen, mit ihren Medienverweisen (fuer die Ausschnitte). */
    suspend fun personenMitBild(medium: String): List<GrampsPerson> =
        personenNachHandle(verweiseAuf("media", medium)["person"].orEmpty())

    /** Texterkennung eines Bildes starten (Hintergrundaufgabe); Ergebnis: Aufgaben-ID. */
    suspend fun texterkennungStarten(medium: String, sprache: String): String {
        val antwort = senden(Request.Builder().url(url("/media/$medium/ocr", mapOf("lang" to sprache, "format" to "string")))
            .post(ByteArray(0).toRequestBody(null)).build(), JsonObject.serializer())
        return ((antwort["task"] as? JsonObject)?.get("id") as? JsonPrimitive)?.content ?: throw ApiFehler(500, "keine Aufgabe")
    }

    suspend fun aufgabe(id: String): Aufgabe = holen("/tasks/$id", Aufgabe.serializer())

    // ── Verlauf, Rueckgaengig, Zusammenfuehren ───────────────────────

    /** Aenderungsverlauf des Baums, neueste zuerst; Klasse "Reference" sind interne Verweis-Eintraege. */
    suspend fun verlauf(seite: Int, groesse: Int = 30): Seite<Vorgang> {
        val (gesamt, liste) = sendenMitKopf(Request.Builder().url(url("/transactions/history/",
            mapOf("page" to "$seite", "pagesize" to "$groesse", "sort" to "-id"))).get().build(), ListSerializer(Vorgang.serializer()))
        return Seite(liste, seite, groesse, gesamt ?: liste.size)
    }

    /** Verlauf eines Objekts ([klasse] "Person", "Family" …), aelteste zuerst. */
    suspend fun objektVerlauf(klasse: String, handle: String): List<Aenderung> =
        holen("/transactions/history/objects/$klasse/$handle", ListSerializer(Aenderung.serializer()))

    suspend fun rueckgaengigPruefen(vorgang: Int): RueckgaengigPruefung =
        holen("/transactions/history/$vorgang/undo", RueckgaengigPruefung.serializer())

    /** Vorgang zuruecknehmen (Hintergrundaufgabe, ohne Zwang: scheitert bei Konflikten). Ergebnis: Aufgaben-ID oder null, wenn sofort erledigt. */
    suspend fun rueckgaengig(vorgang: Int): String? {
        val antwort = senden(Request.Builder().url(url("/transactions/history/$vorgang/undo")).post(ByteArray(0).toRequestBody(null)).build(),
            kotlinx.serialization.json.JsonElement.serializer())
        return (((antwort as? JsonObject)?.get("task") as? JsonObject)?.get("id") as? JsonPrimitive)?.content
    }

    /** Auf eine Hintergrundaufgabe warten (hoechstens [sekunden]); Ergebnis: die fertige Aufgabe. */
    suspend fun warten(aufgabe: String, sekunden: Int = 120): Aufgabe {
        repeat(sekunden) {
            val a = aufgabe(aufgabe)
            if (a.fertig || a.fehlgeschlagen) return a
            kotlinx.coroutines.delay(1000)
        }
        throw ApiFehler(504, "Aufgabe dauert zu lange")
    }

    /** Zwei Personen zusammenfuehren: [bleibt] uebernimmt die Angaben von [geht], [geht] wird geloescht. */
    suspend fun zusammenfuehren(bleibt: String, geht: String) {
        senden(Request.Builder().url(url("/people/$bleibt/merge/$geht")).post("""{"family_merger":true}""".toRequestBody(JSON_TYP)).build(),
            kotlinx.serialization.json.JsonElement.serializer())
    }

    // ── Verwandtschaft, Export, Berichte, DNA, Chat ──────────────────

    /** Alle Verwandtschaftswege zwischen zwei Personen (Bezeichnung und gemeinsame Vorfahren). */
    suspend fun verwandtschaftsWege(von: String, zu: String): List<VerwandtschaftWeg> =
        holen("/relations/$von/$zu/all", ListSerializer(VerwandtschaftWeg.serializer()), mapOf("locale" to sprache))

    suspend fun berichte(): List<Bericht> = holen("/reports/", ListSerializer(Bericht.serializer()), mapOf("locale" to sprache))

    /** Stammbaum exportieren ([format] z. B. "ged", "ged7", "gramps"); der Server erzeugt die Datei im Hintergrund. */
    suspend fun export(format: String): Datei = dateiAuftrag(url("/exporters/$format/file"), "stammbaum.$format")

    /** Bericht als PDF fuer eine Person (Gramps-ID). */
    suspend fun bericht(id: String, grampsId: String, name: String): Datei {
        val optionen = buildJsonObject { put("off", "pdf"); put("pid", grampsId); put("papers", "A4") }.toString()
        return dateiAuftrag(url("/reports/$id/file", mapOf("options" to optionen, "locale" to sprache)), "$name.pdf")
    }

    /** Auftrag abschicken, auf die Hintergrundaufgabe warten, Datei holen. */
    private suspend fun dateiAuftrag(adresse: HttpUrl, ersatzname: String): Datei {
        val antwort = senden(Request.Builder().url(adresse).post(ByteArray(0).toRequestBody(null)).build(), JsonObject.serializer())
        val aufgabe = ((antwort["task"] as? JsonObject)?.get("id") as? JsonPrimitive)?.content
        val ergebnis = if (aufgabe != null) {
            val a = warten(aufgabe, 300)
            if (!a.fertig) throw ApiFehler(500, a.info.ifBlank { "Aufgabe fehlgeschlagen" })
            GrampsJson.parseToJsonElement(a.ergebnisRoh ?: "{}") as JsonObject
        } else antwort
        val pfad = (ergebnis["url"] as? JsonPrimitive)?.content ?: throw ApiFehler(500, "keine Datei")
        val name = (ergebnis["file_name"] as? JsonPrimitive)?.content ?: ersatzname
        val basis = basisUrl.toHttpUrlOrNull() ?: throw IOException("Keine Serveradresse")
        return withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(basis.newBuilder().encodedPath(pfad.substringBefore('?')).build()).get().build()).execute().use { a ->
                if (!a.isSuccessful) throw ApiFehler(a.code, "Datei")
                Datei(name, a.header("Content-Type")?.substringBefore(';') ?: "application/octet-stream", a.body!!.bytes())
            }
        }
    }

    /** Die Datei eines Mediums (Dokument, PDF …) mit dem Anmelde-Token laden. */
    suspend fun mediumLaden(m: Medium): Datei = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url("/media/${m.handle}/file")).get().build()).execute().use { a ->
            if (!a.isSuccessful) throw ApiFehler(a.code, m.dateiname)
            Datei(m.dateiname, m.mime.ifBlank { a.header("Content-Type")?.substringBefore(';') ?: "application/octet-stream" }, a.body!!.bytes())
        }
    }

    suspend fun dnaTreffer(person: String): List<DnaTreffer> =
        holen("/people/$person/dna/matches", ListSerializer(DnaTreffer.serializer()), mapOf("locale" to sprache))

    /** Segmentdaten (Tabelle eines Testanbieters) vom Server lesen lassen, ohne etwas zu speichern; leer = nichts erkannt. */
    suspend fun dnaVorschau(rohdaten: String): List<DnaSegment> {
        val rumpf = buildJsonObject { put("string", rohdaten) }.toString()
        return senden(Request.Builder().url(url("/parsers/dna-match")).post(rumpf.toRequestBody(JSON_TYP)).build(), ListSerializer(DnaSegment.serializer()))
    }

    /** Y-DNA-Haplogruppe aus dem Attribut "Y-DNA" der Person; ohne Attribut kommt ein leeres Ergebnis. */
    suspend fun ydna(person: String): YDna = holen("/people/$person/ydna", YDna.serializer(), mapOf("locale" to sprache))

    /** Frage an den KI-Assistenten des Servers; [verlauf] als (Rolle, Text). Ergebnis: Antworttext. */
    suspend fun chat(frage: String, verlauf: List<Pair<String, String>>): String {
        val rumpf = buildJsonObject {
            put("query", frage)
            put("history", JsonArray(verlauf.map { (rolle, text) -> buildJsonObject { put("role", rolle); put("message", text) } }))
        }.toString()
        val a = senden(Request.Builder().url(url("/chat/")).post(rumpf.toRequestBody(JSON_TYP)).build(), JsonObject.serializer())
        return (a["response"] as? JsonPrimitive)?.content ?: a.toString()
    }

    suspend fun ereignisTypen(): List<String> = holen("/types/default/event_types", ListSerializer(kotlinx.serialization.serializer<String>()))

    // ── Technik ──────────────────────────────────────────────────────

    /** Sprache der aufbereiteten Texte (Ereignistypen, Verwandtschaft, Alter). */
    var sprache: String = "de"

    private fun url(pfad: String, parameter: Map<String, String> = emptyMap()): HttpUrl {
        val basis = basisUrl.toHttpUrlOrNull() ?: throw IOException("Keine Serveradresse")
        return basis.newBuilder().addPathSegments("api" + pfad.trimEnd('/')).apply {
            if (pfad.endsWith("/")) addPathSegment("")
            parameter.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
    }

    private suspend fun <T> holen(pfad: String, s: KSerializer<T>, parameter: Map<String, String> = emptyMap()): T =
        senden(Request.Builder().url(url(pfad, parameter)).get().build(), s)

    private suspend fun <T> senden(anfrage: Request, s: KSerializer<T>): T = sendenMitKopf(anfrage, s).second

    private suspend fun <T> sendenMitKopf(anfrage: Request, s: KSerializer<T>): Pair<Int?, T> = withContext(Dispatchers.IO) {
        val lesen = anfrage.method == "GET"
        try {
            http.newCall(anfrage.newBuilder().header("Accept", "application/json").build()).execute().use { a ->
                val text = a.body?.string().orEmpty()
                if (!a.isSuccessful) throw ApiFehler(a.code, meldung(text), anfrage.url.toString(), text)
                val gesamt = a.header("X-Total-Count")?.toIntOrNull()
                val daten = try {
                    GrampsJson.decodeFromString(s, text)
                } catch (e: kotlinx.serialization.SerializationException) {
                    throw UnerwarteteAntwort(anfrage.url.toString(), a.code, text, e)
                }
                val ergebnis = gesamt to daten
                if (lesen) { cacheSchreiben(anfrage.url, gesamt, text); offline(false) }
                ergebnis
            }
        } catch (e: IOException) {
            // Nur echte Netzfehler fallen auf den Cache zurueck - keine Antworten des Servers, keine abgelaufene Anmeldung.
            if (!lesen || e is ApiFehler || e is AnmeldungAbgelaufen || e is KlartextAusserhalb) throw e
            val (gesamt, text) = cacheLesen(anfrage.url) ?: throw e
            offline(true)
            gesamt to GrampsJson.decodeFromString(s, text)
        }
    }

    /** Fehlertext aus der Antwort: JSON-Meldung der API, bei einer HTML-Seite (Fehler 500 von Flask) nur deren Titel. */
    private fun meldung(text: String): String = if (text.trimStart().startsWith("<")) {
        Regex("<title>\\s*(.*?)\\s*</title>", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.take(300) ?: "HTML"
    } else runCatching {
        val o = Json.parseToJsonElement(text) as JsonObject
        ((o["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.content
            ?: (o["message"] as? JsonPrimitive)?.content ?: text
    }.getOrDefault(text).take(300)

    companion object {
        /** Bilder gehen mit hoechstens 4 MiB hinaus, wenn der Server keine eigene Grenze meldet. */
        const val FOTO_GRENZE = 4L * 1024 * 1024
        /** Laengste Beschreibung, die Mobile Access zu einem Foto annimmt. */
        const val DESKTOP_FOTO_TEXT = 500
        private const val K_BASIS = "basisUrl"
        private const val K_GERAET = "geraetekennung"
        private const val HEIMNETZ_VERBINDEN_SEKUNDEN = 5
        private const val K_BENUTZER = "benutzer"
        private const val K_REFRESH = "refreshToken"
        /**
         * Antworten von `/token/refresh/`, bei denen das Refresh-Token endgueltig nicht mehr gilt: 401 (abgelaufen,
         * widerrufen, Konto nicht gefunden; flask-jwt-extended), 403 (Passwort geaendert oder Konto gesperrt; Gramps Web
         * API), 422 (ungueltiges Token; flask-jwt-extended). Die Web-Oberflaeche meldet bei 403 und 422 ab.
         */
        private val ABGELEHNT = setOf(401, 403, 422)
        private const val K_OIDC = "perOidc"
        /** Ruecksprung der Anmeldung im Systembrowser; die Domain bestaetigt gwAnd per /.well-known/assetlinks.json. */
        const val APP_RUECKSPRUNG = "https://gwand.bgg-home.de/oidc/complete"
        /** Interner Kopf: diese Anfrage ohne Access-Token senden (Anmeldung, Erneuern). Geht nie ans Netz. */
        private const val KEIN_TOKEN = "X-Gwand-Ohne-Token"
        private val JSON_TYP = "application/json".toMediaType()
        const val LISTE_FELDER = "handle,gramps_id,gender,private,media_list,parent_family_list,family_list,change,profile"
        /** Was die Farbschemata des Faechers ueber die Liste hinaus lesen (Gramps Web, charts/FanChart.js:23-88). */
        const val FARB_FELDER = "event_ref_list,note_list,birth_ref_index,death_ref_index,primary_name,alternate_names"

        /** Eine einzelne Filterregel als `rules`-Parameter. */
        /**
         * Namenssuche: SearchName prueft den ganzen Text gegen je ein Namensfeld, "Heinrich Falkenrath" traefe so nie.
         * Daher je Wort eine Regel, verknuepft mit "and" (Filter von Gramps, wie Gramps Web und Mobile Access sie annehmen).
         */
        fun namensuche(suche: String): String {
            val woerter = suche.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (woerter.size <= 1) return regel("SearchName", suche.trim())
            return buildJsonObject {
                put("function", "and")
                put("rules", JsonArray(woerter.map { w -> buildJsonObject { put("name", "SearchName"); put("values", JsonArray(listOf(JsonPrimitive(w)))) } }))
            }.toString()
        }

        /** Regel des Beziehungsdiagramms in der Form, in der Gramps Web sie schickt: `{"function":"or","rules":[{name, values}]}`. */
        fun beziehungRegel(name: String, vararg werte: JsonPrimitive): String = buildJsonObject {
            put("function", "or")
            put("rules", JsonArray(listOf(buildJsonObject {
                put("name", name)
                put("values", JsonArray(werte.toList()))
            })))
        }.toString()

        fun regel(name: String, vararg werte: String): String = buildJsonObject {
            put("rules", JsonArray(listOf(buildJsonObject {
                put("name", name)
                put("values", JsonArray(werte.map { JsonPrimitive(it) }))
            })))
        }.toString()

        /** "192.168.1.5:5000/" -> "http://…" im Heimnetz, sonst https://; ohne Pfad am Ende. */
        fun normalisieren(eingabe: String): String {
            var u = eingabe.trim().trimEnd('/')
            if (u.isEmpty()) return ""
            if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) {
                val host = u.substringBefore('/').substringBefore(':')
                u = (if (Heimnetz.host(host)) "http://" else "https://") + u
            }
            u = u.substringBefore('#').substringBefore('?').substringBefore("/api").trimEnd('/')
            // Aus dem Browser kopierte Seite (…/person/I0044, …/login): auf die Adresse des Servers kuerzen.
            val schema = u.substringBefore("://") + "://"
            val teile = u.removePrefix(schema).split('/')
            val seite = teile.indexOfFirst { it.lowercase() in FRONTEND_SEITEN }
            return if (seite > 0) schema + teile.take(seite).joinToString("/") else u
        }

        /** Erste Pfadteile der Seiten des Gramps-Web-Frontends (aus dessen Code), nicht Teil der Serveradresse. */
        private val FRONTEND_SEITEN = setOf(
            "people", "person", "families", "family", "events", "event", "places", "place", "sources", "source",
            "citations", "citation", "repositories", "repository", "notes", "note", "media", "medium", "tree", "map",
            "blog", "search", "settings", "tasks", "task", "bookmarks", "recent", "dna", "ydna", "chat", "reports",
            "report", "export", "login", "register", "firstrun",
        )
    }
}

/** Ist [version] (z. B. "3.25.2" oder "v3.25.2") mindestens [major].[minor]? Unlesbar: nein. */
fun versionMindestens(version: String, major: Int, minor: Int): Boolean {
    val teile = version.trim().removePrefix("v").split('.', '-', '+').mapNotNull { it.toIntOrNull() }
    val ma = teile.getOrNull(0) ?: return false
    val mi = teile.getOrNull(1) ?: 0
    return ma > major || (ma == major && mi >= minor)
}
