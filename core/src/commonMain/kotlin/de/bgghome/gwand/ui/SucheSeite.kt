package de.bgghome.gwand.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.daten.Suche
import de.bgghome.gwand.daten.Typnamen
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.entries_count
import de.bgghome.gwand.res.profile_back
import de.bgghome.gwand.res.search_all_hint
import de.bgghome.gwand.res.search_close
import de.bgghome.gwand.res.search_min
import de.bgghome.gwand.res.search_none
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Suche über alles wie in Gramps Web: ein Feld, darunter die Objektarten zum Antippen (keine gewählt = alle),
 * die Treffer mit Art, Titel und Zusatz; ein Tipp öffnet die passende Seite.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SucheSeite(a: Suchansicht, s: Zustand, viewModel: GwViewModel) {
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (a.text.isEmpty()) runCatching { fokus.requestFocus() } }
    val sprache = java.util.Locale.getDefault().language
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = viewModel::allesSucheSchliessen) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.profile_back)) } },
                title = {
                    TextField(
                        a.text, viewModel::allesSuchen, Modifier.fillMaxWidth().focusRequester(fokus), singleLine = true,
                        placeholder = { Text(stringResource(Res.string.search_all_hint)) },
                        trailingIcon = { if (a.text.isNotEmpty()) IconButton(onClick = { viewModel.allesSuchen("") }) { Icon(Icons.Default.Close, stringResource(Res.string.search_close)) } },
                        colors = kopfFarben().titleContentColor.let { f ->
                            TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedTextColor = f, unfocusedTextColor = f, cursorColor = f, focusedIndicatorColor = f, unfocusedIndicatorColor = f.copy(alpha = 0.5f),
                                focusedPlaceholderColor = f.copy(alpha = 0.7f), unfocusedPlaceholderColor = f.copy(alpha = 0.7f),
                                focusedTrailingIconColor = f, unfocusedTrailingIconColor = f)
                        },
                    )
                },
                colors = kopfFarben(),
            )
        },
    ) { innen ->
        Column(Modifier.fillMaxSize().padding(innen)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Suche.ARTEN) { (art, klasse) ->
                    FilterChip(selected = art in a.arten, onClick = { viewModel.allesSucheArt(art) }, label = { Text(Typnamen.klasse(klasse, sprache)) })
                }
            }
            val hinweis = when {
                a.text.trim().length < 2 -> stringResource(Res.string.search_min)
                a.gesucht && a.treffer.isEmpty() && !a.laedt -> stringResource(Res.string.search_none)
                a.gesucht -> pluralStringResource(Res.plurals.entries_count, a.gesamt, a.gesamt)
                else -> ""
            }
            if (hinweis.isNotEmpty()) Text(hinweis, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(a.treffer, key = { _, t -> t.art + t.handle }) { i, t ->
                    if (i >= a.treffer.size - 5) LaunchedEffect(a.treffer.size) { viewModel.weitereSuche() }
                    Trefferzeile(t, s, sprache) { viewModel.trefferOeffnen(t) }
                }
                if (a.laedt) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
            }
        }
    }
}

@Composable
private fun Trefferzeile(t: de.bgghome.gwand.api.Suchtreffer, s: Zustand, sprache: String, onClick: () -> Unit) {
    val z = Suche.zeile(t) { s.typen[it] ?: it }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Typnamen.klasse(Suche.klasse(t.art), sprache), Modifier.width(84.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(Modifier.weight(1f)) {
            Text(z.titel, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (z.zusatz.isNotBlank()) Text(z.zusatz, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
