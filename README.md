# gwAnd

**Deutsch** · [English](README.en.md)

Native Android-App für Handy und Tablet für [Gramps Web](https://www.grampsweb.org/). gwAnd spricht direkt mit der
Gramps Web API (ab 3.0), ohne eigenen Serverteil, und läuft mit selbst gehosteten Instanzen genauso wie mit gehosteten.

Kein offizielles Projekt von Gramps oder Gramps Web.

<p>
<img src="docs/screenshots/1-baum.png" width="24%" alt="Sanduhr">
<img src="docs/screenshots/2-faecher.png" width="24%" alt="Fächer">
<img src="docs/screenshots/3-profil.png" width="24%" alt="Profil">
<img src="docs/screenshots/7-gesichter.png" width="24%" alt="Gesichter">
</p>

## Funktionen

- **Baum:** sechs Diagrammarten wie in Gramps Web: Sanduhr, Vorfahren, Nachkommen, Fächer mit Farbschemata, Lebensspannen auf einer Zeitachse und das Beziehungsdiagramm mit der Verbindung zwischen zwei Personen. Frei verschieben und zoomen, Generationen wählbar, Vollbild, zurück zur vorigen Mittelperson. Verwandte direkt über das „+“ an der Karte anlegen.
- **Profil:** Zeitleiste mit Heirat und Geburten der Kinder, Familie, Fotos, Quellen, Beziehungen, Karte der Lebensstationen.
- **Suche** über alle Personen und über den ganzen Baum (Familien, Ereignisse, Orte, Quellen, Notizen, Medien). Listen für Orte, Quellen, Archive, Ereignisse, Familien, Notizen und die letzten Änderungen, am Tablet als Tabellen.
- **Bearbeiten:** Personen, Ereignisse, Familienereignisse, Eltern, Partner, Kinder, Zitate und Beziehungen. Hat jemand anderes denselben Datensatz inzwischen geändert, merkt die App das.
- **Fotos und Dokumente:** aufnehmen oder auswählen, an Personen hängen, Hauptbild festlegen; Fotoübersicht mit Betrachter, PDFs im eigenen Betrachter.
- **Gesichter:** die Gesichtserkennung des Servers schlägt Rahmen vor, ein Tipp ordnet die Person zu.
- **Texterkennung** für Dokumentfotos über den Server.
- **Verlauf** mit Rückgängig, **Zusammenführen** doppelter Personen.
- **Verwandtschaft** zwischen zwei Personen, **Berichte** (PDF) und **Export** (z. B. GEDCOM).
- **Jahrestage** mit täglicher Erinnerung, **KI-Assistent** (wenn der Server ihn anbietet), **Lesen ohne Netz**.
- Handy und Tablet; Deutsch, Englisch, Französisch, Niederländisch, Spanisch, in der App umschaltbar; Kopfbalken klassisch oder hell.

Die App beachtet die Rolle des Kontos (Gast bis Besitzer).

<p>
<img src="docs/screenshots/4-familie.png" width="24%" alt="Familie">
<img src="docs/screenshots/5-personen.png" width="24%" alt="Personen">
<img src="docs/screenshots/6-fotos.png" width="24%" alt="Fotos">
<img src="docs/screenshots/8-start.png" width="24%" alt="Start">
</p>

Die Bilder zeigen den erfundenen Demo-Baum „Falkenrath“ aus `testdaten/`.

## Neu in Version 1.9.1

Fotos hochladen mit Gramps Desktop ab Mobile Access 0.8.0: „Foto hinzufügen“ im Reiter „Fotos“ schickt das Bild mit Beschriftung und der Wahl „Als Hauptbild der Person“ an Gramps. Dort wartet es wie jede Änderung als Vorschlag mit Vorschaubild und wird erst nach „Übernehmen“ gespeichert; bis dahin steht es in gwAnd unter „Wartet in Gramps Desktop“. Bilder werden vor dem Senden auf die Größe verkleinert, die Mobile Access annimmt (4 MiB); höchstens 20 Fotos können gleichzeitig warten. Mit älteren Fassungen von Mobile Access fehlt das „+“ im Reiter „Fotos“. „Als Hauptbild“, „Gesichter“ und „Text erkennen“ am einzelnen Foto sind mit Gramps Desktop ausgeblendet, weil Mobile Access sie nicht kann. „Über gwAnd“ nennt jetzt, womit die App verbunden ist: die Version von Mobile Access (ab 0.8.0) oder der Gramps Web API. Hinweis: Mobile Access 0.5.1 bis 0.7.0 lehnte jede Änderung an Personen mit Bild ab; das ist in Mobile Access 0.8.0 behoben. Mit Gramps Web ändert sich nichts.

## Neu in Version 1.9

Diagramme wie in Gramps Web: Im Baum wählt ein Menü zwischen Sanduhr, Vorfahren, Nachkommen, Fächer, Lebensspannen und Beziehung; die gewählte Art bleibt gemerkt. Der Fächer lässt sich zoomen und verschieben, färbt nach Ereignissen, Notizen, Geburts- oder Sterbejahr, Alter, Nachname, Religion oder Häufigkeit der Vorfahren und zeigt als 2-Wege-Fächer auch Partner und Kinder. Lebensspannen zeigen je Vorfahr einen Balken auf gemeinsamer Zeitachse mit Heirat, Geburt eines Kindes und Tod. Das Beziehungsdiagramm zeigt alle Personen bis zum gewählten Trennungsgrad um die Mittelperson; „Verbindung zu …“ zeigt die Personen zwischen ihr und einer zweiten Person, ab Gramps Web API 3.27 auch über Ehen und mit dem Schalter „Nur Blutsverwandte“. Die Anordnung des Beziehungsdiagramms ist eine eigene und weicht von Gramps Web ab. Mit Gramps Desktop gibt es das Beziehungsdiagramm ab Mobile Access 0.7.0; eine Verbindung findet es dort nur zwischen Blutsverwandten. Neu mit Gramps Desktop ab Mobile Access 0.7.0: Die Startseite zeigt die Liste „Schau dir das an“, die man im Gramplet füllt; geholt wird sie beim Start und bei „Neu laden“, eine Benachrichtigung gibt es nicht.

## Neu in Version 1.8

Suche über den ganzen Baum wie in Gramps Web: Die Lupe oben findet Personen, Familien, Ereignisse, Orte, Quellen, Fundstellen, Archive, Notizen und Medien, auch in Notiztexten, mit Filter nach Art. Unter „Mehr“ gibt es neue Listen für Ereignisse, Familien und Notizen mit Filtern nach Tag, Art, Jahren und Text; am Tablet sind es Tabellen mit sortierbaren Spalten. Ereignis, Familie, Notiz und Fundstelle haben eigene Seiten. Im Profilmenü öffnet „Extern suchen …“ die Person bei FamilySearch, CompGen und sechs weiteren Seiten. Mit Gramps Desktop ab Mobile Access 0.6.0; der Export bietet dort kein GEDCOM 7 mehr an, weil Gramps Desktop es nicht schreibt.

## Neu in Version 1.7

Blog lesen wie in Gramps Web: Die neuesten Beiträge stehen auf der Startseite, alle unter „Mehr“ › Blog, jeweils mit Titelbild, formatiertem Text und Bildern. Mit Gramps Desktop ab Mobile Access 0.5.3. „Zurück“ aus einem verlinkten Profil führt wieder in den Beitrag oder die Quelle.

## Neu in Version 1.6.3

Mit Gramps Desktop bietet gwAnd nur noch an, was Mobile Access kann; Fehlermeldungen bei Bericht, DNA, Verlauf, Export, Zusammenführen und Löschen entfallen. Verwandtschaft zwischen zwei Personen und im Profil zur Startperson mit Mobile Access ab 0.5.2. Merken geht mit Gramps Desktop auf dem Handy.

## Neu in Version 1.6.2

Mit Gramps Desktop: Orte, Quellen und Archive im Bereich „Mehr“ und Quellen im Profil (Mobile Access ab 0.5.1). Keine Links mehr in den Browser, die mit Gramps Desktop ins Leere führen; „Teilen“ schickt Name und Lebensdaten. Erneutes Koppeln desselben Handys ersetzt den alten Eintrag im Gramplet.

## Neu in Version 1.6.1

Mit Gramps Desktop (Mobile Access ab 0.5.0): Was dort noch auf „Übernehmen“ wartet, steht auf der Startseite und als Hinweis im Profil; eine neue Person öffnet kein leeres Profil mehr. Der Bereich „Mehr“ zeigt einen Hinweis statt eines Fehlers. Die Namenssuche findet auch Vor- und Nachname zusammen („Heinrich Falkenrath“). Im Datumsfeld bricht „Monat“ nicht mehr um.

## Neu in Version 1.6

Notizen zeigen Formatierungen wie in Gramps: fett, kursiv, unterstrichen, Farben, Links zu Personen, Orten, Quellen und Archiven, Bilder im Text (wie in Gramps Web). Die Startseite zeigt oben die Begrüßung und das Bild, die der Betreiber in Gramps Web für den Baum festgelegt hat. Ist der Server nicht erreichbar, erklärt eine Meldung mögliche Ursachen (WLAN, Mobile Access, Firewall) statt eines technischen Fehlertextes; bei einer Adresse im Heimnetz kommt sie nach 5 statt 20 Sekunden.

## Neu in Version 1.5.2

Wird eine Anmeldung auf dem Server zurückgezogen (in Gramps Web etwa nach einem Passwortwechsel, in Mobile Access mit „Trennen“), zeigt gwAnd die Anmeldung statt einer Fehlermeldung.

## Neu in Version 1.5.1

Mit Gramps Desktop (Erweiterung Mobile Access): Das Alter beim Eintragen eines Todes geht nicht mehr verloren, es kommt im selben Schritt wie der Tod an.

## Neu in Version 1.5

Neuer Baum: Eltern mit Ehelinie, mehrere Partner, Kinder je Ehe, Kästen in Geschlechtsfarbe; Ballons für Geburtstage und ein Herz für Hochzeitstage Lebender in den nächsten sieben Tagen. Querformat: am Handy flache Kopfzeile ohne Statusleiste, am Tablet Personenliste und Profil nebeneinander. Daten: geschätzt, berechnet und von – bis eingeben und bearbeiten, Hinweis bei einem Tag, den es nicht gibt; Lebensjahre kennzeichnen ungenaue Daten mit ~, < und >. Tod: Feld Alter, ohne datierte Geburt oder Taufe bietet gwAnd die errechnete Geburt an. Eine neue Geburt oder ein neuer Tod ergänzt einen vorhandenen leeren Eintrag. Beim Hinzufügen von Verwandten zeigt gwAnd gleichnamige Personen. Fehler erscheinen als Dialog mit Kopieren und Details. Eine aus dem Browser kopierte Adresse wird auf die Serveradresse gekürzt. Neu: Verbinden mit Gramps Desktop per QR-Code über die Erweiterung [Mobile Access](https://github.com/thobgg/api4gramps-desktop) (Vorschau).

## Neu in Version 1.4.1

Verwandtschaft zu …: Scheitert die Abfrage, zeigt der Dialog die Fehlermeldung statt „Keine Verwandtschaft gefunden“; die Wege erscheinen auch, wenn die gemeinsamen Vorfahren nicht geladen werden können. In der DNA-Segmenttabelle sind „Chr.“ und „Unbekannt“ nicht mehr abgeschnitten.

## Neu in Version 1.4

Anmeldung über OIDC im Systembrowser, mit Passwort-Manager und bestehender Anmeldung beim Anmeldedienst (ab Gramps Web API 3.26, siehe Voraussetzungen). Kurze Serverstörungen melden nicht mehr ab. Baum ohne Startperson: Hinweis statt leerer Fläche, eine neu gewählte Startperson erscheint sofort. DNA wie in Gramps Web: Treffer mit Zusammenfassung, Chromosomen-Ansicht und Segmenttabelle ansehen, Treffer eintragen und löschen, Y-DNA-Haplogruppe anzeigen.

## Neu in Version 1.3

Einzelne Äste im Baum auf- und zuklappen. Vorbereitet auf Gramps Web API 3.26 (Abfragen über `MatchesQuery`).

## Neu in Version 1.2

Generationen wählen und Vollbild im Baum, PDFs und andere Dokumente bei den Fotos mit eigenem PDF-Betrachter,
Sprache und Darstellung (klassisch oder hell) im Menü, Jahrestage über 14 Tage mit dem Filter „Nur Lebende“.

<p>
<img src="docs/screenshots/9-generationen.png" width="24%" alt="Generationen wählen">
<img src="docs/screenshots/12-pdf.png" width="24%" alt="PDF-Betrachter">
<img src="docs/screenshots/10-jahrestage.png" width="24%" alt="Jahrestage">
<img src="docs/screenshots/13-hell.png" width="24%" alt="Helle Darstellung">
</p>

## Voraussetzungen

Ein Gramps-Web-Server ab API 3.0 und ein Konto darauf. Gesichts- und Texterkennung, Berichte und der Assistent
hängen davon ab, was der Server eingeschaltet hat. Android 8.0 oder neuer.

Oder Gramps Desktop 6.0 mit der Erweiterung [Mobile Access](https://github.com/thobgg/api4gramps-desktop) (Vorschau):
gwAnd verbindet sich per QR-Code im Heimnetz. Änderungen kommen in Gramps als Vorschläge an und werden erst nach dem
Übernehmen gespeichert.

<img src="https://raw.githubusercontent.com/thobgg/api4gramps-desktop/main/docs/bilder/gramplet-de.webp" width="49%" alt="Gramplet Mobile Access in Gramps Desktop">
<img src="docs/screenshots/desktop-tablet-baum.webp" width="49%" alt="gwAnd am Tablet mit einem Stammbaum aus Gramps Desktop">

Anmeldung mit Benutzername und Passwort oder über OIDC (zentraler Anmeldedienst wie Authentik oder Keycloak, Server ab API 3.21).
Ab Gramps Web API 3.26 läuft die OIDC-Anmeldung im Systembrowser, wenn der Server die Rücksprungadresse von gwAnd erlaubt:
`GRAMPSWEB_OIDC_ALLOWED_REDIRECT_URIS='["https://gwand.bgg-home.de/oidc/complete"]'`. Ohne diese Einstellung meldet
gwAnd sich wie bisher im eigenen Anmeldefenster an.

## Datenschutz

Die App spricht nur mit dem eingetragenen Server und lädt Kartenkacheln von OpenStreetMap. Google-Dienste nutzt sie
nicht. Siehe [Datenschutzerklärung](docs/DATENSCHUTZ.md).

## Aufbau

| Ordner | Inhalt |
|---|---|
| `core/` | Client für die Gramps Web API, Modelle, Übersetzer in die Baumdarstellung, ViewModel, Bildschirme |
| `app/` | Android-Hülle |
| `app4webtrees/` | Git-Submodul; daraus nutzt gwAnd Bausteine und die Baumdarstellung |
| `testdaten/` | Demo-Baum Falkenrath (CC0) und aufgezeichnete Antworten eines Testservers |
| `server/` | Compose-Datei für einen Testserver |
| `fastlane/` | Store-Texte und Bilder |

## Bauen

```
git clone --recurse-submodules https://github.com/thobgg/gwAnd.git
cd gwAnd
./gradlew :core:desktopTest :app:assembleRelease
```

Ohne `keystore.properties` bleibt der Release-Build unsigniert.

## Lizenz

GPL-3.0-or-later
