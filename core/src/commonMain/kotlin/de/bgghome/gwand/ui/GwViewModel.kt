package de.bgghome.gwand.ui

import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.daten.Baumbedarf
import de.bgghome.gwand.daten.FaecherFarbe
import de.bgghome.gwand.daten.FaecherWerte
import de.bgghome.gwand.daten.Lebensspannen
import de.bgghome.gwand.daten.Beziehung
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.bgghome.gwand.api.AnmeldungAbgelaufen
import de.bgghome.gwand.api.ApiFehler
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.api.GwClient
import de.bgghome.gwand.api.KlartextAusserhalb
import de.bgghome.gwand.api.UnerwarteteAntwort
import de.bgghome.gwand.api.heimnetzNichtErreichbar
import de.bgghome.gwand.api.ohneEigeneAdresse
import de.bgghome.gwand.api.verbindungGescheitert
import de.bgghome.gwand.api.Medium
import de.bgghome.gwand.daten.Anzeige
import de.bgghome.gwand.daten.BaumBau
import de.bgghome.gwand.daten.Geschwister
import de.bgghome.gwand.daten.Jahrestage
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.bookmark_added
import de.bgghome.gwand.res.bookmark_removed
import de.bgghome.gwand.res.error_api
import de.bgghome.gwand.res.error_unexpected
import de.bgghome.gwand.res.error_save_server
import de.bgghome.gwand.res.error_oidc_version
import de.bgghome.gwand.res.oidc_account_not_active
import de.bgghome.gwand.res.oidc_expired
import de.bgghome.gwand.res.oidc_failed
import de.bgghome.gwand.res.error_cleartext
import de.bgghome.gwand.res.photo_too_large
import de.bgghome.gwand.res.error_expired
import de.bgghome.gwand.res.error_home_unreachable
import de.bgghome.gwand.res.error_login
import de.bgghome.gwand.res.error_network
import de.bgghome.gwand.res.error_unreachable
import de.bgghome.gwand.res.error_version
import de.bgghome.gwand.res.link_not_found
import de.bgghome.gwand.res.note_link_unsupported
import de.bgghome.gwand.res.no_start_person
import de.bgghome.gwand.res.start_person_saved
import de.bgghome.webtrees.nativ.api.EventJson
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.webtrees.nativ.data.Ablage
import de.bgghome.webtrees.nativ.ui.LinkState
import de.bgghome.webtrees.nativ.ui.ViewerItem
import de.bgghome.webtrees.nativ.ui.ViewerSource
import de.bgghome.webtrees.nativ.ui.ViewerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import java.io.IOException
import java.time.LocalDate

/**
 * Was das ViewModel von der Plattform braucht: den Client, eine Ablage fuer kleine Einstellungen und die zwei
 * Handgriffe, die nur die Plattform kann (Text teilen, Adresse im Browser oeffnen).
 */
class GwPlattform(
    val client: GwClient,
    val einstellungen: Ablage,
    val versionName: String,
    val teilen: (titel: String, text: String) -> Unit = { _, _ -> },
    val oeffnen: (url: String) -> Unit = {},
    /** Taegliche Erinnerung an Jahrestage (Android: WorkManager und Benachrichtigung); der Desktop kann das nicht. */
    val kannErinnern: Boolean = false,
    val erinnerungSetzen: (Boolean) -> Unit = {},
    /** Datei (Export, Bericht) oeffnen oder mit anderen Apps teilen. */
    val dateiOeffnen: (datei: de.bgghome.gwand.api.Datei, teilen: Boolean) -> Unit = { _, _ -> },
    /** Beim Abmelden: Sitzungen des OIDC-Anmeldefensters (Cookies) loeschen. */
    val anmeldedatenVergessen: () -> Unit = {},
    /** QR-Code von Gramps Desktop scannen (Android: Kamera); null = geht hier nicht, der Knopf fehlt dann. */
    val qrScannen: (() -> Unit)? = null,
)

/**
 * Das ViewModel von gwAnd. Haelt den Zustand und spricht ueber [GwClient] mit Gramps Web. Antworten kommen nur an,
 * wenn sie noch zum Zustand passen (eine neue Suche verwirft die alte, ein neuer Baum den alten, ein anderes Profil
 * das vorige).
 */
class GwViewModel(internal val plattform: GwPlattform) : ViewModel() {

    internal val client = plattform.client
    private val ablage = plattform.einstellungen
    internal val anzeige = Anzeige(
        bild = { p -> p.medien.firstOrNull { !it.private }?.let { client.bildUrl(it.ref, it.rect) } },
        web = client::webUrl,
    )
    private val bau = BaumBau(anzeige)

    /**
     * Der Zustand vor der Anmeldung mit allem, was in der Ablage gemerkt ist. Auch nach dem Abmelden und nach einer
     * abgelaufenen Anmeldung: sonst gaelten bis zum naechsten Start der App wieder die Vorgaben.
     */
    private fun anfangszustand() = Zustand(
        adresse = client.basisUrl, benutzername = client.namensvorschlag, version = plattform.versionName,
        zeigeGeschwister = ablage.getBoolean(K_GESCHWISTER, true), zeigeCousins = ablage.getBoolean(K_COUSINS, true),
        zeigeCousinPartner = ablage.getBoolean(K_COUSINPARTNER, true),
        nurLebende = ablage.getBoolean(K_NURLEBENDE, false),
        darstellung = Darstellung.entries.firstOrNull { it.name == ablage.getString(K_DARSTELLUNG, null) } ?: Darstellung.Klassisch,
        ahnenGenerationen = (ablage.getString(K_AHNEN, null)?.toIntOrNull() ?: 4).coerceIn(2, 6), nachkommenGenerationen = (ablage.getString(K_NACHKOMMEN, null)?.toIntOrNull() ?: 2).coerceIn(0, 4),
        kannErinnern = plattform.kannErinnern, erinnerung = ablage.getBoolean(K_ERINNERUNG, false),
        baumArt = BaumArt.entries.firstOrNull { it.name == ablage.getString(K_BAUMART, null) } ?: BaumArt.Sanduhr,
        faecherZweiWege = ablage.getBoolean(K_ZWEIWEGE, false),
        beziehungGrad = (ablage.getString(K_GRAD, null)?.toIntOrNull() ?: Beziehung.GRAD_VORGABE).coerceIn(Beziehung.GRAD_MIN, Beziehung.GRAD_MAX),
        spannenGenerationen = (ablage.getString(K_SPANNEN, null)?.toIntOrNull() ?: Lebensspannen.GENERATIONEN_VORGABE)
            .coerceIn(Lebensspannen.GENERATIONEN_MIN, Lebensspannen.GENERATIONEN_MAX),
    )

    internal val zustand = MutableStateFlow(anfangszustand())
    val state: StateFlow<Zustand> = zustand

    /** Netz fuer alles, was ein Ladevorgang nicht selbst abfaengt: eine Meldung statt eines Absturzes. */
    internal val sicher = CoroutineExceptionHandler { _, e ->
        zustand.update { it.copy(fehlerDialog = FehlerDialog(ohneEigeneAdresse(e.message ?: e::class.simpleName.orEmpty()), details(e))) }
    }

    private var baumJob: Job? = null
    /** Alle geladenen Vorfahren der aktuellen Mitte (roh): astweises Aufklappen legt neue dazu und baut die Ahnentafel neu. */
    private var vorfahrenRoh: List<GrampsPerson> = emptyList()
    private var sucheJob: Job? = null
    private var profilJob: Job? = null
    private var nachschlagJob: Job? = null
    /** Ein geteilter Link, der vor der Anmeldung kam: nach dem Laden oeffnen. */
    private var wartenderLink: String? = null

    init {
        client.offline = { aus -> if (zustand.value.offline != aus) zustand.update { it.copy(offline = aus) } }
        start()
    }

    // ── Sitzung ──────────────────────────────────────────────────────

    private fun start() {
        if (!client.hatAnmeldung) {
            zustand.update { it.copy(bildschirm = Bildschirm.Anmeldung) }
            oidcPruefen(client.basisUrl)
            return
        }
        viewModelScope.launch(sicher) {
            try {
                try {
                    client.fortsetzen()
                } catch (e: IOException) {
                    // Ohne Netz trotzdem starten, mit dem zuletzt geladenen Stand; eine abgelaufene Anmeldung zaehlt nicht dazu.
                    if (e is AnmeldungAbgelaufen || e is ApiFehler) throw e
                    zustand.update { it.copy(offline = true) }
                }
                nachAnmeldung()
            } catch (e: Exception) {
                zustand.update { it.copy(bildschirm = Bildschirm.Anmeldung, fehler = text(e)) }
                oidcPruefen(client.basisUrl)
            }
        }
    }

    fun anmelden(adresse: String, name: String, passwort: String) {
        if (zustand.value.beschaeftigt) return
        zustand.update { it.copy(beschaeftigt = true, fehler = null, adresse = adresse, benutzername = name) }
        viewModelScope.launch(sicher) {
            try {
                client.anmelden(adresse, name.trim(), passwort)
                nachAnmeldung()
            } catch (e: Exception) {
                val grund = text(e)
                zustand.update { it.copy(beschaeftigt = false, fehler = getString(Res.string.error_login, grund)) }
            }
        }
    }

    /** Verbinden-Link aus dem QR-Code von api4gramps-desktop: nur vormerken, [verbindenBestaetigen] meldet an. */
    fun verbindenLink(link: String) {
        val anfrage = de.bgghome.gwand.api.verbindungAusLink(link) ?: return
        zustand.update { it.copy(verbinden = anfrage) }
    }

    val kannQr: Boolean get() = plattform.qrScannen != null
    fun qrScannen() { plattform.qrScannen?.invoke() }

    fun verbindenAbbrechen() = zustand.update { it.copy(verbinden = null) }

    fun verbindenBestaetigen() {
        val a = zustand.value.verbinden ?: return
        zustand.update { it.copy(verbinden = null) }
        // Eine bestehende Anmeldung (anderer Server) sauber beenden, damit kein alter Stand stehen bleibt
        if (zustand.value.bildschirm != Bildschirm.Anmeldung) abmelden()
        anmelden(a.url, "gwand", a.code)
    }

    private var oidcJob: Job? = null

    /** Nach einer Eingabe der Serveradresse (kurz verzoegert) nachsehen, ob der Server OIDC anbietet. */
    fun oidcPruefen(adresse: String) {
        oidcJob?.cancel()
        if (adresse.isBlank()) { zustand.update { it.copy(oidc = null) }; return }
        oidcJob = viewModelScope.launch {
            kotlinx.coroutines.delay(600)
            val k = runCatching { client.oidcKonfig(adresse) }.getOrNull()?.takeIf { it.enabled && it.providers.isNotEmpty() }
            zustand.update { it.copy(oidc = k) }
        }
    }

    /**
     * Anmeldung ueber einen Anbieter. Kann der Server das Ergebnis an die App schicken, laeuft sie im Systembrowser
     * (Passwortmanager, Passkeys, auch Google); sonst wie bisher im eingebetteten Anmeldefenster.
     */
    fun oidcStarten(adresse: String, anbieter: de.bgghome.gwand.api.OidcAnbieter) {
        if (zustand.value.beschaeftigt) return
        val start = client.oidcStartUrl(adresse, anbieter)
        val name = anbieter.name.ifBlank { anbieter.id }
        zustand.update { it.copy(fehler = null, adresse = adresse, beschaeftigt = true) }
        viewModelScope.launch(sicher) {
            val verifier = de.bgghome.gwand.api.Pkce.verifier()
            val appStart = client.oidcAppStartUrl(start, de.bgghome.gwand.api.Pkce.challenge(verifier))
            if (client.oidcAppMoeglich(appStart)) {
                // Merken, falls Android die App waehrend der Anmeldung im Browser beendet
                ablage.putString(K_OIDC_VERIFIER, verifier)
                ablage.putString(K_OIDC_ADRESSE, adresse)
                zustand.update { it.copy(beschaeftigt = false) }
                plattform.oeffnen(appStart)
            } else {
                zustand.update { it.copy(beschaeftigt = false, oidcFenster = OidcFenster(start, name)) }
            }
        }
    }

    /** Ruecksprung aus dem Systembrowser ueber den App Link (Code oder Fehler in der Adresse). */
    fun oidcAppRuecksprung(url: String) {
        val (code, fehler) = oidcRuecksprung(url, APP_HOSTS) ?: return
        val verifier = ablage.getString(K_OIDC_VERIFIER, null)
        val adresse = ablage.getString(K_OIDC_ADRESSE, null)
        ablage.putString(K_OIDC_VERIFIER, null)
        ablage.putString(K_OIDC_ADRESSE, null)
        if (zustand.value.bildschirm == Bildschirm.Haupt) return
        if (verifier == null || adresse == null) {
            viewModelScope.launch(sicher) { zustand.update { it.copy(fehler = getString(Res.string.error_login, getString(Res.string.oidc_expired))) } }
            return
        }
        zustand.update { it.copy(adresse = adresse) }
        oidcErgebnis(code, fehler, verifier)
    }

    /** Ergebnis des Anmeldefensters: ein Code zum Eintauschen, ein Fehler oder (beides null) abgebrochen. */
    fun oidcErgebnis(code: String?, fehler: String?, verifier: String? = null) {
        val adresse = zustand.value.adresse
        zustand.update { it.copy(oidcFenster = null) }
        when {
            code != null -> {
                zustand.update { it.copy(beschaeftigt = true, fehler = null) }
                viewModelScope.launch(sicher) {
                    try {
                        client.oidcAnmelden(adresse, code, verifier)
                        zustand.update { it.copy(benutzername = client.benutzername) }
                        nachAnmeldung()
                    } catch (e: Exception) {
                        zustand.update { it.copy(beschaeftigt = false, fehler = getString(Res.string.error_login, text(e))) }
                    }
                }
            }
            fehler != null -> viewModelScope.launch(sicher) {
                val grund = when (fehler) {
                    OIDC_ALT -> getString(Res.string.error_oidc_version)
                    OIDC_KLARTEXT -> getString(Res.string.error_cleartext)
                    "account_not_active" -> getString(Res.string.oidc_account_not_active)
                    "login_failed" -> getString(Res.string.oidc_failed)
                    else -> fehler
                }
                zustand.update { it.copy(fehler = getString(Res.string.error_login, grund)) }
            }
        }
    }

    private suspend fun nachAnmeldung() {
        val meta = client.metadaten()
        if (!meta.api.version.startsWith("3.")) {
            client.abmelden()
            zustand.update { it.copy(bildschirm = Bildschirm.Anmeldung, beschaeftigt = false, fehler = getString(Res.string.error_version, meta.api.version)) }
            return
        }
        val konto = runCatching { client.ich() }.getOrNull()
        val einstellungen = runCatching { client.baumEinstellungen() }.getOrDefault(emptyMap())
        val farben = runCatching { Baumfarben.aus(einstellungen) }.getOrDefault(Baumfarben())
        val start = ablage.getString(schluessel("start"), null) ?: meta.startperson
        zustand.update {
            it.copy(
                bildschirm = Bildschirm.Haupt, beschaeftigt = false, fehler = null, konto = konto,
                baumName = meta.database.name, farben = farben, adresse = client.basisUrl, startperson = start,
                chatMoeglich = meta.server.chat, mitDesktop = client.desktopModus, blutFilter = client.mitVerbindungsregel, nachschlagbar = client.nachschlagbar, faehigkeiten = client.faehigkeiten, fotoGrenze = client.fotoGrenze, apiVersion = client.apiVersion, mobileAccessVersion = client.mobileAccessVersion,
                startNotizHandle = einstellungen["frontend.homePageNote"]?.ifBlank { null },
                startBildHandle = einstellungen["frontend.homePageImage"]?.ifBlank { null }, startNotiz = null,
            )
        }
        viewModelScope.launch(sicher) { typenLaden() }
        startseiteLaden()
        if (start != null) baumLaden(start) else {
            zustand.update { it.copy(meldung = getString(Res.string.no_start_person), bereich = Bereich.Personen) }
            suchen("")
        }
        wartenderLink?.let { wartenderLink = null; linkOeffnen(it) }
    }

    fun abmelden() {
        client.abmelden()
        plattform.anmeldedatenVergessen()
        baumJob?.cancel(); profilJob?.cancel(); allesSucheJob?.cancel(); detailJob?.cancel(); filterdatenJob?.cancel(); filterdatenJob = null
        zustand.update { anfangszustand().copy(bildschirm = Bildschirm.Anmeldung) }
        oidcPruefen(client.basisUrl)
    }

    fun bereich(b: Bereich) {
        zustand.update { it.copy(bereich = b, ausgewaehlt = null, detailVorProfil = null, detailStapel = emptyList(), detailStapelVorProfil = emptyList()) }
        when (b) {
            Bereich.Start -> startseiteLaden()
            Bereich.Personen -> if (zustand.value.treffer.isEmpty()) suchen(zustand.value.suche)
            Bereich.Fotos -> if (zustand.value.fotos.isEmpty()) weitereFotos()
            Bereich.Mehr -> if (zustand.value.orte.isEmpty() && zustand.value.quellenListe.isEmpty() && zustand.value.archive.isEmpty()) nachschlagen(zustand.value.nachschlagart, "")
            Bereich.Baum -> {}
        }
    }

    /** Zurueck: Betrachter, Detail, Profil, dann zum Baum. false = nichts mehr zu schliessen (App darf gehen). */
    fun zurueck(): Boolean {
        val s = zustand.value
        when {
            s.chat != null -> zustand.update { it.copy(chat = null) }
            s.dna != null -> zustand.update { it.copy(dna = if (s.dna.gewaehlt != null) s.dna.copy(gewaehlt = null) else null) }
            s.gesichter != null -> zustand.update { it.copy(gesichter = null) }
            s.pdf != null -> zustand.update { it.copy(pdf = null) }
            s.betrachter != null -> zustand.update { it.copy(betrachter = null) }
            s.detail != null -> detailSchliessen()
            s.profil != null -> profilZurueck()
            s.allesSuche != null -> zustand.update { it.copy(allesSuche = null) }
            s.ausgewaehlt != null -> zustand.update { it.copy(ausgewaehlt = null) }
            s.bereich != Bereich.Baum -> zustand.update { it.copy(bereich = Bereich.Baum) }
            s.baumVollbild -> zustand.update { it.copy(baumVollbild = false) }
            s.wurzelVerlauf.isNotEmpty() -> vorigeMitte()
            else -> return false
        }
        return true
    }

    fun kannZurueck(): Boolean = zustand.value.let { it.pdf != null || it.betrachter != null || it.detail != null || it.profil != null || it.ausgewaehlt != null || it.bereich != Bereich.Baum || it.baumVollbild || it.wurzelVerlauf.isNotEmpty() }

    // ── Baum ─────────────────────────────────────────────────────────

    /** Den Baum um [handle] laden: Vorfahren, Nachkommen, Partner, Heiraten und Geschwister. */
    fun baumLaden(handle: String) {
        baumJob?.cancel()
        // Gemerkte Art "Beziehung" an einem Gramps Desktop, das sie nicht kann: dort die Sanduhr. Und eine Verbindung der
        // Mittelperson mit sich selbst gibt es nicht.
        zustand.update {
            if (it.baumArt == BaumArt.Beziehung && !client.kann("connections")) it.copy(baumArt = BaumArt.Sanduhr, verbindung = null)
            else if (it.verbindung?.xref == handle) it.copy(verbindung = null) else it
        }
        val s = zustand.value
        // Je Diagrammart nur holen, was sie zeigt: der Vorfahrenbaum nichts unter der Mitte, der Nachkommenbaum nichts darueber
        val b = bedarf(s)
        zustand.update { it.copy(wurzel = handle, ahnentafel = null, nachkommen = null, geschwister = emptyMap(), baumFehler = false, faecherWerte = null, faecherFamilie = 0, lebensspannen = null, beziehung = null) }
        baumJob = viewModelScope.launch(sicher) {
            try {
                val wurzel = client.personenNachHandle(listOf(handle), mitFamilien = true, farbdaten = b.farbdaten).firstOrNull()
                if (wurzel == null) { mitteFehlt(handle); return@launch }
                if (b.spannen) { spannenLaden(handle, wurzel.grampsId, b.ahnen); return@launch }
                if (b.beziehung) { beziehungLaden(handle, wurzel.grampsId, s.verbindung, s.nurBlut, s.beziehungGrad); return@launch }
                var werte: Map<String, FaecherWerte>? = null
                val (vorfahren, tafel, baum) = coroutineScope {
                    val vorfahrenA = async { if (b.ahnen > 0) client.vorfahren(wurzel.grampsId, b.ahnen, b.farbdaten) else listOf(wurzel) }
                    val nachkommenA = async { if (b.familien) client.nachkommen(wurzel.grampsId, b.nachkommen, b.farbdaten) else emptyList() }
                    val unten = nachkommenA.await()
                    val alle = unten + wurzel
                    val partnerA = async { if (b.familien) client.personenNachHandle(BaumBau.fehlendePartner(alle), farbdaten = b.farbdaten) else emptyList() }
                    val heiratenA = async { if (b.familien) heiraten(BaumBau.familien(alle)) else emptyMap() }
                    val vorfahren = vorfahrenA.await()
                    val partner = partnerA.await()
                    if (b.farbdaten) werte = (vorfahren + alle + partner).associate { it.handle to FaecherWerte.aus(it) }
                    val unterhalb = if (b.familien) bau.nachkommen(wurzel, unten, partner, heiratenA.await())
                    else de.bgghome.webtrees.nativ.api.DescendantNode(anzeige.person(wurzel))
                    Triple(vorfahren, bau.ahnentafel(handle, vorfahren), unterhalb)
                }
                vorfahrenRoh = vorfahren
                zustand.update { if (it.wurzel == handle) it.copy(ahnentafel = tafel, nachkommen = baum, faecherWerte = werte) else it }
                if (b.geschwister) {
                    val geschwister = geschwisterLaden(tafel, vorfahren, s.zeigeCousins)
                    zustand.update { if (it.wurzel == handle) it.copy(geschwister = geschwister) else it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                zustand.update { if (it.wurzel == handle) it.copy(baumFehler = true) else it }
                fehlschlag(e)
            }
        }
    }

    /**
     * Lebensspannen wie in Gramps Web in zwei Schritten (components/GrampsjsLifespanChart.js:139-180): erst die Personen, dann
     * die Heiraten als Ereignisse der Familien. Das Diagramm steht schon nach dem ersten Schritt; scheitert der zweite oder
     * kann der Server ihn nicht (Mobile Access ohne "lookup": der Filter nach Handle kam dort mit dieser Faehigkeit), bleibt
     * es ohne Heirats-Markierungen.
     */
    private suspend fun spannenLaden(handle: String, grampsId: String, generationen: Int) {
        val personen = client.spannenPersonen(grampsId, generationen)
        val heute = java.time.LocalDate.now()
        zustand.update { if (it.wurzel == handle) it.copy(lebensspannen = Lebensspannen.bauen(handle, personen, generationen, emptyMap(), heute)) else it }
        if (!client.nachschlagbar) return
        val ereignisse = try {
            client.familienEreignisse(Lebensspannen.familienEreignisse(personen))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
        if (ereignisse.isNotEmpty()) {
            zustand.update { if (it.wurzel == handle) it.copy(lebensspannen = Lebensspannen.bauen(handle, personen, generationen, ereignisse, heute)) else it }
        }
    }

    /**
     * Beziehungsdiagramm: die Personen bis zum Trennungsgrad oder, mit einer zweiten Person, die Personen auf den Ketten
     * zwischen beiden (Gramps Web: views/treeChartDefinitions.js:421-433). Findet der Server fuer eine Verbindung niemanden,
     * bleibt der Plan leer und die Ansicht sagt "Keine Verbindung gefunden" (views/GrampsjsViewTree.js:571-579). Die Regel
     * RelationshipPathBetween (vor API 3.27) liefert die beiden Personen selbst auch dann, wenn nichts sie verbindet
     * (gramps/gen/filters/rules/person/_relationshippathbetween.py, init_list); darum zaehlt eine Antwort nur, wenn die
     * beiden darin ueber Eltern, Kinder und Partner zusammenhaengen.
     */
    private suspend fun beziehungLaden(handle: String, grampsId: String, zweite: Person?, nurBlut: Boolean, grad: Int) {
        val personen = if (zweite == null) client.beziehungPersonen(grampsId, grad) else {
            // Die Regel verlangt Gramps-IDs; die zweite Person kommt aus der Suche mit ihrem Handle
            val id2 = client.personenNachHandle(listOf(zweite.xref)).firstOrNull()?.grampsId
            if (id2.isNullOrEmpty()) emptyList() else client.verbindungPersonen(grampsId, id2, nurBlut)
        }
        val stand = if (personen.none { it.handle == handle } || (zweite != null && !Beziehung.verbunden(personen, handle, zweite.xref))) Beziehungsstand(null, emptyMap()) else {
            val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                Beziehung.bauen(personen, handle, de.bgghome.gwand.daten.Beziehungsmasse(de.bgghome.webtrees.nativ.ui.tree.TreeLayout.BOX_W.toDouble(), de.bgghome.webtrees.nativ.ui.tree.TreeLayout.BOX_H.toDouble()))
            }
            Beziehungsstand(plan, personen.associate { it.handle to anzeige.person(it) })
        }
        zustand.update { if (it.wurzel == handle) it.copy(beziehung = stand) else it }
    }

    /**
     * Die Person in der Mitte gibt es auf dem Server nicht mehr (geloescht oder Baum neu eingespielt): zur Startperson
     * wechseln; war sie selbst die Startperson, diese Wahl verwerfen - dann zeigt der Baum den Hinweis mit der Personensuche
     * statt endlos zu laden.
     */
    private fun mitteFehlt(handle: String) {
        val start = zustand.value.startperson
        if (start != null && start != handle) { baumLaden(start); return }
        if (start == handle) ablage.putString(schluessel("start"), null)
        zustand.update { if (it.wurzel == handle) it.copy(wurzel = null, startperson = null, wurzelVerlauf = emptyList()) else it }
    }

    private suspend fun heiraten(familien: Set<String>): Map<String, EventJson> =
        runCatching { client.familienProfile(familien) }.getOrDefault(emptyList())
            .filter { !it.marriage.leer }.associate { it.handle to Anzeige.ereignis(it.marriage)!! }

    private suspend fun geschwisterLaden(tafel: de.bgghome.webtrees.nativ.api.Pedigree, vorfahren: List<GrampsPerson>, cousins: Boolean) =
        runCatching {
            val handles = Geschwister.geschwisterHandles(tafel, vorfahren)
            if (handles.isEmpty()) return@runCatching emptyMap()
            val personen = mutableMapOf<String, GrampsPerson>()
            client.personenNachHandle(handles.values.flatten(), mitFamilien = true).forEach { personen[it.handle] = it }
            val zweite = client.personenNachHandle(Geschwister.zweiterSchritt(tafel, handles, personen, cousins), mitFamilien = true)
            zweite.forEach { personen[it.handle] = it }
            if (cousins) client.personenNachHandle(Geschwister.dritterSchritt(zweite, personen.keys)).forEach { personen[it.handle] = it }
            Geschwister.bauen(tafel, handles, personen, anzeige, cousins)
        }.getOrDefault(emptyMap())

    fun neuLaden() { zustand.value.wurzel?.let(::baumLaden); wartendeLaden(); schauLaden(); blogLaden() }

    /** Blogbeitraege fuer Startseite und „Mehr" (still: ohne Beitraege oder bei einem Fehler bleibt die Liste, wie sie ist). */
    fun blogLaden() {
        if (!client.kann("blog")) { if (zustand.value.blog.isNotEmpty()) zustand.update { it.copy(blog = emptyList()) }; return }
        viewModelScope.launch(sicher) {
            val liste = runCatching {
                val reihe = de.bgghome.gwand.daten.Blog.sortiert(client.blogKoepfe()).take(BLOG_HOECHSTENS).map { it.handle }
                val voll = client.blogBeitraege(reihe).associateBy { it.handle }
                reihe.mapNotNull { voll[it] }.filter { !it.private }
            }.getOrNull() ?: return@launch
            zustand.update { it.copy(blog = liste) }
        }
    }

    fun blogOeffnen(handle: String) {
        val b = zustand.value.blog.firstOrNull { it.handle == handle }
        if (b != null) zustand.update { it.copy(detail = Detail.BlogDetail(b), betrachter = null) }
        else detailLaden { Detail.BlogDetail(client.quelle(handle)) }
    }

    /** „Alle" auf der Startseite: Bereich „Mehr", Reiter Blog. */
    fun blogAlle() {
        bereich(Bereich.Mehr)
        nachschlagen(Nachschlagart.Blog, "")
    }

    /** Bilder eines Beitrags im Betrachter, ab dem angetippten. */
    fun blogBild(beitrag: de.bgghome.gwand.api.Quelle, index: Int) =
        betrachter(de.bgghome.gwand.daten.Blog.bilder(beitrag).map { it.first }, index, ViewerSource.Profile)

    /** Mit Gramps Desktop: wartende Vorschlaege holen (still; ohne Faehigkeit "proposals" bleibt die Liste leer). */
    fun wartendeLaden() {
        if (!client.vorschlaegeAbrufbar) { if (zustand.value.wartend.isNotEmpty()) zustand.update { it.copy(wartend = emptyList()) }; return }
        viewModelScope.launch(sicher) {
            val liste = runCatching { client.wartendeVorschlaege() }.getOrNull() ?: return@launch
            zustand.update { it.copy(wartend = liste) }
        }
    }

    /** Mit Gramps Desktop: die Liste „Schau dir das an" holen (still; ohne Faehigkeit "lookat" bleibt sie leer). */
    fun schauLaden() {
        if (!client.schauAbrufbar) { if (zustand.value.schau.isNotEmpty()) zustand.update { it.copy(schau = emptyList()) }; return }
        viewModelScope.launch(sicher) {
            val liste = runCatching { client.schauListe() }.getOrNull() ?: return@launch
            zustand.update { it.copy(schau = liste.eintraege) }
        }
    }

    /** Ein Eintrag der Liste oeffnet dieselbe Seite wie ein Suchtreffer dieser Art. */
    fun schauOeffnen(e: de.bgghome.gwand.api.SchauEintrag) = trefferOeffnen(de.bgghome.gwand.api.Suchtreffer(e.art, e.handle))

    fun waehlen(person: Person) = zustand.update { it.copy(ausgewaehlt = person) }

    fun auswahlSchliessen() = zustand.update { it.copy(ausgewaehlt = null) }

    fun inDieMitte(person: Person) = inDieMitte(person.xref)

    fun inDieMitte(handle: String) {
        allesSucheJob?.cancel(); detailJob?.cancel()
        zustand.update {
            val verlauf = it.wurzel?.takeIf { w -> w != handle }?.let { w -> (listOf(w) + it.wurzelVerlauf).take(30) } ?: it.wurzelVerlauf
            it.copy(ausgewaehlt = null, profil = null, profilVerlauf = emptyList(), bereich = Bereich.Baum, wurzelVerlauf = verlauf,
                // Aus Suche oder Detailseite heraus „Im Baum zeigen": nichts darf den Baum verdecken
                allesSuche = null, detail = null, detailVorProfil = null, detailStapel = emptyList(), detailStapelVorProfil = emptyList())
        }
        baumLaden(handle)
    }

    /** Zurueck zur vorigen Mittelperson. */
    fun vorigeMitte() {
        val vorige = zustand.value.wurzelVerlauf.firstOrNull() ?: return
        zustand.update { it.copy(wurzelVerlauf = it.wurzelVerlauf.drop(1)) }
        baumLaden(vorige)
    }

    /** Zur Startperson; die bisherige Mitte bleibt im Verlauf. */
    fun zurStartperson() { zustand.value.startperson?.let(::inDieMitte) }

    fun baumVollbild(an: Boolean) = zustand.update { it.copy(baumVollbild = an) }

    private fun bedarf(s: Zustand) = Baumbedarf.fuer(s.baumArt, s.ahnenGenerationen, s.nachkommenGenerationen, s.zeigeGeschwister, s.faecherZweiWege, s.faecherFarbe, s.spannenGenerationen)

    /** Zustand aendern und den Baum nur dann neu holen, wenn die neue Einstellung andere Daten braucht. */
    private fun baumEinstellung(aendern: (Zustand) -> Zustand) {
        val vorher = bedarf(zustand.value)
        zustand.update(aendern)
        val s = zustand.value
        val jetzt = bedarf(s)
        // Farbdaten, die schon da sind, bleiben gueltig; nachgeholt werden sie nur, wenn ein Farbschema sie braucht
        val andereDaten = jetzt.copy(farbdaten = false) != vorher.copy(farbdaten = false)
        if (andereDaten || (jetzt.farbdaten && s.faecherWerte == null)) s.wurzel?.let(::baumLaden)
    }

    /** Diagrammart waehlen; gemerkt und beim naechsten Start wieder da. */
    fun baumArt(art: BaumArt) {
        ablage.putString(K_BAUMART, art.name)
        // Die Verbindung gehoert zum Beziehungsdiagramm: mit einer anderen Art endet sie (Gramps Web: views/GrampsjsViewTree.js:1024-1030)
        baumEinstellung { it.copy(baumArt = art, verbindung = if (art == BaumArt.Beziehung) it.verbindung else null) }
    }

    /** Trennungsgrad des Beziehungsdiagramms (Gramps Web: `relationshipChartAnc`, Vorgabe 2, mindestens 0); gemerkt. */
    fun beziehungGrad(n: Int) {
        val wert = n.coerceIn(Beziehung.GRAD_MIN, Beziehung.GRAD_MAX)
        ablage.putString(K_GRAD, wert.toString())
        zustand.update { it.copy(beziehungGrad = wert) }
        zustand.value.wurzel?.let(::baumLaden)
    }

    /** Beziehungsdiagramm: Verbindung zu [person] zeigen, null entfernt sie; nicht gemerkt. */
    fun verbindungZu(person: Person?) {
        zustand.update { it.copy(verbindung = person?.takeIf { p -> p.xref != it.wurzel }, dialog = if (it.dialog is Dialog.VerbindungDialog) null else it.dialog, personVorschlaege = emptyList()) }
        zustand.value.wurzel?.let(::baumLaden)
    }

    /** Verbindung nur ueber Blutsverwandte (Gramps Web: Chip "Blood relatives only", nicht gemerkt). */
    fun nurBlut(an: Boolean) {
        zustand.update { it.copy(nurBlut = an) }
        if (zustand.value.verbindung != null) zustand.value.wurzel?.let(::baumLaden)
    }

    /** Aus dem Verwandtschaftsdialog: das Beziehungsdiagramm um [von] mit der Verbindung zu [zu] oeffnen. */
    fun verbindungZeigen(von: Person, zu: Person) {
        if (!client.kann("connections") || von.xref == zu.xref) return
        ablage.putString(K_BAUMART, BaumArt.Beziehung.name)
        zustand.update { it.copy(dialog = null, personVorschlaege = emptyList(), baumArt = BaumArt.Beziehung, verbindung = zu) }
        inDieMitte(von.xref)
    }

    /** Farbschema des Faechers; nicht gemerkt (wie in Gramps Web, views/GrampsjsViewTree.js:343-349). */
    fun faecherFarbe(farbe: FaecherFarbe) = baumEinstellung { it.copy(faecherFarbe = farbe) }

    /** 2-Wege-Faecher: Partner und Kinder unter der Mittelperson; gemerkt. */
    fun faecherZweiWege(an: Boolean) {
        ablage.putBoolean(K_ZWEIWEGE, an)
        baumEinstellung { it.copy(faecherZweiWege = an, faecherFamilie = 0) }
    }

    /** 2-Wege-Faecher: welche Partnerfamilie der Mittelperson unten steht. */
    fun faecherFamilie(index: Int) = zustand.update { it.copy(faecherFamilie = index) }

    /** Vorfahren 2 bis 6, Nachkommen 0 (nur das Paar) bis 4; gemerkt. */
    fun generationen(ahnen: Int? = null, nachkommen: Int? = null) {
        ahnen?.let { ablage.putString(K_AHNEN, it.toString()) }
        nachkommen?.let { ablage.putString(K_NACHKOMMEN, it.toString()) }
        zustand.update { it.copy(ahnenGenerationen = ahnen ?: it.ahnenGenerationen, nachkommenGenerationen = nachkommen ?: it.nachkommenGenerationen) }
        neuLaden()
    }

    /** Vorfahren-Generationen der Lebensspannen (Gramps Web: eigene Einstellung `lifespanChartAnc`, Vorgabe 3); gemerkt. */
    fun spannenGenerationen(n: Int) {
        val wert = n.coerceIn(Lebensspannen.GENERATIONEN_MIN, Lebensspannen.GENERATIONEN_MAX)
        ablage.putString(K_SPANNEN, wert.toString())
        baumEinstellung { it.copy(spannenGenerationen = wert) }
    }

    fun einstellungDialog(d: EinstellungDialog?) = zustand.update { it.copy(einstellungDialog = d) }

    fun darstellung(d: Darstellung) {
        ablage.putString(K_DARSTELLUNG, d.name)
        zustand.update { it.copy(darstellung = d) }
    }

    /**
     * Nach einer neuen Sprachwahl: auch der Server soll Ereignistypen, Verwandtschaft und Alter in dieser Sprache
     * liefern. Darum die Typen und alles Sichtbare neu laden.
     */
    fun spracheGewaehlt() {
        client.sprache = de.bgghome.webtrees.nativ.Sprache.aktiv
        if (zustand.value.bildschirm != Bildschirm.Haupt) return
        viewModelScope.launch(sicher) { typenLaden() }
        neuLaden()
        startseiteLaden()
        zustand.value.profil?.handle?.let { profilOeffnen(it) }
    }

    fun nurLebende(an: Boolean) {
        ablage.putBoolean(K_NURLEBENDE, an)
        zustand.update { it.copy(nurLebende = an) }
    }

    fun zeigeCousinPartner(an: Boolean) {
        ablage.putBoolean(K_COUSINPARTNER, an)
        zustand.update { it.copy(zeigeCousinPartner = an) }
    }

    /**
     * Weiter nach oben, nur dieser Ast: drei Generationen ueber [xref] nachladen, zu den vorhandenen Vorfahren legen und die
     * Ahnentafel neu aufbauen (die Nummern ergeben sich dabei von selbst). Die neue Reihe bekommt ihre Geschwister.
     */
    fun vorfahrenAufklappen(xref: String) {
        val wurzel = zustand.value.wurzel ?: return
        viewModelScope.launch(sicher) {
            try {
                val p = client.personenNachHandle(listOf(xref)).firstOrNull() ?: return@launch
                val neu = client.vorfahren(p.grampsId, AST_AHNEN)
                // Inzwischen eine andere Mittelperson oder eine Diagrammart ohne Vorfahren ueber der Mitte: nichts dazulegen
                if (zustand.value.wurzel != wurzel || zustand.value.baumArt !in setOf(BaumArt.Sanduhr, BaumArt.Vorfahren)) return@launch
                vorfahrenRoh = (vorfahrenRoh + neu).distinctBy { it.handle }
                val tafel = bau.ahnentafel(wurzel, vorfahrenRoh)
                zustand.update { if (it.wurzel == wurzel) it.copy(ahnentafel = tafel) else it }
                val s = zustand.value
                if (bedarf(s).geschwister) {
                    val geschwister = geschwisterLaden(tafel, vorfahrenRoh, s.zeigeCousins)
                    zustand.update { if (it.wurzel == wurzel) it.copy(geschwister = geschwister) else it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fehlschlag(e)
            }
        }
    }

    /** Weiter nach unten, nur dieser Ast: zwei Generationen unter [xref] nachladen und an ihrer Stelle einhaengen. */
    fun nachkommenAufklappen(xref: String) {
        val wurzel = zustand.value.wurzel ?: return
        viewModelScope.launch(sicher) {
            try {
                val p = client.personenNachHandle(listOf(xref), mitFamilien = true).firstOrNull() ?: return@launch
                val unten = client.nachkommen(p.grampsId, AST_NACHKOMMEN)
                val alle = unten + p
                val partner = client.personenNachHandle(BaumBau.fehlendePartner(alle))
                val zweig = bau.nachkommen(p, unten, partner, heiraten(BaumBau.familien(alle)))
                zustand.update { s ->
                    val d = s.nachkommen
                    if (s.wurzel != wurzel || d == null) s else s.copy(nachkommen = d.einhaengen(xref, zweig))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fehlschlag(e)
            }
        }
    }

    /** Zuklappen: die nachgeladenen Nachkommen wieder ausblenden; das Aufklapp-Zeichen kommt zurueck. */
    fun nachkommenZuklappen(xref: String) = zustand.update { s ->
        val d = s.nachkommen ?: return@update s
        s.copy(nachkommen = d.zuklappen(xref))
    }

    fun zeigeGeschwister(an: Boolean) {
        ablage.putBoolean(K_GESCHWISTER, an)
        zustand.update { it.copy(zeigeGeschwister = an) }
        neuLaden()
    }

    fun zeigeCousins(an: Boolean) {
        ablage.putBoolean(K_COUSINS, an)
        zustand.update { it.copy(zeigeCousins = an) }
        neuLaden()
    }

    fun erinnerung(an: Boolean) {
        ablage.putBoolean(K_ERINNERUNG, an)
        zustand.update { it.copy(erinnerung = an) }
        plattform.erinnerungSetzen(an)
    }

    fun alsStartperson(person: Person) {
        ablage.putString(schluessel("start"), person.xref)
        zustand.update { it.copy(ausgewaehlt = null, startperson = person.xref) }
        if (zustand.value.wurzel == null) baumLaden(person.xref)
        viewModelScope.launch(sicher) { meldung(getString(Res.string.start_person_saved)) }
    }

    // ── Profil ───────────────────────────────────────────────────────

    /** Profil oeffnen; ein schon offenes kommt in den Verlauf, damit Zurueck dorthin fuehrt. */
    fun profilOeffnen(handle: String) {
        val vorher = zustand.value.profil?.handle
        zustand.update {
            it.copy(
                ausgewaehlt = null, detail = null,
                // Aus einem Beitrag, einer Quelle usw. geoeffnet: „Zurueck" fuehrt dorthin
                detailVorProfil = if (it.profil == null) it.detail ?: it.detailVorProfil else it.detailVorProfil,
                // Der Stapel gehoert zur Detailseite unter dem Profil; Detailseiten aus dem Profil beginnen einen neuen
                detailStapelVorProfil = if (it.profil == null && it.detail != null) it.detailStapel else it.detailStapelVorProfil,
                detailStapel = emptyList(),
                profil = Profil(handle),
                profilVerlauf = if (vorher != null && vorher != handle) it.profilVerlauf + vorher else it.profilVerlauf,
            )
        }
        profilLaden(handle)
    }

    private fun profilZurueck() {
        val verlauf = zustand.value.profilVerlauf
        if (verlauf.isEmpty()) {
            zustand.update { it.copy(profil = null, detail = it.detailVorProfil, detailVorProfil = null, detailStapel = if (it.detailVorProfil == null) emptyList() else it.detailStapelVorProfil, detailStapelVorProfil = emptyList()) }
        } else {
            zustand.update { it.copy(profil = Profil(verlauf.last()), profilVerlauf = verlauf.dropLast(1)) }
            profilLaden(verlauf.last())
        }
    }

    fun profilSchliessen() = zustand.update { it.copy(profil = null, profilVerlauf = emptyList(), detailVorProfil = null, detailStapel = emptyList(), detailStapelVorProfil = emptyList()) }

    internal fun profilLaden(handle: String) {
        wartendeLaden()
        profilJob?.cancel()
        profilJob = viewModelScope.launch(sicher) {
            try {
                val startperson = zustand.value.startperson
                val geladen = coroutineScope {
                    val personA = async { client.person(handle) }
                    val zeitleisteA = async { client.zeitleiste(handle) }
                    val verwandtschaftA = async {
                        if (startperson == null || startperson == handle || !client.kann("relations")) "" else runCatching { client.verwandtschaft(startperson, handle).text }.getOrDefault("")
                    }
                    val gemerktA = async { runCatching { handle in client.lesezeichen() }.getOrDefault(false) }
                    val person = personA.await()
                    Profil(
                        handle = handle, person = person, anzeige = anzeige.person(person), zeitleiste = mitUndatierten(person, zeitleisteA.await()),
                        verwandtschaft = verwandtschaftA.await(), gemerkt = gemerktA.await(), laedt = false,
                    )
                }
                val angezeigt = geladen.anzeige!!
                zustand.update { s ->
                    if (s.profil?.handle != handle) s else s.copy(profil = geladen.copy(reiter = s.profil.reiter))
                }
                gesehen(angezeigt)
                angehoerigeLaden(geladen.person!!)
                if (zustand.value.profil?.reiter == REITER_QUELLEN) quellenLaden(handle)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                zustand.update { s -> if (s.profil?.handle == handle) s.copy(profil = s.profil.copy(laedt = false)) else s }
                fehlschlag(e)
            }
        }
    }

    /** Alle Personen der Familienliste einmal vollstaendig holen, damit sie ihre Bilder zeigen. */
    private suspend fun angehoerigeLaden(person: GrampsPerson) {
        val pr = person.profile ?: return
        val familien = listOfNotNull(pr.elternfamilie) + pr.weitereElternfamilien + pr.families
        val handles = familien.flatMap { f -> listOfNotNull(f.father, f.mother) + f.children }.filter { it.vorhanden }.map { it.handle } +
            person.personenverweise.map { it.ref }
        val geladen = runCatching { client.personenNachHandle(handles.toSet() - person.handle) }.getOrNull() ?: return
        val karte = geladen.associate { it.handle to anzeige.person(it) }
        zustand.update { s -> if (s.profil?.handle == person.handle) s.copy(profil = s.profil.copy(angehoerige = karte)) else s }
    }

    /**
     * Die Zeitleiste des Servers laesst Ereignisse ohne Datum weg; im Lebenslauf muessen sie trotzdem stehen, sonst
     * waeren sie weder sichtbar noch bearbeitbar. Sie kommen ans Ende, mit Typ und Ort aus der aufbereiteten Person
     * (deren Ereignisse stehen in derselben Reihenfolge wie die Ereignisverweise).
     */
    private fun mitUndatierten(person: GrampsPerson, zeitleiste: List<de.bgghome.gwand.api.ZeitleistenEintrag>): List<de.bgghome.gwand.api.ZeitleistenEintrag> {
        val profilEreignisse = person.profile?.events.orEmpty()
        if (profilEreignisse.size != person.ereignisse.size) return zeitleiste
        val vorhanden = zeitleiste.map { it.handle }.toSet()
        val fehlend = person.ereignisse.mapIndexedNotNull { i, ref ->
            if (ref.ref in vorhanden || ref.private) return@mapIndexedNotNull null
            val e = profilEreignisse[i]
            de.bgghome.gwand.api.ZeitleistenEintrag(
                handle = ref.ref, label = e.type, role = e.role, date = e.date,
                person = de.bgghome.gwand.api.ZeitleistenPerson(relationship = "self"),
                place = e.ortsname.ifBlank { e.place }.takeIf { it.isNotBlank() }?.let { de.bgghome.gwand.api.OrtKurz(name = it) },
            )
        }
        return zeitleiste + fehlend
    }

    fun profilReiter(reiter: Int) {
        val p = zustand.value.profil ?: return
        zustand.update { it.copy(profil = p.copy(reiter = reiter)) }
        if (reiter == REITER_QUELLEN && p.zitate == null && p.person != null) quellenLaden(p.handle)
    }

    /** Zitate der Person und aller ihrer Ereignisse, dann die Quellen dazu. */
    private fun quellenLaden(handle: String) {
        val person = zustand.value.profil?.person ?: return
        if (!client.nachschlagbar) {
            zustand.update { s -> if (s.profil?.handle == handle) s.copy(profil = s.profil.copy(zitate = emptyList())) else s }
            return
        }
        viewModelScope.launch(sicher) {
            try {
                val ereignisZitate = client.ereignisZitate(person.ereignisse.map { it.ref })
                val alle = (person.extended?.citations.orEmpty().map { it.handle } + ereignisZitate).distinct()
                val zitate = client.zitate(alle)
                val quellen = client.quellenNachHandle(zitate.map { it.quelle }.filter { it.isNotEmpty() }).associateBy { it.handle }
                zustand.update { s ->
                    if (s.profil?.handle != handle) s else s.copy(profil = s.profil.copy(zitate = zitate, quellen = quellen))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                zustand.update { s -> if (s.profil?.handle == handle) s.copy(profil = s.profil.copy(zitate = emptyList())) else s }
                fehlschlag(e)
            }
        }
    }

    fun merken(an: Boolean) {
        val p = zustand.value.profil ?: return
        viewModelScope.launch(sicher) {
            try {
                client.lesezeichenSetzen(p.handle, an)
                zustand.update { s -> if (s.profil?.handle == p.handle) s.copy(profil = s.profil.copy(gemerkt = an)) else s }
                meldung(getString(if (an) Res.string.bookmark_added else Res.string.bookmark_removed))
                lesezeichenLaden()
            } catch (e: Exception) {
                fehlschlag(e)
            }
        }
    }

    fun teilen() {
        val p = zustand.value.profil?.anzeige ?: return
        val gid = zustand.value.profil?.person?.grampsId ?: return
        val text = "${p.name} ${p.lifespan}".trim()
        val url = client.webUrl(gid)
        plattform.teilen(p.name, if (url.isEmpty()) text else text + "\n" + url)
    }

    fun imBrowser() {
        val gid = zustand.value.profil?.person?.grampsId ?: return
        client.webUrl(gid).takeIf { it.isNotEmpty() }?.let { plattform.oeffnen(it) }
    }

    /** Fotos der Person im Betrachter, bei [index] beginnend. */
    fun profilFotos(index: Int) {
        val p = zustand.value.profil?.person ?: return
        val medien = p.extended?.media.orEmpty().associateBy { it.handle }
        val alle = p.medien.filter { !it.private }.mapNotNull { medien[it.ref] }
        val m = alle.getOrNull(index) ?: return
        if (!m.istBild) { dokumentOeffnen(m); return }
        betrachter(alle.filter { it.istBild }, alle.take(index).count { it.istBild }, ViewerSource.Profile)
    }

    /** Fuer Familienlisten und Teilnehmer: Anzeigeform aus der aufbereiteten Person. */
    fun anzeigeAus(p: de.bgghome.gwand.api.PersonProfil): Person = anzeige.ausProfil(p)

    fun anzeigeAus(p: GrampsPerson): Person = anzeige.person(p)

    fun bildUrl(medium: String, rect: List<Int>?, groesse: Int = 300): String = client.bildUrl(medium, rect, groesse)

    fun startpersonSetzen(handle: String) {
        ablage.putString(schluessel("start"), handle)
        zustand.update { it.copy(startperson = handle) }
        // Noch kein Baum (Konto oder Stammbaum ohne Startperson): gleich ab der neuen Startperson zeigen
        if (zustand.value.wurzel == null) baumLaden(handle)
        viewModelScope.launch(sicher) { meldung(getString(Res.string.start_person_saved)) }
    }

    // ── Geteilte Links ───────────────────────────────────────────────

    /** Ein Text mit Link auf eine Person des eigenen Servers (aus dem Teilen-Menue anderer Apps). */
    fun linkOeffnen(text: String?) {
        val t = text ?: return
        if (zustand.value.bildschirm != Bildschirm.Haupt) { wartenderLink = t; return }
        val basis = client.basisUrl
        val gid = Regex("""${Regex.escape(basis)}/person/([A-Za-z0-9_]+)""").find(t)?.groupValues?.get(1)
        viewModelScope.launch(sicher) {
            val p = gid?.let { runCatching { client.personNachId(it) }.getOrNull() }
            if (p == null) meldung(getString(Res.string.link_not_found)) else profilOeffnen(p.handle)
        }
    }

    // ── Start ────────────────────────────────────────────────────────

    fun startseiteLaden() {
        zustand.update { it.copy(startLaedt = true) }
        viewModelScope.launch(sicher) {
            val tage = zustand.value.jahrestageTage
            val heute = LocalDate.now()
            val jahrestageA = async { runCatching { Jahrestage.aus(client.ereignisseAnTagen(Jahrestage.tage(heute, tage)), heute, tage, anzeige::ausProfil) }.getOrNull() }
            val geaendertA = async { runCatching { client.zuletztGeaendert(8).map(anzeige::person) }.getOrNull() }
            val gesehenA = async { runCatching { gesehenLaden() }.getOrNull() }
            wartendeLaden()
            schauLaden()
            blogLaden()
            val notizA = async { zustand.value.startNotizHandle?.let { h -> runCatching { client.notiz(h) }.getOrNull() } }
            lesezeichenLaden()
            val jahrestage = jahrestageA.await()?.let { liste ->
                // Die Teilnehmer kommen ohne Bild; einmal vollstaendig holen, damit die Karten Portraets zeigen.
                val voll = runCatching { client.personenNachHandle(liste.flatMap { j -> j.personen.map { it.xref } }.toSet()) }
                    .getOrDefault(emptyList()).associate { it.handle to anzeige.person(it) }
                liste.map { j -> j.copy(personen = j.personen.map { voll[it.xref] ?: it }) }
            }
            val geaendert = geaendertA.await(); val gesehen = gesehenA.await(); val notiz = notizA.await()
            zustand.update {
                it.copy(
                    startNotiz = notiz?.takeIf { n -> !n.private } ?: it.startNotiz,
                    jahrestage = jahrestage ?: it.jahrestage, zuletztGeaendert = geaendert ?: it.zuletztGeaendert,
                    zuletztGesehen = gesehen ?: it.zuletztGesehen, startLaedt = false,
                )
            }
        }
    }

    private suspend fun lesezeichenLaden() {
        val personen = runCatching { client.personenNachHandle(client.lesezeichen()).map(anzeige::person) }.getOrNull() ?: return
        zustand.update { it.copy(lesezeichen = personen.sortedBy { p -> p.sortName }) }
    }

    /** Zuletzt angesehene Profile: Handles in der Ablage, je Server und Konto, hoechstens zehn. */
    private fun gesehen(p: Person) {
        val liste = (listOf(p.xref) + gesehenHandles().filter { it != p.xref }).take(10)
        ablage.putString(schluessel("gesehen"), liste.joinToString(","))
        zustand.update { s -> s.copy(zuletztGesehen = (listOf(p) + s.zuletztGesehen.filter { it.xref != p.xref }).take(10)) }
    }

    private fun gesehenHandles(): List<String> = ablage.getString(schluessel("gesehen"), "").orEmpty().split(',').filter { it.isNotBlank() }

    private suspend fun gesehenLaden(): List<Person> {
        val handles = gesehenHandles()
        val nachHandle = client.personenNachHandle(handles).associateBy { it.handle }
        return handles.mapNotNull { nachHandle[it] }.map(anzeige::person)
    }

    // ── Personen ─────────────────────────────────────────────────────

    fun suchen(text: String) {
        sucheJob?.cancel()
        zustand.update { it.copy(suche = text, sucheLaedt = true) }
        sucheJob = viewModelScope.launch(sicher) {
            delay(if (text.isBlank()) 0 else 350)
            seiteLaden(text, 1)
        }
    }

    fun weitereTreffer() {
        val s = zustand.value
        val n = s.naechsteSeite ?: return
        if (s.sucheLaedt) return
        zustand.update { it.copy(sucheLaedt = true) }
        sucheJob = viewModelScope.launch(sicher) { seiteLaden(s.suche, n) }
    }

    private suspend fun seiteLaden(text: String, seite: Int) {
        try {
            val s = client.personen(text, seite)
            val neu = s.eintraege.map(anzeige::person)
            zustand.update {
                if (it.suche != text) it else it.copy(
                    treffer = if (seite == 1) neu else it.treffer + neu, trefferGesamt = s.gesamt,
                    naechsteSeite = s.naechste, sucheLaedt = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            zustand.update { it.copy(sucheLaedt = false) }
            fehlschlag(e)
        }
    }

    // ── Fotos ────────────────────────────────────────────────────────

    fun weitereFotos() {
        val s = zustand.value
        val seite = s.fotosNaechste ?: return
        if (s.fotosLaedt) return
        zustand.update { it.copy(fotosLaedt = true) }
        viewModelScope.launch(sicher) {
            try {
                val r = client.medien(seite)
                zustand.update {
                    it.copy(fotos = (if (seite == 1) emptyList() else it.fotos) + r.eintraege.filter { m -> !m.private },
                        fotosGesamt = r.gesamt, fotosNaechste = r.naechste, fotosLaedt = false)
                }
                // Laeuft gerade der Betrachter ueber die Fotos des Baums, bekommt er die neue Seite gleich mit.
                zustand.value.betrachter?.takeIf { it.source == ViewerSource.Tree }?.let { b -> betrachter(zustand.value.fotos.filter { it.istBild }, b.index, ViewerSource.Tree) }
            } catch (e: Exception) {
                zustand.update { it.copy(fotosLaedt = false) }
                fehlschlag(e)
            }
        }
    }

    /** Eintrag der Fotouebersicht: Bilder im Betrachter (der nur Bilder kennt), alles andere als Dokument. */
    fun fotoOeffnen(index: Int) {
        val alle = zustand.value.fotos
        val m = alle.getOrNull(index) ?: return
        if (m.istBild) betrachter(alle.filter { it.istBild }, alle.take(index).count { it.istBild }, ViewerSource.Tree) else dokumentOeffnen(m)
    }

    /** PDFs im eigenen Betrachter, andere Dateien in der passenden App des Geraets. */
    fun dokumentOeffnen(m: Medium) {
        val titel = m.desc.ifBlank { m.dateiname }
        if (m.istPdf) zustand.update { it.copy(pdf = PdfAnzeige(titel)) }
        viewModelScope.launch(sicher) {
            try {
                val datei = client.mediumLaden(m)
                if (m.istPdf) zustand.update { s -> if (s.pdf?.titel == titel) s.copy(pdf = PdfAnzeige(titel, datei)) else s }
                else plattform.dateiOeffnen(datei, false)
            } catch (e: Exception) {
                zustand.update { it.copy(pdf = null) }
                fehlschlag(e)
            }
        }
    }

    fun pdfSchliessen() = zustand.update { it.copy(pdf = null) }

    /** Bild im Notiztext (Platzhalter U+FFFC mit Link auf ein Medium) im Betrachter oder als Dokument oeffnen. */
    fun notizbildOeffnen(handle: String) {
        viewModelScope.launch(sicher) {
            val m = client.medium(handle)
            if (m.istBild) betrachter(listOf(m), 0, ViewerSource.Profile) else dokumentOeffnen(m)
        }
    }

    /** Link `gramps://<Klasse>/<handle|gramps_id>/<Wert>` aus einer Notiz an die passende Seite der App. */
    fun verweisOeffnen(v: GrampsVerweis) {
        viewModelScope.launch(sicher) {
            val handle = when (v.eigenschaft) {
                "handle" -> v.wert
                "gramps_id" -> if (v.klasse == "Person") client.personNachId(v.wert)?.handle else null
                else -> null
            }
            if (handle == null) { meldung(getString(Res.string.link_not_found)); return@launch }
            when (v.klasse) {
                "Person" -> profilOeffnen(handle)
                "Place" -> ortOeffnen(handle)
                "Source" -> quelleOeffnen(handle)
                "Repository" -> archivOeffnen(handle)
                "Media" -> notizbildOeffnen(handle)
                // Mit Gramps Web: eigene Seiten fuer Familie, Ereignis, Notiz und Fundstelle (Mobile Access liefert sie noch nicht)
                "Family" -> if (!client.desktopModus) familieOeffnen(handle) else {
                    val f = client.familienProfile(listOf(handle)).firstOrNull()
                    val eltern = listOfNotNull(f?.father?.handle, f?.mother?.handle).firstOrNull { it.isNotBlank() }
                    if (eltern != null) profilOeffnen(eltern) else meldung(getString(Res.string.link_not_found))
                }
                "Event" -> if (!client.desktopModus) ereignisOeffnen(handle) else meldung(getString(Res.string.note_link_unsupported))
                "Note" -> if (!client.desktopModus) notizOeffnen(handle) else meldung(getString(Res.string.note_link_unsupported))
                "Citation" -> if (!client.desktopModus) zitatOeffnen(handle) else meldung(getString(Res.string.note_link_unsupported))
                else -> meldung(getString(Res.string.note_link_unsupported))
            }
        }
    }

    fun vorschau(m: Medium, groesse: Int = 300): String = client.bildUrl(m.handle, null, groesse)

    private fun betrachter(medien: List<Medium>, index: Int, quelle: ViewerSource) {
        if (medien.isEmpty()) return
        val items = medien.map { m ->
            ViewerItem(
                image = client.dateiUrl(m.handle), thumb = client.bildUrl(m.handle, null, 500).substringBefore("?"),
                caption = m.desc.ifBlank { m.path.substringAfterLast('/') }, subtitle = m.profile?.date.orEmpty(),
                webUrl = if (client.desktopModus) null else "${client.basisUrl}/media/${m.grampsId}", link = LinkState.Persons,
            )
        }
        zustand.update { it.copy(betrachter = ViewerState(items, index.coerceIn(0, items.lastIndex), quelle)) }
    }

    fun betrachterIndex(i: Int) {
        zustand.update { s -> s.copy(betrachter = s.betrachter?.copy(index = i)) }
        // Kurz vor dem Ende der geladenen Fotos die naechste Seite holen
        val b = zustand.value.betrachter ?: return
        if (b.source == ViewerSource.Tree && i >= b.items.size - 3 && zustand.value.fotosNaechste != null) weitereFotos()
    }

    fun betrachterSchliessen() = zustand.update { it.copy(betrachter = null) }

    /** Adressen aus den Daten (z. B. Archiv-Links) nur als http(s) an andere Apps geben. */
    fun oeffnen(url: String) {
        if (url.startsWith("https://", true) || url.startsWith("http://", true)) plattform.oeffnen(url)
    }

    // ── Mehr: Orte, Quellen, Archive ─────────────────────────────────

    fun nachschlagen(art: Nachschlagart, suche: String, pause: Long = if (suche.isBlank()) 0 else 350) {
        nachschlagJob?.cancel()
        // Der Blog ist schon geladen; die Suche filtert nur die Titel
        if (art == Nachschlagart.Blog) { zustand.update { it.copy(nachschlagart = art, nachschlagSuche = suche, nachschlagLaedt = false, detail = null) }; return }
        // Mobile Access liefert Orte, Quellen, Archive und Verlauf noch nicht (501); MehrSeite zeigt einen Hinweis
        if (client.desktopModus && (!client.nachschlagbar || (art == Nachschlagart.Verlauf && !client.kann("history")) || (listenart(art) != null && !client.kann("lists")))) {
            zustand.update { it.copy(nachschlagart = art, nachschlagSuche = suche, nachschlagLaedt = false) }; return
        }
        if (art == Nachschlagart.Verlauf) {
            zustand.update { it.copy(nachschlagart = art, nachschlagSuche = "", detail = null) }
            verlaufLaden()
            return
        }
        zustand.update { it.copy(nachschlagart = art, nachschlagSuche = suche, nachschlagLaedt = true, detail = null) }
        if (listenart(art) != null) filterdatenLaden()
        nachschlagJob = viewModelScope.launch(sicher) {
            delay(pause)
            nachschlagSeite(art, suche, 1)
        }
    }

    private fun listenart(art: Nachschlagart): de.bgghome.gwand.daten.Listenart? = when (art) {
        Nachschlagart.Ereignisse -> de.bgghome.gwand.daten.Listenart.Ereignisse
        Nachschlagart.Familien -> de.bgghome.gwand.daten.Listenart.Familien
        Nachschlagart.Notizen -> de.bgghome.gwand.daten.Listenart.Notizen
        else -> null
    }

    /** Filter einer Liste geaendert (Tag, Art, Jahre): Art und Jahre gelten je Liste, darum beim Wechsel zurueckgesetzt. */
    fun listenfilter(f: de.bgghome.gwand.daten.Listenfilter) {
        val jahre = zustand.value.listenfilter.let { it.vonJahr != f.vonJahr || it.bisJahr != f.bisJahr }
        zustand.update { it.copy(listenfilter = f) }
        val s = zustand.value
        // Jahre werden getippt: erst nach kurzer Pause anfragen, nicht je Ziffer
        nachschlagen(s.nachschlagart, s.nachschlagSuche, if (jahre) 600 else 0)
    }

    /** Wechsel zwischen den Listen: Tag bleibt, Art und Jahre passen nur zu einer Liste. */
    fun listeWaehlen(art: Nachschlagart) {
        zustand.update { it.copy(listenfilter = de.bgghome.gwand.daten.Listenfilter(tag = it.listenfilter.tag)) }
        nachschlagen(art, "")
    }

    /** Spaltenkopf angetippt: nach dieser Spalte sortieren, beim zweiten Mal umgekehrt. */
    fun listeSortieren(art: de.bgghome.gwand.daten.Listenart, schluessel: String) {
        val f = zustand.value.listenfilter
        listenfilter(f.copy(sortierung = de.bgghome.gwand.daten.Listen.umsortiert(de.bgghome.gwand.daten.Listen.sortierung(art, f), schluessel)))
    }

    private var filterdatenJob: Job? = null

    /** Tags und Typlisten einmal je Anmeldung; ein Baum ohne Tags gilt auch als geladen. */
    private fun filterdatenLaden() {
        if (filterdatenJob != null) return
        filterdatenJob = viewModelScope.launch(sicher) {
            val tags = runCatching { client.schlagworte().map { it.name }.sortedBy { it.lowercase() } }.getOrDefault(emptyList())
            val notiz = runCatching { client.standardTypen("note_types") }.getOrDefault(emptyList())
            val familie = runCatching { client.standardTypen("family_relation_types") }.getOrDefault(emptyList())
            zustand.update { it.copy(schlagworte = tags, notizTypen = notiz, familienTypen = familie) }
        }
    }

    fun weitereNachschlagen() {
        val s = zustand.value
        val n = s.nachschlagNaechste ?: return
        if (s.nachschlagLaedt) return
        zustand.update { it.copy(nachschlagLaedt = true) }
        nachschlagJob = viewModelScope.launch(sicher) { nachschlagSeite(s.nachschlagart, s.nachschlagSuche, n) }
    }

    private suspend fun nachschlagSeite(art: Nachschlagart, suche: String, seite: Int) {
        try {
            val passt = { s: Zustand -> s.nachschlagart == art && s.nachschlagSuche == suche }
            when (art) {
                Nachschlagart.Orte -> client.orte(suche, seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(orte = ((if (seite == 1) emptyList() else it.orte) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
                Nachschlagart.Quellen -> client.quellen(suche, seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(quellenListe = ((if (seite == 1) emptyList() else it.quellenListe) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
                Nachschlagart.Verlauf, Nachschlagart.Blog -> {}
                Nachschlagart.Ereignisse -> client.ereignisListe(zustand.value.listenfilter.copy(text = suche), seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(ereignisListe = ((if (seite == 1) emptyList() else it.ereignisListe) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
                Nachschlagart.Familien -> client.familienListe(zustand.value.listenfilter.copy(text = ""), seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(familienListe = ((if (seite == 1) emptyList() else it.familienListe) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
                Nachschlagart.Notizen -> client.notizenListe(zustand.value.listenfilter.copy(text = suche), seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(notizenListe = ((if (seite == 1) emptyList() else it.notizenListe) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
                Nachschlagart.Archive -> client.archive(suche, seite).let { r ->
                    zustand.update { if (!passt(it)) it else it.copy(archive = ((if (seite == 1) emptyList() else it.archive) + r.eintraege).distinctBy { e -> e.handle }, nachschlagGesamt = r.gesamt, nachschlagNaechste = r.naechste, nachschlagLaedt = false) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            zustand.update { it.copy(nachschlagLaedt = false) }
            fehlschlag(e)
        }
    }

    fun ortOeffnen(handle: String) = detailLaden { Detail.OrtDetail(client.ort(handle)) }

    fun quelleOeffnen(handle: String) = detailLaden { Detail.QuelleDetail(client.quelle(handle)) }

    fun archivOeffnen(handle: String) = detailLaden {
        val a = client.archiv(handle)
        Detail.ArchivDetail(a, client.quellenNachHandle(a.backlinks["source"].orEmpty()).sortedBy { it.title })
    }

    private var detailJob: Job? = null

    private fun detailLaden(laden: suspend () -> Detail) {
        // Nur die zuletzt angetippte Seite zaehlt; gestapelt wird die Seite, von der aus getippt wurde
        detailJob?.cancel()
        val von = zustand.value.detail
        detailJob = viewModelScope.launch(sicher) {
            try {
                val d = laden()
                zustand.update { it.copy(detail = d, betrachter = null, detailStapel = if (von != null && it.detail === von) it.detailStapel + von else it.detailStapel) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                fehlschlag(e)
            }
        }
    }

    fun detailSchliessen() = zustand.update { it.copy(detail = it.detailStapel.lastOrNull(), detailStapel = it.detailStapel.dropLast(1)) }

    fun ereignisOeffnen(handle: String) = detailLaden { Detail.EreignisDetail(client.ereignisVoll(handle)) }

    fun familieOeffnen(handle: String) = detailLaden { Detail.FamilieDetail(client.familieVoll(handle)) }

    fun notizOeffnen(handle: String) = detailLaden { Detail.NotizDetail(client.notizVoll(handle)) }

    fun zitatOeffnen(handle: String) = detailLaden { Detail.ZitatDetail(client.zitatVoll(handle)) }

    // ── Suche ueber alles ────────────────────────────────────────────

    private var allesSucheJob: Job? = null

    /** Die Lupe steht nur in der Kopfzeile: ein Profil daneben (Tablet) wird geschlossen, sonst laege es ueber der Suche. */
    fun allesSucheOeffnen() = zustand.update {
        it.copy(allesSuche = it.allesSuche ?: Suchansicht(), profil = null, profilVerlauf = emptyList(), ausgewaehlt = null,
            detailVorProfil = null, detailStapel = emptyList(), detailStapelVorProfil = emptyList())
    }

    fun allesSucheSchliessen() { allesSucheJob?.cancel(); zustand.update { it.copy(allesSuche = null) } }

    /** Suchtext geaendert: ab zwei Zeichen nach kurzer Pause suchen (wie Gramps Web). */
    fun allesSuchen(text: String) {
        zustand.update { it.copy(allesSuche = (it.allesSuche ?: Suchansicht()).copy(text = text)) }
        sucheStarten(350)
    }

    fun allesSucheArt(art: String) {
        zustand.update { z -> z.allesSuche?.let { a -> z.copy(allesSuche = a.copy(arten = if (art in a.arten) a.arten - art else a.arten + art)) } ?: z }
        sucheStarten(0)
    }

    private fun sucheStarten(pause: Long) {
        allesSucheJob?.cancel()
        val a = zustand.value.allesSuche ?: return
        if (a.text.trim().length < 2) {
            zustand.update { it.copy(allesSuche = a.copy(treffer = emptyList(), gesamt = 0, naechste = null, laedt = false, gesucht = false)) }
            return
        }
        zustand.update { it.copy(allesSuche = it.allesSuche?.copy(laedt = true)) }
        allesSucheJob = viewModelScope.launch(sicher) {
            delay(pause)
            sucheSeite(a.text, a.arten, 1)
        }
    }

    fun weitereSuche() {
        val a = zustand.value.allesSuche ?: return
        val n = a.naechste ?: return
        if (a.laedt) return
        zustand.update { it.copy(allesSuche = a.copy(laedt = true)) }
        allesSucheJob = viewModelScope.launch(sicher) { sucheSeite(a.text, a.arten, n) }
    }

    private suspend fun sucheSeite(text: String, arten: Set<String>, seite: Int) {
        try {
            val r = client.suche(text, arten, seite)
            zustand.update { z ->
                val a = z.allesSuche
                if (a == null || a.text != text || a.arten != arten) z
                else z.copy(allesSuche = a.copy(treffer = ((if (seite == 1) emptyList() else a.treffer) + r.eintraege).distinctBy { it.art + it.handle }, gesamt = r.gesamt,
                    naechste = r.naechste, laedt = false, gesucht = true))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            zustand.update { it.copy(allesSuche = it.allesSuche?.copy(laedt = false)) }
            fehlschlag(e)
        }
    }

    /** Ein Treffer der Suche: die passende Seite oeffnen. */
    fun trefferOeffnen(t: de.bgghome.gwand.api.Suchtreffer) {
        // Mit Gramps Desktop nur Seiten, die Mobile Access liefert
        val geht = when (t.art) {
            "family", "event", "citation", "note" -> client.kann("lists")
            "place", "source", "repository" -> client.nachschlagbar
            else -> true
        }
        if (!geht) { viewModelScope.launch(sicher) { meldung(getString(Res.string.note_link_unsupported)) }; return }
        when (t.art) {
            "person" -> profilOeffnen(t.handle)
            "family" -> familieOeffnen(t.handle)
            "event" -> ereignisOeffnen(t.handle)
            "place" -> ortOeffnen(t.handle)
            "source" -> quelleOeffnen(t.handle)
            "citation" -> zitatOeffnen(t.handle)
            "repository" -> archivOeffnen(t.handle)
            "note" -> notizOeffnen(t.handle)
            "media" -> notizbildOeffnen(t.handle)
        }
    }

    // ── Externe Suche ────────────────────────────────────────────────

    fun externeSucheDialog() = zustand.update { it.copy(dialog = Dialog.ExterneSucheDialog) }

    fun externSuchen(seite: de.bgghome.gwand.daten.ExterneSuche.Seite) {
        val p = zustand.value.profil?.person?.profile ?: return
        zustand.update { it.copy(dialog = null) }
        plattform.oeffnen(de.bgghome.gwand.daten.ExterneSuche.adresse(seite, de.bgghome.gwand.daten.ExterneSuche.werte(p)))
    }

    /** Ein Ort aus der Zeitleiste oder Personenliste: Ortsseite oeffnen. */
    fun ortAusZeitleiste(handle: String) = ortOeffnen(handle)

    private suspend fun typenLaden() {
        // Der Server uebersetzt Typlisten nur in seine eigene Sprache; die App bringt die Namen selbst mit.
        val alle = de.bgghome.gwand.daten.Typnamen.fuer(client.sprache)
        val ereignisTypen = runCatching { client.ereignisTypen() }.getOrDefault(emptyList())
        zustand.update { it.copy(typen = alle, ereignisTypen = ereignisTypen) }
    }

    // ── Meldungen ────────────────────────────────────────────────────

    fun meldungGezeigt() = zustand.update { it.copy(meldung = null) }

    fun fehlerGezeigt() = zustand.update { it.copy(fehlerDialog = null) }

    /** Technische Einzelheiten zu einem Fehler fuer "Details" und "Kopieren"; keine Token, keine Passwoerter. */
    internal fun details(e: Throwable): String = buildString {
        appendLine("gwAnd ${plattform.versionName}")
        appendLine("Server: ${client.basisUrl}")
        when (e) {
            is ApiFehler -> {
                if (e.adresse.isNotEmpty()) appendLine("Adresse: ${e.adresse}")
                appendLine("HTTP: ${e.status}")
                if (e.roh.isNotBlank()) { appendLine("Antwort:"); append(e.roh.take(4000)) } else append(e.text)
            }
            is UnerwarteteAntwort -> {
                appendLine("Adresse: ${e.adresse}")
                appendLine("HTTP: ${e.status}")
                appendLine("Fehler: ${e.cause?.message?.lineSequence()?.firstOrNull().orEmpty()}")
                append("Antwort:").append(if (e.roh.isBlank()) " (leer)" else "\n" + e.roh.take(4000))
            }
            else -> {
                append(e::class.simpleName.orEmpty()).append(": ").append(ohneEigeneAdresse(e.message.orEmpty()))
                e.cause?.let { append("\n").append(it::class.simpleName.orEmpty()).append(": ").append(it.message.orEmpty()) }
            }
        }
    }.trimEnd()

    internal fun meldung(text: String) = zustand.update { it.copy(meldung = text) }

    internal suspend fun fehlschlag(e: Exception) {
        if (e is AnmeldungAbgelaufen) {
            client.abmelden()
            val abgelaufen = getString(Res.string.error_expired)
            zustand.update { anfangszustand().copy(bildschirm = Bildschirm.Anmeldung, fehler = abgelaufen) }
            return
        }
        zustand.update { it.copy(fehlerDialog = FehlerDialog(text(e), details(e))) }
    }

    /**
     * Fehler beim Speichern. Ein Fehler 500 kommt von der Gramps Web API ohne verwertbaren Text (HTML-Seite) - auch,
     * wenn der Stammbaum gesperrt ist, etwa weil Gramps Desktop ihn auf demselben Rechner geoeffnet hat (DbLockedError).
     */
    internal suspend fun speicherFehlerText(e: Exception): String =
        if (e is ApiFehler && e.status == 500) getString(Res.string.error_save_server, e.status) else text(e)

    private suspend fun text(e: Exception): String = when (e) {
        is AnmeldungAbgelaufen -> getString(Res.string.error_expired)
        is KlartextAusserhalb -> getString(Res.string.error_cleartext)
        is de.bgghome.gwand.api.FotoZuGross -> getString(Res.string.photo_too_large, (e.grenze / (1024 * 1024)).toInt())
        is ApiFehler -> getString(Res.string.error_api, e.status, e.text)
        is UnerwarteteAntwort -> getString(Res.string.error_unexpected, client.basisUrl)
        is IOException ->
            if (heimnetzNichtErreichbar(e, client.basisUrl)) getString(Res.string.error_home_unreachable, client.basisUrl)
            else if (verbindungGescheitert(e)) getString(Res.string.error_unreachable, client.basisUrl)
            else getString(Res.string.error_network, ohneEigeneAdresse(e.message ?: e::class.simpleName.orEmpty()))
        else -> ohneEigeneAdresse(e.message ?: e::class.simpleName.orEmpty())
    }

    /** Einstellungen je Server und Konto. */
    private fun schluessel(name: String) = "$name|${client.basisUrl}|${client.benutzername}"

    companion object {
        /** So viele Beitraege laedt gwAnd vollstaendig (neueste zuerst). */
        const val BLOG_HOECHSTENS = 50

        /** Fehlerkennung des Anmeldefensters: Server vor API 3.21 (ohne Code-Tausch). */
        const val OIDC_ALT = "oidc-alt"
        /**
         * Adressen des App Links fuer den Ruecksprung aus dem Systembrowser: gwand.bgg-home.de/oidc/complete (Ruecksprung
         * des Servers) und bgg-home.de/gwand/oidc/complete (Knopf der Seite "Zurueck zu gwAnd").
         */
        val APP_HOSTS = setOf("gwand.bgg-home.de", "bgg-home.de")
        private const val K_OIDC_VERIFIER = "oidcVerifier"
        private const val K_OIDC_ADRESSE = "oidcAdresse"
        /** Generationen, die ein Tipp auf das Aufklapp-Zeichen nachlaedt */
        const val AST_AHNEN = 3
        const val AST_NACHKOMMEN = 2
        const val REITER_LEBENSLAUF = 0
        const val REITER_FAMILIE = 1
        const val REITER_FOTOS = 2
        const val REITER_QUELLEN = 3
        const val REITER_NOTIZEN = 4
        const val REITER_KARTE = 5
        private const val K_GESCHWISTER = "zeigeGeschwister"
        private const val K_COUSINS = "zeigeCousins"
        private const val K_COUSINPARTNER = "zeigeCousinPartner"
        private const val K_DARSTELLUNG = "darstellung"
        private const val K_NURLEBENDE = "jahrestageNurLebende"
        private const val K_AHNEN = "ahnenGenerationen"
        private const val K_NACHKOMMEN = "nachkommenGenerationen"
        private const val K_BAUMART = "baumArt"
        private const val K_ZWEIWEGE = "faecherZweiWege"
        private const val K_SPANNEN = "spannenGenerationen"
        private const val K_GRAD = "beziehungGrad"
        const val K_ERINNERUNG = "erinnerung"
    }
}

/** Den aufklappbaren Knoten [xref] durch den nachgeladenen Zweig ersetzen (die Person bleibt, ihre Familien kommen dazu). */
internal fun de.bgghome.webtrees.nativ.api.DescendantNode.einhaengen(xref: String, zweig: de.bgghome.webtrees.nativ.api.DescendantNode): de.bgghome.webtrees.nativ.api.DescendantNode =
    if (weitere && person.xref == xref) copy(families = zweig.families, weitere = false, aufgeklappt = true)
    else copy(families = families.map { f -> f.copy(children = f.children.map { it.einhaengen(xref, zweig) }) })

/** Einen von Hand aufgeklappten Knoten wieder zuklappen: Kinder weg, Aufklapp-Zeichen zurueck, Partner bleiben. */
internal fun de.bgghome.webtrees.nativ.api.DescendantNode.zuklappen(xref: String): de.bgghome.webtrees.nativ.api.DescendantNode =
    if (aufgeklappt && person.xref == xref) copy(families = families.map { it.copy(children = emptyList()) }, weitere = true, aufgeklappt = false)
    else copy(families = families.map { f -> f.copy(children = f.children.map { it.zuklappen(xref) }) })
