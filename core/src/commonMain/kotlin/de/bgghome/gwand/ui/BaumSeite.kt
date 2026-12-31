package de.bgghome.gwand.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.bgghome.gwand.res.setting_cousins
import de.bgghome.gwand.res.setting_siblings
import de.bgghome.webtrees.nativ.res.Res as WRes
import de.bgghome.webtrees.nativ.res.action_back
import de.bgghome.webtrees.nativ.res.tree_ancestors_head
import de.bgghome.webtrees.nativ.res.tree_descendants_head
import de.bgghome.webtrees.nativ.res.tree_descendants_none
import de.bgghome.webtrees.nativ.res.tree_generations_n
import org.jetbrains.compose.resources.pluralStringResource
import de.bgghome.webtrees.nativ.res.tree_home
import de.bgghome.webtrees.nativ.res.tree_settings
import de.bgghome.webtrees.nativ.res.tree_show_cousin_spouses
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import de.bgghome.gwand.daten.BaumArt
import de.bgghome.gwand.daten.Baumbedarf
import de.bgghome.gwand.daten.Lebensspannen
import de.bgghome.gwand.res.tree_lifespans
import de.bgghome.gwand.res.tree_relationship
import de.bgghome.gwand.res.rel_separation
import de.bgghome.gwand.res.rel_separation_n
import de.bgghome.gwand.daten.Beziehung
import de.bgghome.gwand.res.tree_ancestors
import de.bgghome.gwand.res.tree_descendants
import de.bgghome.gwand.res.tree_kind
import de.bgghome.gwand.res.fan_two_way
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.nav_people
import de.bgghome.gwand.res.no_start_person
import de.bgghome.gwand.res.tree_load_failed
import de.bgghome.gwand.res.action_retry
import de.bgghome.gwand.res.tree_fan
import de.bgghome.gwand.res.tree_hourglass
import de.bgghome.webtrees.nativ.ui.tree.BaumAnsicht
import de.bgghome.webtrees.nativ.ui.tree.FamilyTreeView
import de.bgghome.webtrees.nativ.ui.tree.TreeLayout
import org.jetbrains.compose.resources.stringResource

/**
 * Der Baum: als Sanduhr, nur Vorfahren oder nur Nachkommen mit der geteilten Baumansicht (Tipp oeffnet das Profil, langer
 * Druck setzt die Person in die Mitte, die Symbole ueber und unter den Karten laden weitere Generationen) oder als Faecher.
 * Was je Art geladen wird, steht in [Baumbedarf]: so bleibt die jeweils andere Haelfte leer.
 */
@Composable
fun BaumSeite(s: Zustand, viewModel: GwViewModel, ansicht: BaumAnsicht, kompakt: Boolean, flach: Boolean = false) {
    if (s.wurzel == null) {
        // Ohne Startperson (Baum auf dem Server ohne Startperson, Konto ohne eigene Wahl) sonst nur eine leere Flaeche
        if (s.startperson == null) KeineStartperson(viewModel)
        return
    }
    val layout = remember(s.ahnentafel, s.nachkommen, s.geschwister, s.zeigeCousins, s.zeigeCousinPartner, s.darfBearbeiten) {
        val oben = s.ahnentafel
        val unten = s.nachkommen
        if (oben != null && unten != null) {
            TreeLayout.build(oben, unten, canEdit = s.darfBearbeiten, siblings = s.geschwister, cousins = s.zeigeCousins,
                cousinSpouses = s.zeigeCousins && s.zeigeCousinPartner)
        } else null
    }
    Column(Modifier.fillMaxSize()) {
    // Handy quer (flach): die Knoepfe der Leiste stehen in der Kopfzeile, die Hoehe bleibt dem Baum
    if (!s.baumVollbild && !flach) {
        BaumLeiste(s, viewModel, kurz = kompakt)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    Box(Modifier.fillMaxSize()) {
        if (s.baumFehler && layout == null && s.lebensspannen == null && s.beziehung == null) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.tree_load_failed), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.padding(8.dp))
                androidx.compose.material3.Button(onClick = { s.wurzel?.let(viewModel::baumLaden) }) { Text(stringResource(Res.string.action_retry)) }
            }
        } else if (s.baumArt == BaumArt.Faecher) {
            FaecherAnsicht(s, viewModel, kompakt)
        } else if (s.baumArt == BaumArt.Lebensspannen) {
            LebensspannenAnsicht(s, viewModel)
        } else if (s.baumArt == BaumArt.Beziehung) {
            BeziehungAnsicht(s, viewModel, kompakt)
        } else {
            FamilyTreeView(
                layout = layout,
                selected = s.profil?.handle,
                fullscreen = s.baumVollbild,
                initialScale = if (kompakt) 0.8f else 1f,
                compact = kompakt,
                onToggleFullscreen = { viewModel.baumVollbild(!s.baumVollbild) },
                onPerson = { viewModel.profilOeffnen(it.xref) },
                onPlus = { viewModel.verwandterDialog(it) },
                onExpand = { _, xref -> viewModel.vorfahrenAufklappen(xref) },
                onMakeRoot = viewModel::inDieMitte,
                onExpandDown = viewModel::nachkommenAufklappen,
                onCollapse = viewModel::nachkommenZuklappen,
                ansicht = ansicht,
                showFullscreen = true,
                // Ballons und Herz fuer Geburts- und Hochzeitstage Lebender in den naechsten Tagen
                feste = remember(s.jahrestage) { de.bgghome.gwand.daten.Jahrestage.fuerBaum(s.jahrestage, java.time.LocalDate.now()) },
            )
        }
        // Unten links, neben den runden Knoepfen der Baumansicht: oben wuerde er Karten verdecken
        // Mit Gramps Desktop gibt es das Beziehungsdiagramm nur, wenn der Server es meldet (siehe GwClient.beziehungPersonen)
        Artwahl(s.baumArt, BaumArt.entries.filter { it != BaumArt.Beziehung || s.kann("connections") }, viewModel::baumArt, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = if (flach) 8.dp else 20.dp))
    }
}
}

/** Name einer Diagrammart. */
internal fun BaumArt.text(): org.jetbrains.compose.resources.StringResource = when (this) {
    BaumArt.Sanduhr -> Res.string.tree_hourglass
    BaumArt.Vorfahren -> Res.string.tree_ancestors
    BaumArt.Nachkommen -> Res.string.tree_descendants
    BaumArt.Faecher -> Res.string.tree_fan
    BaumArt.Lebensspannen -> Res.string.tree_lifespans
    BaumArt.Beziehung -> Res.string.tree_relationship
}

/**
 * Diagrammart waehlen: ein Knopf mit Symbol und Namen der gewaehlten Art, darunter das Menue aller Arten. Ein Menue statt
 * nebeneinander liegender Knoepfe, damit auch sechs Arten am schmalen Handy Platz haben (Gramps Web: Reiter,
 * views/GrampsjsViewTree.js:530-555).
 */
@Composable
private fun Artwahl(gewaehlt: BaumArt, arten: List<BaumArt>, waehlen: (BaumArt) -> Unit, modifier: Modifier = Modifier) {
    var offen by remember { mutableStateOf(false) }
    val titel = stringResource(Res.string.tree_kind)
    val gewaehltText = stringResource(gewaehlt.text())
    Box(modifier) {
        androidx.compose.material3.FilledTonalButton(onClick = { offen = true },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 6.dp),
            // Fuer Vorleser: die Bezeichnung und die gewaehlte Art
            modifier = Modifier.semantics { contentDescription = "$titel: $gewaehltText" }) {
            ArtSymbol(gewaehlt)
            Text(gewaehltText, Modifier.padding(start = 8.dp), maxLines = 1)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(offen, onDismissRequest = { offen = false }) {
            Ueberschrift(titel)
            arten.forEach { art ->
                DropdownMenuItem(
                    text = { Text(stringResource(art.text())) },
                    leadingIcon = { ArtSymbol(art) },
                    trailingIcon = { RadioButton(gewaehlt == art, onClick = null) },
                    onClick = { offen = false; if (art != gewaehlt) waehlen(art) },
                    modifier = Modifier.semantics { selected = art == gewaehlt },
                )
            }
        }
    }
}

/**
 * Kleines Sinnbild der Diagrammart: Punkte fuer Personen, Linien fuer die Abstammung, Halbringe fuer den Faecher, versetzte
 * Balken fuer die Lebensspannen, ein Paar mit Kindern und einem Verwandten daneben fuer das Beziehungsdiagramm.
 */
@Composable
private fun ArtSymbol(art: BaumArt) {
    val farbe = androidx.compose.material3.LocalContentColor.current
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val strich = w * 0.08f
        fun punkt(x: Float, y: Float) = drawCircle(farbe, w * 0.11f, androidx.compose.ui.geometry.Offset(w * x, w * y))
        fun linie(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(farbe, androidx.compose.ui.geometry.Offset(w * x1, w * y1), androidx.compose.ui.geometry.Offset(w * x2, w * y2), strich)
        // Die Mitte, dazu zwei Personen darueber und/oder darunter
        fun oben() { linie(0.5f, 0.5f, 0.2f, 0.12f); linie(0.5f, 0.5f, 0.8f, 0.12f); punkt(0.2f, 0.12f); punkt(0.8f, 0.12f) }
        fun unten() { linie(0.5f, 0.5f, 0.2f, 0.88f); linie(0.5f, 0.5f, 0.8f, 0.88f); punkt(0.2f, 0.88f); punkt(0.8f, 0.88f) }
        when (art) {
            BaumArt.Sanduhr -> { oben(); unten(); punkt(0.5f, 0.5f) }
            BaumArt.Vorfahren -> { oben(); linie(0.5f, 0.5f, 0.5f, 0.88f); punkt(0.5f, 0.88f) }
            BaumArt.Nachkommen -> { unten(); linie(0.5f, 0.5f, 0.5f, 0.12f); punkt(0.5f, 0.12f) }
            BaumArt.Faecher -> {
                val mitte = androidx.compose.ui.geometry.Offset(w * 0.5f, w * 0.8f)
                drawCircle(farbe, w * 0.11f, mitte)
                listOf(0.26f, 0.44f).forEach { r ->
                    drawArc(farbe, 180f, 180f, false, androidx.compose.ui.geometry.Offset(mitte.x - w * r, mitte.y - w * r),
                        androidx.compose.ui.geometry.Size(2 * w * r, 2 * w * r), style = androidx.compose.ui.graphics.drawscope.Stroke(strich))
                }
            }
            BaumArt.Beziehung -> {
                linie(0.2f, 0.18f, 0.6f, 0.18f); linie(0.4f, 0.18f, 0.4f, 0.5f); linie(0.15f, 0.5f, 0.65f, 0.5f)
                linie(0.15f, 0.5f, 0.15f, 0.85f); linie(0.65f, 0.5f, 0.65f, 0.85f); linie(0.65f, 0.85f, 0.9f, 0.85f)
                punkt(0.2f, 0.18f); punkt(0.6f, 0.18f); punkt(0.15f, 0.85f); punkt(0.65f, 0.85f); punkt(0.9f, 0.85f)
            }
            BaumArt.Lebensspannen -> {
                val dick = w * 0.16f
                listOf(Triple(0.08f, 0.6f, 0.2f), Triple(0.3f, 0.92f, 0.5f), Triple(0.5f, 0.86f, 0.8f)).forEach { (von, bis, y) ->
                    drawLine(farbe, androidx.compose.ui.geometry.Offset(w * von, w * y), androidx.compose.ui.geometry.Offset(w * bis, w * y), dick,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
        }
    }
}

/** Hinweis statt leerer Flaeche, wenn noch keine Startperson feststeht; der Knopf fuehrt zur Personensuche. */
@Composable
private fun KeineStartperson(viewModel: GwViewModel) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(Res.string.no_start_person), style = MaterialTheme.typography.bodyLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.padding(8.dp))
        androidx.compose.material3.Button(onClick = { viewModel.bereich(Bereich.Personen) }) {
            Text(stringResource(Res.string.nav_people))
        }
    }
}

/** Leiste ueber dem Baum: zurueck zur vorigen Mitte, zur Startperson, Generationen, Baumansicht. */
@Composable
private fun BaumLeiste(s: Zustand, viewModel: GwViewModel, kurz: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BaumZurueck(s, viewModel)
            Spacer(Modifier.weight(1f))
            Generationen(s, viewModel, kurz)
            Baumansicht(s, viewModel)
        }
    }
}

/** Die Knoepfe der Leiste fuer die Kopfzeile (Handy quer): zurueck, Startperson, Generationen, Ansicht. */
@Composable
internal fun BaumWerkzeuge(s: Zustand, viewModel: GwViewModel) {
    if (s.wurzel == null) return
    BaumZurueck(s, viewModel)
    // In der Kopfzeile steht der Text auf der Kopffarbe: in deren Schriftfarbe statt in der Akzentfarbe
    Generationen(s, viewModel, kurz = true, textFarbe = androidx.compose.material3.LocalContentColor.current)
    Baumansicht(s, viewModel)
}

@Composable
private fun BaumZurueck(s: Zustand, viewModel: GwViewModel) {
    if (s.wurzelVerlauf.isNotEmpty()) IconButton(onClick = viewModel::vorigeMitte) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(WRes.string.action_back))
    }
    val start = s.startperson
    if (start != null && start != s.wurzel) IconButton(onClick = viewModel::zurStartperson) {
        Icon(Icons.Default.Person, stringResource(WRes.string.tree_home))
    }
}

@Composable
private fun Generationen(s: Zustand, viewModel: GwViewModel, kurz: Boolean,
                         textFarbe: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    var offen by remember { mutableStateOf(false) }
    // Je Art nur die Regler, die sie hat: Vorfahrenbaum und Faecher nur Vorfahren, Nachkommenbaum nur Nachkommen (mindestens 1)
    val nurNachkommen = s.baumArt == BaumArt.Nachkommen
    val mitNachkommen = s.baumArt == BaumArt.Sanduhr || nurNachkommen
    val nachkommenGewaehlt = if (nurNachkommen) maxOf(Baumbedarf.NACHKOMMEN_MIN, s.nachkommenGenerationen) else s.nachkommenGenerationen
    // Die Lebensspannen haben ihre eigene Zahl der Vorfahren-Generationen (Gramps Web: `lifespanChartAnc`, Vorgabe 3, mindestens 1)
    val spannen = s.baumArt == BaumArt.Lebensspannen
    // Das Beziehungsdiagramm hat statt der Generationen den Trennungsgrad (Gramps Web: "Max Degree of Separation", Vorgabe 2,
    // mindestens 0); mit einer Verbindung zu einer zweiten Person gilt er nicht, die Regel der Verbindung ersetzt ihn
    val beziehung = s.baumArt == BaumArt.Beziehung
    if (beziehung && s.verbindung != null) return
    Box {
        TextButton(onClick = { offen = true },
            colors = if (textFarbe == androidx.compose.ui.graphics.Color.Unspecified) androidx.compose.material3.ButtonDefaults.textButtonColors()
            else androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = textFarbe)) {
            // Der Nachkommenbaum hat keine Vorfahren: dort steht die Zahl seiner Generationen
            val zahl = if (nurNachkommen) nachkommenGewaehlt else if (spannen) s.spannenGenerationen else s.ahnenGenerationen
            Text(if (kurz) "${if (beziehung) s.beziehungGrad else zahl}" else if (beziehung) stringResource(Res.string.rel_separation_n, s.beziehungGrad)
                else generationenText(zahl), maxLines = 1, softWrap = false)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(offen, onDismissRequest = { offen = false }) {
            if (beziehung) {
                Ueberschrift(stringResource(Res.string.rel_separation))
                (Beziehung.GRAD_MIN..Beziehung.GRAD_MAX).forEach { n ->
                    DropdownMenuItem(
                        text = { Text("$n") },
                        leadingIcon = { RadioButton(s.beziehungGrad == n, onClick = null) },
                        onClick = { offen = false; viewModel.beziehungGrad(n) },
                    )
                }
                return@DropdownMenu
            }
            if (spannen) {
                Ueberschrift(stringResource(WRes.string.tree_ancestors_head))
                (Lebensspannen.GENERATIONEN_MIN..Lebensspannen.GENERATIONEN_MAX).forEach { n ->
                    DropdownMenuItem(
                        text = { Text(generationenText(n)) },
                        leadingIcon = { RadioButton(s.spannenGenerationen == n, onClick = null) },
                        onClick = { offen = false; viewModel.spannenGenerationen(n) },
                    )
                }
                return@DropdownMenu
            }
            if (!nurNachkommen) {
                Ueberschrift(stringResource(WRes.string.tree_ancestors_head))
                (2..6).forEach { n ->
                    DropdownMenuItem(
                        text = { Text(generationenText(n)) },
                        leadingIcon = { RadioButton(s.ahnenGenerationen == n, onClick = null) },
                        onClick = { offen = false; viewModel.generationen(ahnen = n) },
                    )
                }
            }
            if (mitNachkommen) {
                if (!nurNachkommen) HorizontalDivider()
                Ueberschrift(stringResource(WRes.string.tree_descendants_head))
                ((if (nurNachkommen) Baumbedarf.NACHKOMMEN_MIN else 0)..4).forEach { n ->
                    DropdownMenuItem(
                        text = { Text(if (n == 0) stringResource(WRes.string.tree_descendants_none) else generationenText(n)) },
                        leadingIcon = { RadioButton(nachkommenGewaehlt == n, onClick = null) },
                        onClick = { offen = false; viewModel.generationen(nachkommen = n) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Ueberschrift(text: String) = Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Zahnrad: in der Sanduhr Geschwister, Cousins und deren Partner, im Faecher der 2-Wege-Faecher; sonst (auch in den Lebensspannen und im Beziehungsdiagramm) gibt es nichts einzustellen. */
@Composable
private fun Baumansicht(s: Zustand, viewModel: GwViewModel) {
    if (s.baumArt == BaumArt.Vorfahren || s.baumArt == BaumArt.Nachkommen || s.baumArt == BaumArt.Lebensspannen || s.baumArt == BaumArt.Beziehung) return
    var offen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { offen = true }) { Icon(Icons.Default.Settings, stringResource(WRes.string.tree_settings)) }
        DropdownMenu(offen, onDismissRequest = { offen = false }) {
            if (s.baumArt == BaumArt.Faecher) {
                // In Gramps Web die Einstellung "Fan chart type" (views/treeChartDefinitions.js:454-465)
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.fan_two_way)) },
                    leadingIcon = { Checkbox(s.faecherZweiWege, onCheckedChange = null) },
                    onClick = { offen = false; viewModel.faecherZweiWege(!s.faecherZweiWege) },
                )
                return@DropdownMenu
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.setting_siblings)) },
                leadingIcon = { Checkbox(s.zeigeGeschwister, onCheckedChange = null) },
                onClick = { offen = false; viewModel.zeigeGeschwister(!s.zeigeGeschwister) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.setting_cousins)) },
                leadingIcon = { Checkbox(s.zeigeCousins && s.zeigeGeschwister, onCheckedChange = null, enabled = s.zeigeGeschwister) },
                enabled = s.zeigeGeschwister,
                onClick = { offen = false; viewModel.zeigeCousins(!s.zeigeCousins) },
            )
            val cousins = s.zeigeGeschwister && s.zeigeCousins
            DropdownMenuItem(
                text = { Text(stringResource(WRes.string.tree_show_cousin_spouses)) },
                leadingIcon = { Checkbox(s.zeigeCousinPartner && cousins, onCheckedChange = null, enabled = cousins) },
                enabled = cousins,
                onClick = { offen = false; viewModel.zeigeCousinPartner(!s.zeigeCousinPartner) },
            )
        }
    }
}

@Composable
private fun generationenText(n: Int) = pluralStringResource(WRes.plurals.tree_generations_n, n, n)
