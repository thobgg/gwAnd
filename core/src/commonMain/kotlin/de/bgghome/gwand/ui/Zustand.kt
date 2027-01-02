package de.bgghome.gwand.ui

import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.api.Archiv
import de.bgghome.gwand.api.Benutzer
import de.bgghome.gwand.api.GrampsPerson
import de.bgghome.gwand.api.Medium
import de.bgghome.gwand.api.Ort
import de.bgghome.gwand.api.Quelle
import de.bgghome.gwand.api.Zitat
import de.bgghome.gwand.api.ZeitleistenEintrag
import de.bgghome.webtrees.nativ.api.DescendantNode
import de.bgghome.webtrees.nativ.api.Pedigree
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.webtrees.nativ.ui.ViewerState
import de.bgghome.webtrees.nativ.ui.tree.Sibling
import de.bgghome.webtrees.nativ.data.DateForm
import de.bgghome.gwand.daten.Verwandtschaftsart

enum class Bildschirm { Laden, Anmeldung, Haupt }

/** Die Reiter unten: Start, Baum, Personen, Fotos, Mehr (Orte, Quellen, Archive, Einstellungen). */
enum class Bereich { Start, Baum, Personen, Fotos, Mehr }

enum class Nachschlagart { Orte, Quellen, Archive, Ereignisse, Familien, Notizen, Verlauf, Blog }

/** Suche über alles (Lupe oben): Text, gewählte Arten (leer: alle), Treffer seitenweise. */
data class Suchansicht(
    val text: String = "",
    val arten: Set<String> = emptySet(),
    val treffer: List<de.bgghome.gwand.api.Suchtreffer> = emptyList(),
    val gesamt: Int = 0,
    val naechste: Int? = null,
    val laedt: Boolean = false,
    val gesucht: Boolean = false,
)

/** Ein DNA-Treffer fuer die Anzeige: die andere Person (null = nicht lesbar), die Daten, die gemeinsamen Vorfahren. */
data class DnaEintrag(val person: Person?, val treffer: de.bgghome.gwand.api.DnaTreffer, val vorfahren: List<Person> = emptyList())

/** DNA-Seite einer Person; [treffer] null = laedt, [gewaehlt] = Handle des Treffers in der Einzelansicht. */
data class DnaAnsicht(
    val handle: String,
    val person: Person? = null,
    val treffer: List<DnaEintrag>? = null,
    val ydna: de.bgghome.gwand.api.YDna? = null,
    val gewaehlt: String? = null,
)

data class Chat(val verlauf: List<Pair<String, String>> = emptyList(), val laeuft: Boolean = false)

/** Ein Vorgang im Verlauf, aufbereitet: wer, wann, was (Personen mit Namen). */
data class Verlaufseintrag(
    val vorgang: Int,
    val wann: Double,
    val wer: String,
    val aenderungen: List<Pair<String, Int>>,
    val personen: List<Person>,
)

/** Ein Jahrestag auf der Startseite: wer, was, wann, vor wie vielen Jahren. */
/** Text fuer den Nutzer und technische Einzelheiten (Adresse, HTTP-Code, Antwort des Servers) zum Kopieren. */
data class FehlerDialog(val text: String, val details: String?)

data class Jahrestag(
    val personen: List<Person>,
    /** Ereignisart, uebersetzt ("Geburt", "Hochzeit" …) */
    val art: String,
    /** Englischer Grundname ("Birth", "Marriage", "Death") */
    val typ: String,
    val monat: Int,
    val tag: Int,
    val jahre: Int,
    val lebend: Boolean,
)

/** Das geoeffnete Profil: die Person mit allem, was der Server dazu liefert, und was nachgeladen wird. */
data class Profil(
    val handle: String,
    val person: GrampsPerson? = null,
    val anzeige: Person? = null,
    val zeitleiste: List<ZeitleistenEintrag> = emptyList(),
    /** Verwandtschaft zur Startperson, leer wenn unbekannt oder die Person selbst */
    val verwandtschaft: String = "",
    val laedt: Boolean = true,
    val reiter: Int = 0,
    /** Zitate der Person und ihrer Ereignisse samt Quellen, erst beim Oeffnen des Reiters geladen */
    val zitate: List<Zitat>? = null,
    val quellen: Map<String, Quelle> = emptyMap(),
    val gemerkt: Boolean = false,
    /** Eltern, Geschwister, Partner, Kinder mit Bild - nachgeladen; bis dahin zeigt die Liste sie ohne Bild. */
    val angehoerige: Map<String, Person> = emptyMap(),
)

/** Detailseite beim Nachschlagen. */
sealed interface Detail {
    data class OrtDetail(val ort: Ort) : Detail
    data class QuelleDetail(val quelle: Quelle) : Detail
    data class ArchivDetail(val archiv: Archiv, val quellen: List<Quelle>) : Detail
    data class BlogDetail(val beitrag: Quelle) : Detail
    data class EreignisDetail(val ereignis: de.bgghome.gwand.api.EreignisVoll) : Detail
    data class FamilieDetail(val familie: de.bgghome.gwand.api.FamilieVoll) : Detail
    data class NotizDetail(val notiz: de.bgghome.gwand.api.NotizVoll) : Detail
    data class ZitatDetail(val zitat: de.bgghome.gwand.api.ZitatVoll) : Detail
}

data class Zustand(
    val bildschirm: Bildschirm = Bildschirm.Laden,
    val beschaeftigt: Boolean = false,
    /** Fehler auf dem Anmeldebildschirm */
    val fehler: String? = null,
    /** Kurze Meldung unten (Snackbar) */
    val meldung: String? = null,
    /** Fehlermeldung als Dialog (bleibt stehen, mit "Kopieren" und "Details"); Erfolge bleiben in [meldung]. */
    val fehlerDialog: FehlerDialog? = null,
    /** Der Baum liess sich nicht laden: Hinweis mit "Erneut versuchen" statt endlosem Laden. */
    val baumFehler: Boolean = false,
    val adresse: String = "",
    val benutzername: String = "",
    /** Anmeldung ueber OIDC: was der Server unter [adresse] anbietet (null: noch nicht gefragt oder kein OIDC). */
    val oidc: de.bgghome.gwand.api.OidcKonfig? = null,
    /** Offenes Anmeldefenster eines Anbieters: Startadresse und Name. */
    val oidcFenster: OidcFenster? = null,
    /** QR-Code aus Gramps Desktop gescannt: wartet auf die Rueckfrage, erst dann wird angemeldet. */
    val verbinden: de.bgghome.gwand.api.VerbindenAnfrage? = null,
    val konto: Benutzer? = null,
    val baumName: String = "",
    val farben: Baumfarben = Baumfarben(),
    val bereich: Bereich = Bereich.Baum,
    val version: String = "",

    // Baum
    val wurzel: String? = null,
    /** Die gespeicherte Startperson: Bezug fuer "Verwandtschaft zu …" */
    val startperson: String? = null,
    val ahnenGenerationen: Int = 4,
    val nachkommenGenerationen: Int = 2,
    val ahnentafel: Pedigree? = null,
    val nachkommen: DescendantNode? = null,
    val geschwister: Map<String, List<Sibling>> = emptyMap(),
    val baumArt: BaumArt = BaumArt.Sanduhr,
    /** Faecher: Farbschema (nicht gemerkt, wie in Gramps Web), 2-Wege-Faecher (gemerkt), gezeigte Partnerfamilie. */
    val faecherFarbe: de.bgghome.gwand.daten.FaecherFarbe = de.bgghome.gwand.daten.FaecherFarbe.Standard,
    val faecherZweiWege: Boolean = false,
    val faecherFamilie: Int = 0,
    /** Lebensspannen: Vorfahren-Generationen (gemerkt) und das geladene Diagramm; null = noch nicht geladen. */
    val spannenGenerationen: Int = de.bgghome.gwand.daten.Lebensspannen.GENERATIONEN_VORGABE,
    val lebensspannen: de.bgghome.gwand.daten.Spannendiagramm? = null,
    /**
     * Beziehungsdiagramm: Trennungsgrad (gemerkt), die zweite Person einer Verbindung und "nur Blutsverwandte" (beides nicht
     * gemerkt, wie in Gramps Web), dazu das geladene Diagramm; null = noch nicht geladen.
     */
    val beziehungGrad: Int = de.bgghome.gwand.daten.Beziehung.GRAD_VORGABE,
    val verbindung: Person? = null,
    val nurBlut: Boolean = false,
    val beziehung: Beziehungsstand? = null,
    /** Der Server kennt die Regel mit dem Schalter "nur Blutsverwandte" (Gramps Web API ab 3.27). */
    val blutFilter: Boolean = false,
    /** Werte der Farbschemata je Handle; null = mit diesem Baum nicht abgefragt. */
    val faecherWerte: Map<String, de.bgghome.gwand.daten.FaecherWerte>? = null,
    /** Kein Netz: die App zeigt den zuletzt geladenen Stand. */
    val offline: Boolean = false,
    val chatMoeglich: Boolean = false,
    val chat: Chat? = null,
    val dna: DnaAnsicht? = null,
    val zeigeGeschwister: Boolean = true,
    val zeigeCousins: Boolean = true,
    /** Partner der Cousins (nur wenn Cousins gezeigt werden) */
    val zeigeCousinPartner: Boolean = true,
    /** Fruehere Mittelpersonen, die zuletzt oben: Zurueck haengt den Baum wieder dorthin */
    val wurzelVerlauf: List<String> = emptyList(),
    /** Baum ohne Kopfzeile und untere Leiste */
    val baumVollbild: Boolean = false,
    val darstellung: Darstellung = Darstellung.Klassisch,
    /** Offenes PDF im eigenen Betrachter (Datei null: wird noch geladen) */
    val pdf: PdfAnzeige? = null,
    /** Offener Dialog des Kopfmenues: Darstellung oder Sprache */
    val einstellungDialog: EinstellungDialog? = null,
    val kannErinnern: Boolean = false,
    val erinnerung: Boolean = false,
    val ausgewaehlt: Person? = null,

    // Profil
    val profil: Profil? = null,
    val profilVerlauf: List<String> = emptyList(),

    // Start
    val jahrestage: List<Jahrestag> = emptyList(),
    val jahrestageTage: Int = 14,
    /** Jahrestage nur von Lebenden (Geburtstage, Hochzeitstage) */
    val nurLebende: Boolean = false,
    val zuletztGesehen: List<Person> = emptyList(),
    val lesezeichen: List<Person> = emptyList(),
    val zuletztGeaendert: List<Person> = emptyList(),
    val startLaedt: Boolean = false,
    /** Startseite des Baums wie in Gramps Web (Baum-Einstellungen frontend.homePageNote/-Image): Handles. */
    val startNotizHandle: String? = null,
    val startBildHandle: String? = null,
    val startNotiz: de.bgghome.gwand.api.Notiz? = null,
    /** Mit Gramps Desktop: Vorschlaege, die dort noch auf „Uebernehmen" warten. */
    val wartend: List<de.bgghome.gwand.api.WartenderVorschlag> = emptyList(),
    /** Mit Gramps Desktop: die Liste „Schau dir das an", die der Besitzer dort fuer das Handy gefuellt hat. */
    val schau: List<de.bgghome.gwand.api.SchauEintrag> = emptyList(),
    /** Verbunden mit Gramps Desktop (Mobile Access) statt Gramps Web. */
    val mitDesktop: Boolean = false,
    /** Orte, Quellen, Archive lesbar (Gramps Web; Mobile Access ab "lookup"). */
    val nachschlagbar: Boolean = true,
    /** `server.features` von Mobile Access; mit Gramps Web ohne Bedeutung. */
    val faehigkeiten: Set<String> = emptySet(),
    /** Fuer „Ueber": Version der Gramps Web API und, mit Gramps Desktop, die von Mobile Access (leer vor 0.8.0). */
    val apiVersion: String = "",
    val mobileAccessVersion: String = "",
    /** Groesste Bilddatei in Bytes, die der Server annimmt (Mobile Access meldet sie, sonst 4 MiB). */
    val fotoGrenze: Long = de.bgghome.gwand.api.GwClient.FOTO_GRENZE,
    /** Blogbeitraege (Quellen mit Tag „Blog"), neueste zuerst; leer ohne Beitraege oder mit Desktop ohne "blog". */
    val blog: List<de.bgghome.gwand.api.Quelle> = emptyList(),
    /** Detailseite (Beitrag, Quelle …), aus der ein Profil geoeffnet wurde; „Zurueck" aus dem Profil kehrt dorthin zurueck. */
    val detailVorProfil: Detail? = null,
    /** Detailseiten, aus denen die aktuelle geoeffnet wurde (Ereignis → Ort …); „Zurueck" geht eine zurueck. */
    val detailStapel: List<Detail> = emptyList(),
    /** Der Stapel der Detailseite unter einem Profil ([detailVorProfil]). */
    val detailStapelVorProfil: List<Detail> = emptyList(),
    /** Suche ueber alles (Lupe oben); null = geschlossen. */
    val allesSuche: Suchansicht? = null,
    /** Listen unter „Mehr": Ereignisse, Familien, Notizen, mit gemeinsamem Filter. */
    val ereignisListe: List<de.bgghome.gwand.api.EreignisVoll> = emptyList(),
    val familienListe: List<de.bgghome.gwand.api.FamilieVoll> = emptyList(),
    val notizenListe: List<de.bgghome.gwand.api.NotizVoll> = emptyList(),
    val listenfilter: de.bgghome.gwand.daten.Listenfilter = de.bgghome.gwand.daten.Listenfilter(),
    /** Tags des Baums (Namen) und Typlisten fuer die Filter, beim ersten Oeffnen einer Liste geladen. */
    val schlagworte: List<String> = emptyList(),
    val notizTypen: List<String> = emptyList(),
    val familienTypen: List<String> = emptyList(),

    // Personen
    val suche: String = "",
    val treffer: List<Person> = emptyList(),
    val trefferGesamt: Int = 0,
    val naechsteSeite: Int? = null,
    val sucheLaedt: Boolean = false,

    // Fotos
    val fotos: List<Medium> = emptyList(),
    val fotosGesamt: Int = 0,
    val fotosNaechste: Int? = 1,
    val fotosLaedt: Boolean = false,
    val betrachter: ViewerState? = null,

    // Mehr: Nachschlagen
    val nachschlagart: Nachschlagart = Nachschlagart.Orte,
    val nachschlagSuche: String = "",
    val orte: List<Ort> = emptyList(),
    val quellenListe: List<Quelle> = emptyList(),
    val archive: List<Archiv> = emptyList(),
    val nachschlagGesamt: Int = 0,
    val nachschlagNaechste: Int? = 1,
    val nachschlagLaedt: Boolean = false,
    val detail: Detail? = null,
    val verlauf: List<Verlaufseintrag> = emptyList(),
    val typen: Map<String, String> = emptyMap(),

    // Bearbeiten
    val ereignisTypen: List<String> = emptyList(),
    val dialog: Dialog? = null,
    val speichert: Boolean = false,
    /** Fehler beim Speichern, im offenen Formular angezeigt (die Meldungsleiste liegt hinter dem Formularfenster). */
    val formularFehler: String? = null,
    val ortVorschlaege: List<Ort> = emptyList(),
    val personVorschlaege: List<Person> = emptyList(),
    val quellVorschlaege: List<Quelle> = emptyList(),

    // Gesichter und Texterkennung an einem Bild
    val gesichter: Gesichter? = null,
    val texterkennung: Texterkennung? = null,
) {
    /** Wie [de.bgghome.gwand.api.GwClient.kann]: mit Gramps Web alles, mit Desktop nur Gemeldetes. */
    fun kann(f: String): Boolean = !mitDesktop || f in faehigkeiten

    /** Bearbeiten erst ab Editor: Beitragende duerfen nur anlegen, und fast jede Ergaenzung aendert vorhandene Datensaetze. */
    val darfBearbeiten: Boolean get() = konto?.darfBearbeiten == true
}

/** Ein Gesicht (Ausschnitt) in Prozent des Bildes: links, oben, rechts, unten. */
data class Rahmen(val l: Double, val o: Double, val r: Double, val u: Double) {
    val ganzzahlig: List<Int> get() = listOf(l, o, r, u).map { Math.round(it).toInt().coerceIn(0, 100) }
    fun enthaelt(x: Double, y: Double) = x in l..r && y in o..u
    /** Ueberdeckung zweier Rahmen (Schnitt durch Vereinigung), um erkannte Gesichter bei schon zugeordneten wegzulassen. */
    fun ueberdeckung(b: Rahmen): Double {
        val sl = maxOf(l, b.l); val so = maxOf(o, b.o); val sr = minOf(r, b.r); val su = minOf(u, b.u)
        val schnitt = maxOf(0.0, sr - sl) * maxOf(0.0, su - so)
        val vereinigung = (r - l) * (u - o) + (b.r - b.l) * (b.u - b.o) - schnitt
        return if (vereinigung <= 0) 0.0 else schnitt / vereinigung
    }
}

/** Gesichter-Ansicht eines Bildes: wer schon einen Ausschnitt hat, wer nur am Bild haengt, was der Server erkennt. */
data class Gesichter(
    val medium: String,
    val titel: String,
    val bild: String,
    val zugeordnet: List<Pair<Person, Rahmen>> = emptyList(),
    val ohneRahmen: List<Person> = emptyList(),
    val erkannt: List<Rahmen> = emptyList(),
    val laedt: Boolean = true,
)

/** Ergebnis der Texterkennung eines Bildes; [text] null = laeuft noch. */
data class Texterkennung(val medium: String, val titel: String, val text: String? = null, val fehler: String? = null)

/** Offener Bearbeiten-Dialog; die Eingaben selbst haelt das Formular, hier steht nur der Ausgangsstand. */
sealed interface Dialog {
    /** [handle] null = neue Person */
    data class PersonDialog(val handle: String?, val vorname: String = "", val nachname: String = "", val rufname: String = "", val geschlecht: Int = 2, val stand: Long? = null) : Dialog

    /**
     * Ereignis einer Person ([person]) oder Familie ([familie]); [ereignis] null = neues Ereignis.
     * [datum] null heisst: das vorhandene Datum laesst sich nicht als Eingabe darstellen ([datumText]) und bleibt.
     */
    data class EreignisDialog(
        val person: String?,
        val familie: String?,
        val ereignis: String?,
        val typ: String,
        val datum: DateForm?,
        val datumText: String,
        val ort: String?,
        val ortName: String,
        val beschreibung: String,
        val stand: Long?,
        val personStand: Long?,
        /** Alter beim Ereignis in GEDCOM-Form ("72y 3m"), wie Gramps es als Attribut "Age" am Verweis speichert; nur beim Tod. */
        val alter: String = "",
    ) : Dialog

    /** Nach dem Speichern eines Todes mit Alter, wenn die Geburt fehlt: die errechnete Geburt anbieten (wie wtAnd). */
    data class GeburtAnbieten(val person: String, val anzeige: String, val datum: DateForm) : Dialog

    data class VerwandterDialog(val zu: String, val zuName: String, val geschlechtZu: Int, val art: Verwandtschaftsart?, val familie: String? = null) : Dialog

    /** Zitat an die Person oder eines ihrer Ereignisse: (art, handle) to Beschriftung */
    data class ZitatDialog(val ziele: List<Pair<Pair<String, String>, String>>) : Dialog

    data class BeziehungDialog(val person: String) : Dialog

    data class FotoDialog(val person: String) : Dialog

    data class LoeschenDialog(val text: String, val aktion: suspend () -> Unit) : Dialog

    /** Verlauf einer Person im Profil; [eintraege] null = laedt. */
    data class ObjektVerlaufDialog(val titel: String, val eintraege: List<Verlaufseintrag>? = null) : Dialog

    /** Beziehungsdiagramm: die zweite Person fuer "Verbindung zu …" suchen. */
    data object VerbindungDialog : Dialog

    /** Verwandtschaft zwischen [von] und einer gewaehlten Person; [wege] null = noch nicht berechnet. */
    data class VerwandtschaftDialog(val von: Person, val zu: Person? = null, val wege: List<Pair<String, List<Person>>>? = null, val laedt: Boolean = false,
        /** Die Abfrage ist gescheitert: Meldung statt "keine Verwandtschaft gefunden". */
        val fehler: String? = null) : Dialog

    data class BerichtDialog(val person: Person, val grampsId: String, val berichte: List<de.bgghome.gwand.api.Bericht>? = null, val laeuft: String? = null) : Dialog

    data class ExportDialog(val laeuft: String? = null) : Dialog
    /** Externe Suche (FamilySearch, Ancestry …) fuer die Person im Profil. */
    data object ExterneSucheDialog : Dialog

    data object UeberDialog : Dialog

    /** DNA-Treffer eintragen; [vorschau] null = noch nichts geprueft, leer = der Server erkennt keine Segmente. */
    data class DnaNeuDialog(val person: String, val vorschau: List<de.bgghome.gwand.api.DnaSegment>? = null, val prueft: Boolean = false) : Dialog

    /** Zusammenfuehren: [bleibt] ist die Person im Profil, [geht] die gewaehlte zweite. */
    data class ZusammenfuehrenDialog(val bleibt: Person, val geht: Person? = null) : Dialog
}

/**
 * Das geladene Beziehungsdiagramm: [plan] null = der Server hat niemanden gefunden (keine Verbindung); [personen] sind die
 * Karten nach Handle.
 */
class Beziehungsstand(val plan: de.bgghome.gwand.daten.Beziehungsplan?, val personen: Map<String, Person>)

data class OidcFenster(val url: String, val anbieter: String)

enum class EinstellungDialog { Darstellung, Sprache }

class PdfAnzeige(val titel: String, val datei: de.bgghome.gwand.api.Datei? = null)
