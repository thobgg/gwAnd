package de.bgghome.gwand.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.api.EreignisVoll
import de.bgghome.gwand.api.FamilieVoll
import de.bgghome.gwand.api.NotizVoll
import de.bgghome.gwand.api.ObjektErweitert
import de.bgghome.gwand.api.Verweise
import de.bgghome.gwand.daten.Anzeige
import de.bgghome.gwand.daten.Suche
import de.bgghome.gwand.daten.Listen
import de.bgghome.gwand.daten.Listenart
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.col_id
import de.bgghome.gwand.res.confidence_levels
import de.bgghome.gwand.res.detail_media
import de.bgghome.gwand.res.detail_references
import de.bgghome.gwand.res.event_participants
import de.bgghome.gwand.res.family_children
import de.bgghome.gwand.res.field_confidence
import de.bgghome.gwand.res.field_date
import de.bgghome.gwand.res.field_description
import de.bgghome.gwand.res.field_place
import de.bgghome.gwand.res.field_source
import de.bgghome.gwand.res.field_type
import de.bgghome.gwand.res.filter_all
import de.bgghome.gwand.res.filter_reset
import de.bgghome.gwand.res.filter_tag
import de.bgghome.gwand.res.more_events
import de.bgghome.gwand.res.rel_father
import de.bgghome.gwand.res.rel_mother
import de.bgghome.gwand.res.tab_notes
import de.bgghome.gwand.res.tab_sources
import de.bgghome.gwand.res.year_from
import de.bgghome.gwand.res.year_to
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// ── Filter der Listen (Ereignisse, Familien, Notizen) ────────────────

/** Tag, Art und bei Ereignissen die Jahre, wie die Filter von Gramps Web; Text kommt aus dem Suchfeld darüber. */
@Composable
fun ListenFilter(s: Zustand, viewModel: GwViewModel) {
    val f = s.listenfilter
    val typen = when (s.nachschlagart) {
        Nachschlagart.Ereignisse -> s.ereignisTypen
        Nachschlagart.Notizen -> s.notizTypen
        Nachschlagart.Familien -> s.familienTypen
        else -> emptyList()
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (s.schlagworte.isNotEmpty()) item {
            Auswahl(Res.string.filter_tag, f.tag, s.schlagworte, { it }) { viewModel.listenfilter(f.copy(tag = it)) }
        }
        if (typen.isNotEmpty()) item {
            Auswahl(Res.string.field_type, f.typ, typen, { s.typen[it] ?: it }) { viewModel.listenfilter(f.copy(typ = it)) }
        }
        if (s.nachschlagart == Nachschlagart.Ereignisse) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Jahrfeld(Res.string.year_from, f.vonJahr) { viewModel.listenfilter(f.copy(vonJahr = it)) }
                Jahrfeld(Res.string.year_to, f.bisJahr) { viewModel.listenfilter(f.copy(bisJahr = it)) }
            }
        }
        if (f.tag != null || f.typ != null || f.vonJahr.isNotBlank() || f.bisJahr.isNotBlank()) item {
            TextButton(onClick = { viewModel.listenfilter(de.bgghome.gwand.daten.Listenfilter(sortierung = f.sortierung)) }) { Text(stringResource(Res.string.filter_reset)) }
        }
    }
}

@Composable
private fun Auswahl(titel: StringResource, gewaehlt: String?, werte: List<String>, anzeige: (String) -> String, waehlen: (String?) -> Unit) {
    var offen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = gewaehlt != null, onClick = { offen = true },
            label = { Text(gewaehlt?.let(anzeige) ?: stringResource(titel), maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        DropdownMenu(offen, onDismissRequest = { offen = false }) {
            DropdownMenuItem(text = { Text(stringResource(Res.string.filter_all)) }, onClick = { offen = false; waehlen(null) })
            werte.forEach { w -> DropdownMenuItem(text = { Text(anzeige(w)) }, onClick = { offen = false; waehlen(w) }) }
        }
    }
}

@Composable
private fun Jahrfeld(titel: StringResource, wert: String, aendern: (String) -> Unit) {
    OutlinedTextField(
        wert, { neu -> aendern(neu.filter { it.isDigit() }.take(4)) }, Modifier.width(96.dp), singleLine = true,
        label = { Text(stringResource(titel)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

// ── Listen: am Handy Zeilen, am Tablet Tabelle wie Gramps Web ─────────

/** Die Einträge der gewählten Liste; [breit] zeigt Spalten wie die Tabellen von Gramps Web. */
fun LazyListScope.listenEintraege(s: Zustand, viewModel: GwViewModel, breit: Boolean) {
    when (s.nachschlagart) {
        Nachschlagart.Ereignisse -> {
            if (breit) item { Kopfzeile(Listenart.Ereignisse, s, viewModel, listOf(Spalte(Res.string.col_id, 0.6f, "gramps_id"), Spalte(Res.string.field_type, 1f, "type"), Spalte(Res.string.field_date, 1f, "date"), Spalte(Res.string.field_place, 1.5f, "place"), Spalte(Res.string.event_participants, 2f))) }
            itemsIndexed(s.ereignisListe, key = { _, e -> e.handle }) { i, e ->
                if (i >= s.ereignisListe.size - 10) LaunchedEffect(s.ereignisListe.size) { viewModel.weitereNachschlagen() }
                val p = e.profile
                val typ = p?.type?.ifBlank { null } ?: s.typen[e.type] ?: e.type
                val datum = p?.date?.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }.orEmpty()
                val ort = p?.ortsname?.ifBlank { null } ?: p?.place.orEmpty()
                val beteiligte = p?.participants?.people.orEmpty().map { Suche.personName(it.person) } +
                    p?.participants?.families.orEmpty().map { Suche.familienName(it.family) }
                if (breit) Tabellenzeile(listOf(e.grampsId to 0.6f, typ to 1f, datum to 1f, ort to 1.5f, beteiligte.joinToString(", ") to 2f)) { viewModel.ereignisOeffnen(e.handle) }
                else Zeile(listOf(typ, beteiligte.firstOrNull()).filter { !it.isNullOrBlank() }.joinToString(" · "),
                    listOf(datum, ort, e.description).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }) { viewModel.ereignisOeffnen(e.handle) }
            }
        }
        Nachschlagart.Familien -> {
            if (breit) item { Kopfzeile(Listenart.Familien, s, viewModel, listOf(Spalte(Res.string.col_id, 0.6f, "gramps_id"), Spalte(Res.string.rel_father, 1.5f, "surname"), Spalte(Res.string.rel_mother, 1.5f), Spalte(Res.string.field_date, 1f), Spalte(Res.string.family_children, 0.6f))) }
            itemsIndexed(s.familienListe, key = { _, f -> f.handle }) { i, f ->
                if (i >= s.familienListe.size - 10) LaunchedEffect(s.familienListe.size) { viewModel.weitereNachschlagen() }
                val p = f.profile
                val vater = p?.father?.takeIf { it.vorhanden }?.let(Suche::personName).orEmpty()
                val mutter = p?.mother?.takeIf { it.vorhanden }?.let(Suche::personName).orEmpty()
                val heirat = p?.marriage?.date?.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }.orEmpty()
                if (breit) Tabellenzeile(listOf(f.grampsId to 0.6f, vater to 1.5f, mutter to 1.5f, heirat to 1f, (p?.children?.size ?: 0).toString() to 0.6f)) { viewModel.familieOeffnen(f.handle) }
                else Zeile(p?.let(Suche::familienName)?.ifBlank { null } ?: f.grampsId, listOf(heirat, f.grampsId).filter { it.isNotBlank() }.joinToString(" · ")) { viewModel.familieOeffnen(f.handle) }
            }
        }
        Nachschlagart.Notizen -> {
            if (breit) item { Kopfzeile(Listenart.Notizen, s, viewModel, listOf(Spalte(Res.string.col_id, 0.6f, "gramps_id"), Spalte(Res.string.field_type, 1f, "type"), Spalte(Res.string.tab_notes, 4f, "text"))) }
            itemsIndexed(s.notizenListe, key = { _, n -> n.handle }) { i, n ->
                if (i >= s.notizenListe.size - 10) LaunchedEffect(s.notizenListe.size) { viewModel.weitereNachschlagen() }
                val typ = s.typen[n.type] ?: n.type
                val text = Suche.anriss(n.text.string, if (breit) 200 else 120)
                if (breit) Tabellenzeile(listOf(n.grampsId to 0.6f, typ to 1f, text to 4f)) { viewModel.notizOeffnen(n.handle) }
                else Zeile(text.ifBlank { n.grampsId }, listOf(typ, n.grampsId).filter { it.isNotBlank() }.joinToString(" · ")) { viewModel.notizOeffnen(n.handle) }
            }
        }
        else -> {}
    }
}

/** Eine Tabellenspalte; mit [schluessel] lässt sie sich wie in Gramps Web durch Antippen sortieren. */
private class Spalte(val titel: StringResource, val gewicht: Float, val schluessel: String? = null)

@Composable
private fun Kopfzeile(art: Listenart, s: Zustand, viewModel: GwViewModel, spalten: List<Spalte>) {
    val sortiert = Listen.sortierung(art, s.listenfilter)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        spalten.forEach { sp ->
            val pfeil = when (sortiert) { sp.schluessel -> " ▲"; "-${sp.schluessel}" -> " ▼"; else -> "" }
            Text(stringResource(sp.titel) + pfeil,
                Modifier.weight(sp.gewicht).let { m -> sp.schluessel?.let { k -> m.clickable { viewModel.listeSortieren(art, k) } } ?: m }.padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                color = if (pfeil.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider()
}

@Composable
private fun Tabellenzeile(zellen: List<Pair<String, Float>>, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        zellen.forEach { (t, g) -> Text(t, Modifier.weight(g), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

// ── Detailseiten: Ereignis, Familie, Notiz, Fundstelle ────────────────

fun LazyListScope.ereignisDetail(e: EreignisVoll, s: Zustand, viewModel: GwViewModel) {
    val p = e.profile
    val typ = p?.type?.ifBlank { null } ?: s.typen[e.type] ?: e.type
    kopf(p?.summary?.ifBlank { null } ?: typ, listOf(typ, e.grampsId))
    p?.date?.takeIf { it.isNotBlank() }?.let { d -> ueber(Res.string.field_date); textZeile(Anzeige.anzeigeDatum(d)) }
    val ort = p?.ortsname?.ifBlank { null } ?: p?.place?.ifBlank { null }
    if (ort != null) {
        ueber(Res.string.field_place)
        item {
            Text(ort, Modifier.fillMaxWidth().clickable(enabled = e.place.isNotBlank()) { viewModel.ortOeffnen(e.place) }.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyLarge, color = if (e.place.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
    if (e.description.isNotBlank()) { ueber(Res.string.field_description); textZeile(e.description) }
    val personen = p?.participants?.people.orEmpty()
    val familien = p?.participants?.families.orEmpty()
    if (personen.isNotEmpty() || familien.isNotEmpty()) {
        ueber(Res.string.event_participants)
        items(personen) { t ->
            Zeile(Suche.personName(t.person), listOf(t.role, Anzeige.lebensdaten(t.person.birth, t.person.death)).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }) {
                viewModel.profilOeffnen(t.person.handle)
            }
        }
        items(familien) { t -> Zeile(Suche.familienName(t.family), t.role.ifBlank { null }) { viewModel.familieOeffnen(t.family.handle) } }
    }
    erweitert(e.extended, viewModel)
}

fun LazyListScope.familieDetail(f: FamilieVoll, s: Zustand, viewModel: GwViewModel) {
    val p = f.profile
    kopf(p?.let(Suche::familienName)?.ifBlank { null } ?: f.grampsId, listOf(p?.relationship.orEmpty(), f.grampsId))
    listOf(Res.string.rel_father to p?.father, Res.string.rel_mother to p?.mother).forEach { (titel, person) ->
        if (person != null && person.vorhanden) {
            ueber(titel)
            item { Zeile(Suche.personName(person), Anzeige.lebensdaten(person.birth, person.death).ifBlank { null }) { viewModel.profilOeffnen(person.handle) } }
        }
    }
    val ereignisse = p?.events.orEmpty().filter { !it.leer }
    if (ereignisse.isNotEmpty()) {
        ueber(Res.string.more_events)
        items(ereignisse) { e ->
            // Das Profil eines Ereignisses hat kein Handle: nur anzeigen, nicht antippbar
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(e.type, style = MaterialTheme.typography.bodyLarge)
                val zusatz = listOf(e.date.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }.orEmpty(), e.ortsname.ifBlank { e.place }).filter { it.isNotBlank() }.joinToString(" · ")
                if (zusatz.isNotBlank()) Text(zusatz, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    val kinder = p?.children.orEmpty()
    if (kinder.isNotEmpty()) {
        ueber(Res.string.family_children)
        items(kinder) { k -> Zeile(Suche.personName(k), Anzeige.lebensdaten(k.birth, k.death).ifBlank { null }) { viewModel.profilOeffnen(k.handle) } }
    }
    erweitert(f.extended, viewModel)
}

fun LazyListScope.notizDetail(n: NotizVoll, s: Zustand, viewModel: GwViewModel) {
    kopf(s.typen[n.type] ?: n.type, listOf(n.grampsId))
    item {
        NotizAnzeige(n.text, viewModel::verweisOeffnen, { viewModel.bildUrl(it, null, 800) }, viewModel::notizbildOeffnen,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), stil = MaterialTheme.typography.bodyLarge)
    }
    verweise(n.profile?.references, viewModel)
}

fun LazyListScope.zitatDetail(z: de.bgghome.gwand.api.ZitatVoll, s: Zustand, viewModel: GwViewModel) {
    val p = z.profile
    kopf(z.page.ifBlank { z.grampsId }, listOf(z.grampsId))
    if (z.quelle.isNotBlank()) {
        ueber(Res.string.field_source)
        item { Zeile(p?.source?.title?.ifBlank { null } ?: z.quelle, p?.source?.author?.ifBlank { null }) { viewModel.quelleOeffnen(z.quelle) } }
    }
    p?.date?.takeIf { it.isNotBlank() }?.let { d -> ueber(Res.string.field_date); textZeile(Anzeige.anzeigeDatum(d)) }
    ueber(Res.string.field_confidence)
    item {
        val stufen = stringResource(Res.string.confidence_levels).split('|')
        Text(stufen.getOrElse(z.confidence) { "" }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge)
    }
    erweitert(z.extended, viewModel)
    verweise(p?.references, viewModel)
}

private fun LazyListScope.textZeile(text: String) {
    item { Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyLarge) }
}

/** Notizen, Fundstellen und Medien eines Objekts (aus `extend=all`), private ausgelassen. */
private fun LazyListScope.erweitert(x: ObjektErweitert?, viewModel: GwViewModel) {
    val notizen = x?.notes.orEmpty().filter { !it.private && !de.bgghome.gwand.daten.Importnotiz.ist(it.type) && it.text.string.isNotBlank() }
    if (notizen.isNotEmpty()) {
        ueber(Res.string.tab_notes)
        items(notizen) { n -> NotizAnzeige(n.text, viewModel::verweisOeffnen, { viewModel.bildUrl(it, null, 800) }, viewModel::notizbildOeffnen, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
    }
    val zitate = x?.citations.orEmpty().filter { !it.private }
    if (zitate.isNotEmpty()) {
        ueber(Res.string.tab_sources)
        items(zitate) { z -> Zeile(z.page.ifBlank { z.grampsId }, null) { viewModel.zitatOeffnen(z.handle) } }
    }
    val medien = x?.media.orEmpty().filter { !it.private }
    if (medien.isNotEmpty()) {
        ueber(Res.string.detail_media)
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(medien) { m ->
                    Column(Modifier.width(110.dp).clickable { viewModel.notizbildOeffnen(m.handle) }) {
                        if (m.hatVorschau) coil3.compose.AsyncImage(
                            model = viewModel.bildUrl(m.handle, null, 300), contentDescription = m.desc.ifBlank { null },
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Text(m.desc.ifBlank { m.dateiname }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Wer auf das Objekt verweist: Personen und Familien antippbar, Ereignisse als Text (ihr Profil hat kein Handle). */
private fun LazyListScope.verweise(v: Verweise?, viewModel: GwViewModel) {
    val personen = v?.person.orEmpty().filter { it.vorhanden }
    val familien = v?.family.orEmpty().filter { it.handle.isNotBlank() }
    val ereignisse = v?.event.orEmpty()
    // Fundstellen, Orte und Medien kommen ohne Handle: als Text
    val weitere = v?.citation.orEmpty().map { listOf(it.source.title, it.page).filter { t -> t.isNotBlank() }.joinToString(" · ").ifBlank { it.grampsId } } +
        v?.place.orEmpty().map { it.name.ifBlank { it.grampsId } } + v?.media.orEmpty().map { it.grampsId }
    if (personen.isEmpty() && familien.isEmpty() && ereignisse.isEmpty() && weitere.isEmpty()) return
    ueber(Res.string.detail_references)
    items(personen) { p -> Zeile(Suche.personName(p), Anzeige.lebensdaten(p.birth, p.death).ifBlank { null }) { viewModel.profilOeffnen(p.handle) } }
    items(familien) { f -> Zeile(Suche.familienName(f), null) { viewModel.familieOeffnen(f.handle) } }
    items(ereignisse) { e ->
        Text(listOf(e.summary.ifBlank { e.type }, e.date.takeIf { it.isNotBlank() }?.let { Anzeige.anzeigeDatum(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    items(weitere) { w ->
        Text(w, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
