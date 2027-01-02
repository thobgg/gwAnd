package de.bgghome.gwand.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.daten.Beziehung
import de.bgghome.gwand.daten.Beziehungskarte
import de.bgghome.gwand.daten.Beziehungsplan
import de.bgghome.gwand.daten.Punkt
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.rel_blood_only
import de.bgghome.gwand.res.rel_connect
import de.bgghome.gwand.res.rel_disconnect
import de.bgghome.gwand.res.rel_no_connection
import de.bgghome.gwand.res.rel_no_blood_relation
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.webtrees.nativ.res.Res as WRes
import de.bgghome.webtrees.nativ.res.person_private
import de.bgghome.webtrees.nativ.res.tree_center
import de.bgghome.webtrees.nativ.res.tree_fit
import de.bgghome.webtrees.nativ.res.tree_fullscreen
import de.bgghome.webtrees.nativ.res.tree_zoom_in
import de.bgghome.webtrees.nativ.res.tree_zoom_out
import de.bgghome.webtrees.nativ.ui.Avatar
import de.bgghome.webtrees.nativ.ui.fillForSex
import de.bgghome.webtrees.nativ.ui.forSex
import de.bgghome.webtrees.nativ.ui.treeColors
import org.jetbrains.compose.resources.stringResource
import kotlin.math.max
import kotlin.math.min

/** Zoomgrenzen wie in der Baumansicht; "Alles zeigen" darf darunter gehen. */
private const val ZOOM_KLEINST = 0.2f
private const val ZOOM_GROESST = 2.5f
/** Passt das ganze Diagramm mindestens in dieser Groesse auf den Schirm, wird es ganz gezeigt, sonst die Mittelperson. */
private const val LESBAR = 0.45f
/** Darunter sind die Karten nur noch Kaesten in der Farbe des Geschlechts. */
private const val NUR_KASTEN = 0.3f

/** Groesste Seite der Zeichenflaeche in Bildpunkten, die Compose in jedem Fall angeben kann (15 Bit je Seite). */
private const val GROESSTE_SEITE = 32000f

/**
 * Meldung, wenn der Server niemanden liefert. Sucht er zwischen zwei Personen nur ueber Blutsverwandte – Gramps Desktop
 * und Gramps Web vor API 3.27 kennen nur `RelationshipPathBetween`, ab 3.27 der Schalter „Nur Blutsverwandte" –, kann
 * es trotzdem eine angeheiratete Verbindung geben; dann heisst es „Keine Blutsverwandtschaft gefunden".
 */
internal fun keineVerbindungText(zweitePerson: Boolean, blutFilter: Boolean, nurBlut: Boolean): org.jetbrains.compose.resources.StringResource =
    if (zweitePerson && (!blutFilter || nurBlut)) Res.string.rel_no_blood_relation else Res.string.rel_no_connection

/**
 * Beziehungsdiagramm nach Gramps Web ("Relationship Graph", components/GrampsjsRelationshipChart.js,
 * charts/RelationshipChart.js): alle Personen bis zum gewaehlten Trennungsgrad um die Mittelperson oder, mit "Verbindung
 * zu …", die Personen zwischen ihr und einer zweiten Person (views/treeChartDefinitions.js:235-307). Zwei Finger zoomen
 * und verschieben, Tipp oeffnet das Profil, langer Druck macht die Person zur Mitte. Die Anordnung rechnet [Beziehung];
 * sie ist eine eigene, weil es Graphviz hier nicht gibt.
 */
@Composable
fun BeziehungAnsicht(s: Zustand, viewModel: GwViewModel, kompakt: Boolean, modifier: Modifier = Modifier) {
    val stand = s.beziehung
    val plan = stand?.plan
    Box(modifier.fillMaxSize()) {
        when {
            stand == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            // Der Server findet niemanden, wenn nichts die beiden verbindet (views/GrampsjsViewTree.js:571-579)
            plan == null || plan.karten.isEmpty() -> Text(stringResource(keineVerbindungText(s.verbindung != null, s.blutFilter, s.nurBlut)), Modifier.align(Alignment.Center).padding(32.dp),
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            else -> BeziehungFlaeche(
                plan, stand.personen, hervor = setOfNotNull(s.wurzel, s.verbindung?.xref), gewaehlt = s.profil?.handle,
                vollbild = s.baumVollbild, kompakt = kompakt, onPerson = { viewModel.profilOeffnen(it.xref) }, onMitte = viewModel::inDieMitte,
                onVollbild = { viewModel.baumVollbild(!s.baumVollbild) },
            )
        }
        Verbindungswahl(s.verbindung, s.nurBlut, s.blutFilter, onSuchen = viewModel::verbindungDialog, onEntfernen = { viewModel.verbindungZu(null) },
            onNurBlut = viewModel::nurBlut, modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/**
 * Oben links: der Knopf "Verbindung zu …" oder, solange eine Verbindung gezeigt wird, ein Chip mit dem Namen der zweiten
 * Person (das Kreuz entfernt die Verbindung, ein Tipp waehlt eine andere) und der Schalter "Nur Blutsverwandte". Den
 * Schalter gibt es nur, wenn der Server die Regel dafuer hat ([blutFilter], Gramps Web API ab 3.27).
 */
@Composable
internal fun Verbindungswahl(zweite: Person?, nurBlut: Boolean, blutFilter: Boolean, onSuchen: () -> Unit, onEntfernen: () -> Unit,
                             onNurBlut: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (zweite == null) {
            FilledTonalButton(onClick = onSuchen) { Text(stringResource(Res.string.rel_connect), maxLines = 1) }
            return@Column
        }
        val entfernen = stringResource(Res.string.rel_disconnect)
        InputChip(
            selected = true, onClick = onSuchen,
            label = { Text(zweite.name, Modifier.widthIn(max = 220.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Default.Close, entfernen, Modifier.size(InputChipDefaults.IconSize).clickable(onClick = onEntfernen)) },
        )
        if (blutFilter) FilterChip(
            selected = nurBlut, onClick = { onNurBlut(!nurBlut) }, label = { Text(stringResource(Res.string.rel_blood_only), maxLines = 1) },
            // Ueber dem Diagramm: nicht durchsichtig
            colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }
}

/** Die Zeichenflaeche mit ihren Knoepfen; ohne ViewModel, damit sie sich fuer sich pruefen laesst (BeziehungBildTest). */
@Composable
internal fun BeziehungFlaeche(
    plan: Beziehungsplan, personen: Map<String, Person>, hervor: Set<String>, gewaehlt: String?, vollbild: Boolean, kompakt: Boolean,
    onPerson: (Person) -> Unit, onMitte: (Person) -> Unit, onVollbild: () -> Unit, modifier: Modifier = Modifier,
) {
    val farben = treeColors
    val linie = farben.connector
    val grund = farben.canvas ?: MaterialTheme.colorScheme.background
    val ringe = MaterialTheme.colorScheme.onSurfaceVariant
    val dichte = LocalDensity.current.density
    val haptik = LocalHapticFeedback.current
    val kb = plan.masse.karteB.toFloat()
    val kh = plan.masse.karteH.toFloat()

    val stand = LocalDiagramme.current?.beziehung ?: remember { Flaechenstand() }
    var massstab by stand.massstab
    var versatz by stand.versatz
    var kleinster by stand.grenze

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val b = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val pb = plan.breite.toFloat() * dichte
        val ph = plan.hoehe.toFloat() * dichte
        // Sehr grosse Diagramme: Compose kann die Groesse einer Flaeche nur begrenzt angeben (je Seite bis 32767 Bildpunkte
        // ist immer moeglich, androidx.compose.ui.unit.Constraints). Darueber wird die Flaeche in groeberen Einheiten
        // aufgebaut und entsprechend staerker vergroessert gezeichnet; das Bild bleibt gleich.
        val grob = max(1f, max(pb, ph) / GROESSTE_SEITE)
        val innen = dichte / grob
        val passung = min(b / pb, h / ph)

        // Wie "Fit to window" in Gramps Web (charts/ChartViewport.js:250-254): verkleinert, vergroessert nie ueber 1:1
        fun allesZeigen() {
            val f = passung.coerceIn(0.03f, 1f)
            kleinster = min(ZOOM_KLEINST, f)
            massstab = f
            versatz = Offset((b - pb * f) / 2, (h - ph * f) / 2)
        }
        fun zurMitte(m: Float = massstab) {
            val k = plan.karte(plan.wurzel) ?: return allesZeigen()
            massstab = m
            versatz = Offset(b / 2 - (k.x.toFloat() + kb / 2) * dichte * m, h / 2 - (k.y.toFloat() + kh / 2) * dichte * m)
        }
        // Neues Diagramm: ganz zeigen, solange es lesbar bleibt, sonst die Mittelperson. Bei anderer Flaeche (Profil
        // daneben, Vollbild, gedreht) bleibt der Ausschnitt.
        if (stand.schluessel !== plan) {
            stand.schluessel = plan; stand.flaeche = Offset(b, h)
            if (passung >= LESBAR) allesZeigen() else zurMitte(if (kompakt) 0.8f else 1f)
        } else stand.flaecheAnpassen(b, h)

        fun zoom(faktor: Float, um: Offset) {
            val neu = (massstab * faktor).coerceIn(min(kleinster, massstab), ZOOM_GROESST)
            versatz = (versatz - um) * (neu / massstab) + um
            massstab = neu
        }
        fun personBei(p: Offset): Person? {
            val e = massstab * dichte
            return plan.karteBei(((p.x - versatz.x) / e).toDouble(), ((p.y - versatz.y) / e).toDouble())?.let { personen[it.handle] }?.takeIf { !it.isPrivate }
        }

        // Grosse Diagramme: nur die Karten im Bild zusammensetzen (mit einer Kartenbreite Rand)
        val sichtbar by remember(plan, b, h) {
            derivedStateOf {
                if (plan.karten.size <= 150) plan.karten else {
                    val e = massstab * dichte
                    val x0 = -versatz.x / e - 2 * kb; val x1 = (b - versatz.x) / e + kb
                    val y0 = -versatz.y / e - 2 * kh; val y1 = (h - versatz.y) / e + kh
                    plan.karten.filter { it.x >= x0 && it.x <= x1 && it.y >= y0 && it.y <= y1 }
                }
            }
        }
        val nurKasten by remember { derivedStateOf { massstab < NUR_KASTEN } }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(plan) { detectTransformGestures { mitte, schub, faktor, _ -> zoom(faktor, mitte); versatz += schub } }
                .pointerInput(plan, personen) {
                    detectTapGestures(
                        onTap = { p -> personBei(p)?.let(onPerson) },
                        onDoubleTap = { p -> zoom(1.6f, p) },
                        onLongPress = { p ->
                            personBei(p)?.takeIf { it.xref != plan.wurzel }?.let {
                                haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMitte(it)
                            }
                        },
                    )
                },
        ) {
            CompositionLocalProvider(LocalDensity provides Density(innen, LocalDensity.current.fontScale)) {
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = massstab * grob; scaleY = massstab * grob
                        translationX = versatz.x; translationY = versatz.y
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                    .requiredSize(plan.breite.dp, plan.hoehe.dp),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // In den Einheiten der Flaeche: Dichte und Zoom, wie sie hier gelten
                    val dichte = innen
                    val massstab = massstab * grob
                    fun Punkt.ort() = Offset(x.toFloat() * dichte, y.toFloat() * dichte)
                    fun pfad(punkte: List<Punkt>) = Path().apply {
                        punkte.forEachIndexed { i, p -> val o = p.ort(); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
                    }
                    // Wie in der Baumansicht: beim Herauszoomen werden die Linien nicht duenner als ein Pixel
                    val dicke = (1.3f * dichte / massstab).coerceIn(1.3f * dichte, max(4f * dichte, 1f / massstab))
                    val ecke = PathEffect.cornerPathEffect(6f * dichte)
                    val durchgezogen = Stroke(dicke, cap = StrokeCap.Round, pathEffect = ecke)
                    // Gestrichelt, wenn die Kindbeziehung nicht "Birth" ist (charts/RelationshipChart.js:316-320, dort "6 4")
                    val gestrichelt = Stroke(dicke, pathEffect = PathEffect.chainPathEffect(
                        PathEffect.dashPathEffect(floatArrayOf(6f * dichte * max(1f, dicke / (1.3f * dichte)), 4f * dichte * max(1f, dicke / (1.3f * dichte)))), ecke))
                    plan.linien.forEach { if (it.gestrichelt) drawPath(pfad(it.punkte), linie, style = gestrichelt) }
                    plan.linien.forEach { if (!it.gestrichelt) drawPath(pfad(it.punkte), linie, style = durchgezogen) }
                    plan.marken.forEach { m ->
                        if (m.partnerlinie.size == 2) drawLine(linie, m.partnerlinie[0].ort(), m.partnerlinie[1].ort(), dicke)
                        if (m.klammer.isNotEmpty()) drawPath(pfad(m.klammer), linie, style = durchgezogen)
                    }
                    // Familienmarkierung: die zwei Ringe der Baumansicht auf einer Scheibe in der Farbe des Grundes
                    plan.marken.forEach { m ->
                        val mitte = Punkt(m.x, m.y).ort()
                        val r = Beziehung.MARKE.toFloat() * dichte
                        drawCircle(grund, r, mitte)
                        drawCircle(linie, r, mitte, style = Stroke(dicke * 0.8f))
                        val ring = Stroke(1.2f * dichte)
                        drawCircle(ringe, r * 0.42f, Offset(mitte.x - r * 0.26f, mitte.y), style = ring)
                        drawCircle(ringe, r * 0.42f, Offset(mitte.x + r * 0.26f, mitte.y), style = ring)
                    }
                }
                sichtbar.forEach { k ->
                    val person = personen[k.handle] ?: return@forEach
                    key(k.handle) { Karte(k, person, kb, kh, mitte = k.handle in hervor, gewaehlt = k.handle == gewaehlt, nurKasten = nurKasten) }
                }
            }
            }
        }

        // Wie in der Baumansicht: Vollbild, zur Mittelperson und "Alles zeigen" unten rechts, am Tablet dazu die Zoomknoepfe
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Rundknopf(if (vollbild) "⤡" else "⤢", stringResource(WRes.string.tree_fullscreen), onVollbild)
            Rundknopf("◎", stringResource(WRes.string.tree_center)) { zurMitte() }
            Rundknopf("▣", stringResource(WRes.string.tree_fit)) { allesZeigen() }
            if (!kompakt) {
                Rundknopf("+", stringResource(WRes.string.tree_zoom_in)) { zoom(1.4f, Offset(b / 2, h / 2)) }
                Rundknopf("−", stringResource(WRes.string.tree_zoom_out)) { zoom(1 / 1.4f, Offset(b / 2, h / 2)) }
            }
        }
    }
}

/**
 * Karte einer Person wie in der Baumansicht: Bild, Name, Lebensjahre, Rahmen in der Farbe des Geschlechts. Die Mittelperson
 * und die verbundene Person heben sich mit einem Schatten ab (Gramps Web: `shadowHandles`, charts/RelationshipChart.js:287-292),
 * die Person des offenen Profils mit kraeftigem Rahmen.
 */
@Composable
private fun Karte(k: Beziehungskarte, person: Person, breite: Float, hoehe: Float, mitte: Boolean, gewaehlt: Boolean, nurKasten: Boolean) {
    val farben = treeColors
    val fuellung = farben.fillForSex(person.sex)
    val form = RoundedCornerShape(if (fuellung != null) 6.dp else 8.dp)
    val geschlecht = farben.forSex(person.sex)
    // Im dunklen Erscheinungsbild keinen hellen Glanz auf die Karte legen
    val aufhellen = if ((farben.canvas ?: Color.White).luminance() < 0.5f) 0.15f else 1f
    val schrift = if (fuellung != null) farben.onFill else Color.Unspecified
    val schriftZweit = if (fuellung != null) farben.onFillSecond else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.offset(k.x.dp, k.y.dp).size(breite.dp, hoehe.dp)
            .then(if (!nurKasten && mitte) Modifier.shadow(10.dp, form) else if (!nurKasten && fuellung != null) Modifier.shadow(3.dp, form) else Modifier)
            .then(
                if (nurKasten) Modifier.background(geschlecht, form)
                else if (fuellung != null) Modifier.background(Brush.verticalGradient(0f to lerp(fuellung, Color.White, 0.75f * aufhellen),
                    0.08f to lerp(fuellung, Color.White, 0.5f * aufhellen), 1f to fuellung), form)
                else Modifier.background(MaterialTheme.colorScheme.surface, form),
            )
            .border(if (gewaehlt || mitte) 2.5.dp else 1.5.dp, if (gewaehlt || (fuellung != null && mitte)) MaterialTheme.colorScheme.primary else geschlecht, form)
            .clip(form),
    ) {
        if (!nurKasten) Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(person, 42.dp)
            Column {
                Text(if (person.isPrivate) stringResource(WRes.string.person_private) else person.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = schrift,
                    lineHeight = MaterialTheme.typography.labelSmall.lineHeight)
                if (person.lifespan.isNotBlank() && !person.isPrivate) {
                    Text(person.lifespan, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = schriftZweit)
                }
            }
        }
    }
}
