# gwAnd

[Deutsch](README.md) · **English**

Native Android app for phones and tablets for [Gramps Web](https://www.grampsweb.org/). gwAnd talks directly to the
Gramps Web API (3.0 or later), without a server part of its own, and works with self-hosted and hosted instances alike.

Not an official Gramps or Gramps Web project.

<p>
<img src="docs/screenshots/1-baum.png" width="24%" alt="Hourglass chart">
<img src="docs/screenshots/2-faecher.png" width="24%" alt="Fan chart">
<img src="docs/screenshots/3-profil.png" width="24%" alt="Profile">
<img src="docs/screenshots/7-gesichter.png" width="24%" alt="Faces">
</p>

## Features

- **Tree:** six chart types as in Gramps Web: hourglass, ancestors, descendants, fan chart with colour schemes, lifespans on a time axis, and the relationship chart with the connection between two people. Pan and zoom freely, choose the number of generations, full screen, back to the previous centre person. Add relatives right from the "+" on a card.
- **Profile:** timeline including marriage and births of children, family, photos, sources, associations, map of places.
- **Search** across all people and across the whole tree (families, events, places, sources, notes, media). Lists of places, sources, repositories, events, families, notes and recent changes, shown as tables on tablets.
- **Editing:** people, events, family events, parents, partners, children, citations and associations. If someone else has changed the same record in the meantime, the app notices.
- **Photos and documents:** take or pick, attach to people, set the main picture; photo overview with viewer, PDFs in a built-in viewer.
- **Faces:** the server's face detection suggests boxes, one tap assigns the person.
- **Text recognition** for document photos via the server.
- **History** with undo, **merge** duplicate people.
- **Relationship** between two people, **reports** (PDF) and **export** (e.g. GEDCOM).
- **Anniversaries** with a daily reminder, **AI assistant** (if the server offers it), **offline reading**.
- Phone and tablet; English, German, French, Dutch, Spanish, switchable in the app; classic or light top bar.

The app respects the account's role (guest to owner).

<p>
<img src="docs/screenshots/4-familie.png" width="24%" alt="Family">
<img src="docs/screenshots/5-personen.png" width="24%" alt="People">
<img src="docs/screenshots/6-fotos.png" width="24%" alt="Photos">
<img src="docs/screenshots/8-start.png" width="24%" alt="Home">
</p>

The screenshots show the fictional demo tree "Falkenrath" from `testdaten/` (German UI).

## New in version 1.9.1

Uploading photos with Gramps Desktop from Mobile Access 0.8.0: “Add photo” on the “Photos” tab sends the picture with its caption and the choice “Main photo of the person” to Gramps. There it waits as a proposal with a thumbnail, like every change, and is only saved after “Accept”; until then gwAnd lists it under “Waiting in Gramps Desktop”. Pictures are reduced before sending to the size Mobile Access accepts (4 MiB); at most 20 photos can wait at the same time. With older releases of Mobile Access the “+” on the “Photos” tab is missing. “Use as main photo”, “Faces” and “Recognise text” on a single photo are hidden with Gramps Desktop because Mobile Access cannot do them. “About gwAnd” now says what the app is connected to: the version of Mobile Access (0.8.0 or later) or of the Gramps Web API. Note: Mobile Access 0.5.1 to 0.7.0 rejected every change to people with a picture; this is fixed in Mobile Access 0.8.0. Nothing changes with Gramps Web.

## New in version 1.9

Charts as in Gramps Web: in the tree, a menu switches between hourglass, ancestors, descendants, fan, lifespans and relationship; the chosen type is remembered. The fan chart can be zoomed and panned, colours by events, notes, year of birth or death, age, surname, religion or how often an ancestor occurs, and as a two-way fan also shows partners and children. Lifespans show one bar per ancestor on a shared time axis with marriage, birth of a child and death. The relationship chart shows everyone up to the chosen degree of separation around the centre person; “Connection to …” shows the people between that person and a second one, from Gramps Web API 3.27 also across marriages and with the switch “Blood relatives only”. The layout of the relationship chart is gwAnd’s own and differs from Gramps Web. With Gramps Desktop the relationship chart needs Mobile Access 0.7.0; there it finds a connection between blood relatives only. New with Gramps Desktop from Mobile Access 0.7.0: the home page shows the list “Look at this” that you fill in the Gramplet; it is fetched at start and on “Reload”, there is no notification.

## New in version 1.8

Search the whole tree as in Gramps Web: the magnifier at the top finds people, families, events, places, sources, citations, repositories, notes and media, including note texts, with a filter by type. Under “More” there are new lists of events, families and notes with filters by tag, type, years and text; on tablets they are tables with sortable columns. Event, family, note and citation have their own pages. In the profile menu, “External search …” opens the person at FamilySearch, CompGen and six other sites. With Gramps Desktop from Mobile Access 0.6.0; export no longer offers GEDCOM 7 there because Gramps Desktop does not write it.

## New in version 1.7

Read the blog as in Gramps Web: the latest posts on the home page, all of them under “More” › Blog, with cover image, formatted text and pictures. With Gramps Desktop from Mobile Access 0.5.3. “Back” from a linked profile returns to the post or source.

## New in version 1.6.3

With Gramps Desktop, gwAnd only offers what Mobile Access can do; no more error messages for report, DNA, history, export, merge and delete. Relationship between two people, and to the home person in the profile, with Mobile Access 0.5.2 or later. Bookmarks work on the phone with Gramps Desktop.

## New in version 1.6.2

With Gramps Desktop: places, sources and repositories in the “More” tab and sources in the profile (Mobile Access 0.5.1 or later). No more browser links that lead nowhere with Gramps Desktop; “Share” sends name and life dates. Pairing the same phone again replaces its earlier entry in the gramplet.

## New in version 1.6.1

With Gramps Desktop (Mobile Access 0.5.0 or later): changes still waiting for “Accept” there are listed on the home page and shown as a hint in the profile; a new person no longer opens an empty profile. The “More” tab shows a hint instead of an error. Name search also finds given name and surname together (“Heinrich Falkenrath”). In the date field, “Month” no longer wraps.

## New in version 1.6

Notes show formatting as in Gramps: bold, italic, underline, colours, links to people, places, sources and repositories, pictures in the text (as in Gramps Web). The home page shows the welcome note and picture that the operator set for the tree in Gramps Web. If the server cannot be reached, a message explains possible causes (Wi-Fi, Mobile Access, firewall) instead of a technical error; for an address in a home network it appears after 5 instead of 20 seconds.

## New in version 1.5.2

When the server withdraws a sign-in (in Gramps Web for example after a password change, in Mobile Access with "Disconnect"), gwAnd shows the sign-in instead of an error message.

## New in version 1.5.1

With Gramps Desktop (Mobile Access extension): the age entered with a death is no longer lost; it arrives in the same step as the death.

## New in version 1.5

New tree: parents with a marriage line, several partners, children per marriage, boxes in gender colour; balloons for birthdays and a heart for wedding anniversaries of living people in the next seven days. Landscape: a flat header without status bar on phones, person list and profile side by side on tablets. Dates: enter and edit estimated, calculated and from–to dates, with a hint for a day that does not exist; life spans mark uncertain dates with ~, < and >. Death: an age field; without a dated birth or baptism gwAnd offers the calculated birth. A new birth or death fills an existing empty entry. When adding a relative, gwAnd shows people with the same name. Errors appear as a dialog with Copy and Details. An address copied from the browser is shortened to the server address. New: connect to Gramps Desktop by QR code through the extension [Mobile Access](https://github.com/thobgg/api4gramps-desktop) (preview).

## New in version 1.4.1

Relationship to …: if the query fails, the dialog shows the error message instead of "No relationship found"; the paths also appear when the common ancestors cannot be loaded. In the DNA segment table, "Chr." and "Unknown" are no longer cut off.

## New in version 1.4

OIDC sign-in in the system browser, with password manager and existing session at the identity provider (Gramps Web API 3.26 or newer, see requirements). Short server outages no longer sign you out. Tree without a start person: a hint instead of an empty screen, a newly chosen start person shows up right away. DNA as in Gramps Web: view matches with summary, chromosome view and segment table, add and delete matches, show the Y-DNA haplogroup.

## New in version 1.3

Expand and collapse single branches in the tree. Ready for Gramps Web API 3.26 (queries through `MatchesQuery`).

## New in version 1.2

Choose generations and full screen in the tree, PDFs and other documents with the photos and a built-in PDF viewer,
language and appearance (classic or light) in the menu, anniversaries over 14 days with a "living only" filter.

<p>
<img src="docs/screenshots/9-generationen.png" width="24%" alt="Choose generations">
<img src="docs/screenshots/12-pdf.png" width="24%" alt="PDF viewer">
<img src="docs/screenshots/10-jahrestage.png" width="24%" alt="Anniversaries">
<img src="docs/screenshots/13-hell.png" width="24%" alt="Light appearance">
</p>

## Requirements

A Gramps Web server with API 3.0 or later and an account on it. Face and text recognition, reports and the assistant
depend on what the server has enabled. Android 8.0 or later.

Or Gramps Desktop 6.0 with the extension [Mobile Access](https://github.com/thobgg/api4gramps-desktop) (preview): gwAnd
connects by QR code in the home network. Changes arrive in Gramps as proposals and are saved only after accepting them.

<img src="https://raw.githubusercontent.com/thobgg/api4gramps-desktop/main/docs/bilder/gramplet-en.webp" width="49%" alt="Mobile Access gramplet in Gramps Desktop">
<img src="docs/screenshots/desktop-tablet-baum-en.webp" width="49%" alt="gwAnd on a tablet with a family tree from Gramps Desktop">

Sign-in with user name and password or via OIDC (single sign-on such as Authentik or Keycloak, server with API 3.21 or newer).
From Gramps Web API 3.26, OIDC sign-in runs in the system browser if the server allows gwAnd's redirect URI:
`GRAMPSWEB_OIDC_ALLOWED_REDIRECT_URIS='["https://gwand.bgg-home.de/oidc/complete"]'`. Without this setting, gwAnd
signs in through its own sign-in window as before.

## Privacy

The app only talks to the server you enter and loads map tiles from OpenStreetMap. It does not use Google
services. See the [privacy policy](docs/DATENSCHUTZ.md#english).

## Layout

| Folder | Contents |
|---|---|
| `core/` | Gramps Web API client, models, translation into the tree view, ViewModel, screens |
| `app/` | Android shell |
| `app4webtrees/` | git submodule; gwAnd reuses building blocks and the tree view from it |
| `testdaten/` | demo tree Falkenrath (CC0) and recorded responses of a test server |
| `server/` | compose file for a test server |
| `fastlane/` | store texts and images |

## Building

```
git clone --recurse-submodules https://github.com/thobgg/gwAnd.git
cd gwAnd
./gradlew :core:desktopTest :app:assembleRelease
```

Without `keystore.properties` the release build stays unsigned.

## License

GPL-3.0-or-later
