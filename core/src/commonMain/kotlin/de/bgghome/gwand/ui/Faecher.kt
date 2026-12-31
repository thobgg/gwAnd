package de.bgghome.gwand.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.daten.FaecherFarbe
import de.bgghome.gwand.daten.FaecherFarben
import de.bgghome.gwand.daten.FaecherFeld
import de.bgghome.gwand.daten.FaecherLayout
import de.bgghome.gwand.daten.FaecherLegende
import de.bgghome.gwand.daten.FaecherPlan
import de.bgghome.gwand.daten.FaecherSchema
import de.bgghome.webtrees.nativ.api.Person
import de.bgghome.gwand.daten.Fuellung
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.fan_children_n
import de.bgghome.gwand.res.fan_color
import de.bgghome.gwand.res.fan_color_age
import de.bgghome.gwand.res.fan_color_birth
import de.bgghome.gwand.res.fan_color_death
import de.bgghome.gwand.res.fan_color_default
import de.bgghome.gwand.res.fan_color_events
import de.bgghome.gwand.res.fan_color_notes
import de.bgghome.gwand.res.fan_color_paths
import de.bgghome.gwand.res.fan_color_religion
import de.bgghome.gwand.res.fan_color_surname
import de.bgghome.gwand.res.fan_family_n
import de.bgghome.gwand.res.fan_other
import de.bgghome.gwand.res.fan_unknown
import de.bgghome.webtrees.nativ.res.Res as WRes
import de.bgghome.webtrees.nativ.res.tree_fit
import de.bgghome.webtrees.nativ.res.tree_fullscreen
import de.bgghome.webtrees.nativ.res.tree_zoom_in
import de.bgghome.webtrees.nativ.res.tree_zoom_out
import de.bgghome.webtrees.nativ.ui.forSex
import de.bgghome.webtrees.nativ.ui.treeColors
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Zoomgrenzen gegenueber "Alles zeigen" (Gramps Web nennt keine Grenzen; so bleibt der Faecher auffindbar). */
private const val ZOOM_KLEINST = 0.5f
private const val ZOOM_GROESST = 10f
/** Abstand zwischen den Feldern in Diagrammeinheiten (Gramps Web, charts/FanChart.js:358 `padding = 3`). */
private const val FUGE = 3f

/** Menuename eines Farbschemas. */
internal fun FaecherFarbe.text(): StringResource = when (this) {
    FaecherFarbe.Standard -> Res.string.fan_color_default
    FaecherFarbe.Ereignisse -> Res.string.fan_color_events
    FaecherFarbe.Notizen -> Res.string.fan_color_notes
    FaecherFarbe.Geburtsjahr -> Res.string.fan_color_birth
    FaecherFarbe.Sterbejahr -> Res.string.fan_color_death
    FaecherFarbe.Alter -> Res.string.fan_color_age
    FaecherFarbe.Nachname -> Res.string.fan_color_surname
    FaecherFarbe.Religion -> Res.string.fan_color_religion
    FaecherFarbe.Haeufigkeit -> Res.string.fan_color_paths
}

/**
 * Faecherdiagramm nach Gramps Web (charts/FanChart.js, charts/layout/fanLayout.js): die Mittelperson als Scheibe, ihre
 * Vorfahren in Ringen darueber, vaeterlicherseits links; als 2-Wege-Faecher darunter Partner und Kinder. Zwei Finger
 * zoomen und verschieben, Doppeltipp vergroessert, Tipp oeffnet das Profil, langer Druck macht die Person zur Mitte.
 * Die Farben waehlt der Paletten-Knopf; Anordnung und Farben rechnet [FaecherLayout] und [FaecherFarben].
 */
@Composable
fun FaecherAnsicht(s: Zustand, viewModel: GwViewModel, kompakt: Boolean, modifier: Modifier = Modifier) {
    val tafel = s.ahnentafel ?: return
    val plan = remember(tafel, s.nachkommen, s.faecherZweiWege, s.faecherFamilie) {
        FaecherLayout.bauen(tafel, s.nachkommen, s.faecherZweiWege, s.faecherFamilie)
    }
    val schema = remember(plan, s.faecherFarbe, s.faecherWerte) { FaecherFarben.schema(plan, s.faecherFarbe, s.faecherWerte.orEmpty()) }
    FaecherFlaeche(
        plan, schema, s.faecherFarbe, vollbild = s.baumVollbild, kompakt = kompakt,
        onPerson = { viewModel.profilOeffnen(it.xref) }, onMitte = viewModel::inDieMitte,
        onVollbild = { viewModel.baumVollbild(!s.baumVollbild) }, onFarbe = viewModel::faecherFarbe, onFamilie = viewModel::faecherFamilie,
        modifier = modifier,
    )
}

/** Die Zeichenflaeche des Faechers mit ihren Knoepfen; ohne ViewModel, damit sie sich fuer sich pruefen laesst (FaecherBildTest). */
@Composable
internal fun FaecherFlaeche(
    plan: FaecherPlan, schema: FaecherSchema, farbe: FaecherFarbe, vollbild: Boolean, kompakt: Boolean,
    onPerson: (Person) -> Unit, onMitte: (Person) -> Unit, onVollbild: () -> Unit, onFarbe: (FaecherFarbe) -> Unit, onFamilie: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val farben = treeColors
    val grund = farben.canvas ?: MaterialTheme.colorScheme.background
    val schrift = MaterialTheme.colorScheme.onSurface
    val messer = rememberTextMeasurer(cacheSize = 0)
    val dichte = LocalDensity.current
    val unbekannt = stringResource(Res.string.fan_unknown)
    // Einmal je Plan gemessen: beim Zoomen und Verschieben wird nur noch gezeichnet
    val schilder = remember(plan, dichte, schrift, unbekannt) { plan.felder.mapNotNull { schild(it, plan, messer, dichte, schrift, unbekannt) } }
    val belegt = remember(plan) { plan.felder.filter { !it.nachkomme }.map { it.schluessel }.toSet() }
    val haptik = LocalHapticFeedback.current

    val stand = LocalDiagramme.current?.faecher ?: remember { Flaechenstand() }
    var massstab by stand.massstab
    var versatz by stand.versatz
    var passung by stand.grenze

    BoxWithConstraints(modifier.fillMaxSize()) {
        val b = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val r = plan.rahmen

        fun einpassen() = min(b / r.breite.toFloat(), h / r.hoehe.toFloat()) * 0.96f
        fun allesZeigen() {
            passung = einpassen()
            massstab = passung
            versatz = Offset(b / 2f - ((r.xMin + r.xMax) / 2).toFloat() * massstab, h / 2f - ((r.yMin + r.yMax) / 2).toFloat() * massstab)
        }
        // Neue Mittelperson oder andere Form: wieder ganz zeigen. Bei anderer Flaeche (Profil daneben, Vollbild, gedreht)
        // bleibt ein gewaehlter Ausschnitt; war alles zu sehen, bleibt alles zu sehen.
        val schluessel = listOf(plan.felder.firstOrNull()?.person?.xref, plan.oeffnung, plan.ringe)
        if (stand.schluessel != schluessel) {
            stand.schluessel = schluessel; stand.flaeche = Offset(b, h)
            allesZeigen()
        } else {
            val ganz = massstab == passung
            if (stand.flaecheAnpassen(b, h)) { if (ganz) allesZeigen() else passung = einpassen() }
        }

        fun zoom(faktor: Float, um: Offset) {
            val neu = (massstab * faktor).coerceIn(passung * ZOOM_KLEINST, passung * ZOOM_GROESST)
            versatz = (versatz - um) * (neu / massstab) + um
            massstab = neu
        }
        fun feldBei(p: Offset): FaecherFeld? =
            plan.feldBei(((p.x - versatz.x) / massstab).toDouble(), ((p.y - versatz.y) / massstab).toDouble())
                ?.takeIf { it.person != null && !it.person.isPrivate }

        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(plan) { detectTransformGestures { mitte, schub, faktor, _ -> zoom(faktor, mitte); versatz += schub } }
                .pointerInput(plan) {
                    detectTapGestures(
                        onTap = { p -> feldBei(p)?.person?.let(onPerson) },
                        onDoubleTap = { p -> zoom(1.6f, p) },
                        onLongPress = { p ->
                            feldBei(p)?.takeIf { it.generation != 0 }?.person?.let {
                                haptik.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMitte(it)
                            }
                        },
                    )
                },
        ) {
            withTransform({ translate(versatz.x, versatz.y); scale(massstab, massstab, pivot = Offset.Zero) }) {
                // Unbekannte Vorfahren: nur der Umriss des Feldes
                for (g in 1 until plan.ringe) for (i in 0 until (1 shl g)) {
                    val n = (1 shl g) + i
                    if (FaecherLayout.schluessel(n) in belegt) continue
                    val (x0, x1) = plan.ahnenWinkel(n)
                    drawPath(ringstueck(plan, x0, x1, plan.ring(g), plan.ring(g + 1)), farben.connector.copy(alpha = 0.5f), style = Stroke(0.8f))
                }
                for (f in plan.felder) {
                    val fuellung = when (val art = schema.fuellung[f.schluessel]) {
                        is Fuellung.Farbe -> Color(0xFF000000 or art.rgb.toLong()).copy(alpha = schema.deckkraft)
                        Fuellung.Mitte -> schrift.copy(alpha = 0.5f * schema.deckkraft)
                        else -> schrift.copy(alpha = 0.08f)
                    }
                    val geschlecht = f.person?.let { farben.forSex(it.sex) } ?: farben.connector
                    if (f.generation == 0) {
                        drawCircle(grund, f.y1.toFloat(), Offset.Zero)
                        drawCircle(fuellung, f.y1.toFloat() - FUGE / 2, Offset.Zero)
                        drawCircle(geschlecht, f.y1.toFloat() - FUGE / 2, Offset.Zero, style = Stroke(2f))
                    } else {
                        val pfad = ringstueck(plan, f.x0, f.x1, f.y0, f.y1)
                        drawPath(pfad, fuellung)
                        // Streifen am Innenrand in der Farbe des Geschlechts (in Gramps Web der Seite Vater/Mutter, FanChart.js:273)
                        if (f.person != null) drawPath(ringstueck(plan, f.x0, f.x1, f.y0, f.y0 + FUGE + 1.5f), geschlecht)
                        drawPath(pfad, grund, style = Stroke(FUGE))
                    }
                }
                for (schild in schilder) {
                    val f = schild.feld
                    val zeichnen: DrawScope.() -> Unit = {
                        rotate(schild.drehung, schild.mitte) {
                            var y = schild.mitte.y - schild.zeilen.sumOf { it.size.height } / 2f
                            for (z in schild.zeilen) {
                                drawText(z, topLeft = Offset(schild.mitte.x - z.size.width / 2f, y))
                                y += z.size.height
                            }
                        }
                    }
                    if (f.generation == 0) zeichnen() else clipPath(ringstueck(plan, f.x0, f.x1, f.y0, f.y1)) { zeichnen() }
                }
            }
        }

        if (schema.legende != FaecherLegende.Keine) Legende(
            stringResource(farbe.text()), schema.legende, schema.legendeDeckkraft, schrift,
            Modifier.align(Alignment.TopStart).padding(8.dp),
        )

        Column(Modifier.align(Alignment.TopEnd).padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Farbwahl(farbe, onFarbe)
            if (plan.familien > 1) FilledTonalButton(onClick = { onFamilie((plan.familie + 1) % plan.familien) }) {
                Text(stringResource(Res.string.fan_family_n, plan.familie + 1, plan.familien), maxLines = 1)
            }
            // Mehr Kinder, als im Ring Platz haben: alle in einer Liste (in Gramps Web ein Reiter neben dem Ring, fanLayout.js:136-139)
            if (plan.mehrKinder) {
                var offen by remember { mutableStateOf(false) }
                Box {
                    FilledTonalButton(onClick = { offen = true }) { Text(stringResource(Res.string.fan_children_n, plan.kinder.size), maxLines = 1) }
                    DropdownMenu(offen, onDismissRequest = { offen = false }) {
                        plan.kinder.forEach { kind ->
                            DropdownMenuItem(text = { Text(listOf(kind.name, kind.lifespan).filter { it.isNotBlank() }.joinToString(" · ")) },
                                enabled = !kind.isPrivate, onClick = { offen = false; onPerson(kind) })
                        }
                    }
                }
            }
        }

        // Wie in der Baumansicht: Vollbild und "Alles zeigen" unten rechts, am Tablet dazu die Zoomknoepfe
        Column(Modifier.align(Alignment.BottomEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Rundknopf(if (vollbild) "⤡" else "⤢", stringResource(WRes.string.tree_fullscreen), onVollbild)
            Rundknopf("▣", stringResource(WRes.string.tree_fit)) { allesZeigen() }
            if (!kompakt) {
                Rundknopf("+", stringResource(WRes.string.tree_zoom_in)) { zoom(1.4f, Offset(b / 2, h / 2)) }
                Rundknopf("−", stringResource(WRes.string.tree_zoom_out)) { zoom(1 / 1.4f, Offset(b / 2, h / 2)) }
            }
        }
    }
}

/** Der Name eines Feldes, fertig gemessen: Zeilen untereinander um [mitte], um [drehung] Grad gedreht. */
private class Schild(val feld: FaecherFeld, val zeilen: List<TextLayoutResult>, val mitte: Offset, val drehung: Float)

/**
 * Beschriftung wie in Gramps Web (FanChart.js:695-819): Nachname und Vorname in zwei Zeilen, in den inneren Ringen quer zum
 * Radius, sobald der Bogen laenger als 50 ist, in den aeusseren entlang des Radius, solange die Schrift mindestens 5 hoch
 * bleibt. Anders als dort stehen die Zeilen gerade statt dem Bogen zu folgen, und wo Platz bleibt, folgen die Lebensjahre.
 */
private fun schild(f: FaecherFeld, plan: FaecherPlan, messer: TextMeasurer, dichte: Density, farbe: Color, unbekannt: String): Schild? {
    val p = f.person
    val weite = f.x1 - f.x0
    val rm = (f.y0 + f.y1) / 2
    val mittelWinkel = plan.winkel((f.x0 + f.x1) / 2)
    val grad = Math.toDegrees(mittelWinkel).toFloat()
    val groesse: Double; val breite: Double; val hoehe: Double; val drehung: Float; val mitte: Offset
    when {
        f.generation == 0 -> { groesse = 12.0; breite = 2 * f.y1 - 12; hoehe = f.y1; drehung = 0f; mitte = Offset.Zero }
        f.radial -> {
            groesse = min(12.0, (weite * f.y0 - FUGE) / 2.4)
            if (groesse < 5) return null
            breite = f.y1 - f.y0 - 10; hoehe = weite * f.y0 - FUGE
            // Rechts nach aussen, links nach innen zu lesen, senkrecht nach unten aufwaerts (FanChart.js, appendRadialNames)
            val richtung = ((Math.round(grad) % 360) + 360) % 360
            drehung = if (richtung in 90 until 270) grad + 180f else grad
            mitte = Offset((rm * cos(mittelWinkel)).toFloat(), (rm * sin(mittelWinkel)).toFloat())
        }
        else -> {
            val bogen = rm * weite
            if (bogen <= 50) return null
            groesse = min(12.0, bogen / 10)
            breite = weite * (f.y0 + 8) - 2 * FUGE; hoehe = f.y1 - f.y0 - 2 * FUGE
            // In der unteren Haelfte (Partner im 2-Wege-Faecher) stehen die Buchstaben ebenfalls aufrecht
            drehung = if (sin(mittelWinkel) > 1e-9) grad - 90f else grad + 90f
            mitte = Offset((rm * cos(mittelWinkel)).toFloat(), (rm * sin(mittelWinkel)).toFloat())
        }
    }
    val moeglich = (hoehe / (groesse * 1.25)).toInt().coerceIn(1, 3)
    val zeilen: List<Pair<String, FontWeight>> = when {
        p == null -> listOf(unbekannt to FontWeight.Light)
        moeglich >= 2 && p.surname.isNotBlank() && p.given.isNotBlank() ->
            listOf(p.surname to FontWeight.Medium, p.given to FontWeight.Light) +
                (if (moeglich >= 3 && p.lifespan.isNotBlank()) listOf(p.lifespan to FontWeight.Light) else emptyList())
        else -> listOf(p.name to FontWeight.Normal) + (if (moeglich >= 2 && p.lifespan.isNotBlank()) listOf(p.lifespan to FontWeight.Light) else emptyList())
    }
    val stil = TextStyle(color = farbe, fontSize = with(dichte) { groesse.toFloat().toSp() })
    val grenze = Constraints(maxWidth = breite.toInt().coerceAtLeast(1))
    return Schild(f, zeilen.map { (text, staerke) ->
        messer.measure(text, stil.copy(fontWeight = staerke), overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = grenze, density = dichte)
    }, mitte, drehung)
}

/** Ringstueck zwischen den Diagrammwinkeln [x0] und [x1] und den Radien [r1] und [r2] um den Mittelpunkt. */
private fun ringstueck(plan: FaecherPlan, x0: Double, x1: Double, r1: Double, r2: Double): Path = Path().apply {
    val start = Math.toDegrees(plan.winkel(x0)).toFloat()
    val schritt = Math.toDegrees(x1 - x0).toFloat()
    arcTo(Rect(Offset.Zero, r2.toFloat()), start, schritt, forceMoveTo = true)
    arcTo(Rect(Offset.Zero, r1.toFloat()), start + schritt, -schritt, forceMoveTo = false)
    close()
}

@Composable
internal fun Rundknopf(zeichen: String, beschreibung: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = beschreibung }) {
        Text(zeichen, style = MaterialTheme.typography.titleLarge)
    }
}

/** Paletten-Knopf mit den Farbschemata (in Gramps Web ein Knopf mit Menue, views/treeChartDefinitions.js:149-200). */
@Composable
private fun Farbwahl(gewaehlt: FaecherFarbe, waehlen: (FaecherFarbe) -> Unit) {
    var offen by remember { mutableStateOf(false) }
    val titel = stringResource(Res.string.fan_color)
    Box {
        FilledTonalIconButton(onClick = { offen = true }, modifier = Modifier.semantics { contentDescription = titel }) { PalettenSymbol() }
        DropdownMenu(offen, onDismissRequest = { offen = false }) {
            Text(titel, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FaecherFarbe.entries.forEach { f ->
                DropdownMenuItem(
                    text = { Text(stringResource(f.text())) },
                    leadingIcon = { RadioButton(gewaehlt == f, onClick = null) },
                    onClick = { offen = false; waehlen(f) },
                )
            }
        }
    }
}

/** Malerpalette: Umriss mit vier Farbtupfern (die Symbolsammlung der App hat keine). */
@Composable
private fun PalettenSymbol() {
    val farbe = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        drawCircle(farbe, w * 0.44f, center, style = Stroke(w * 0.08f))
        listOf(0.30f to 0.36f, 0.52f to 0.26f, 0.72f to 0.42f, 0.34f to 0.62f).forEach { (x, y) -> drawCircle(farbe, w * 0.075f, Offset(w * x, w * y)) }
        drawCircle(farbe, w * 0.11f, Offset(w * 0.64f, w * 0.68f), style = Stroke(w * 0.06f))
    }
}

/** Legende oben links: Farbfelder mit Beschriftung oder der Farbbalken eines Zahlenwerts (FanChart.js:116-158, charts/util.js:206-). */
@Composable
private fun Legende(titel: String, legende: FaecherLegende, deckkraft: Float, schrift: Color, modifier: Modifier) {
    fun farbe(f: Fuellung): Color = when (f) {
        is Fuellung.Farbe -> Color(0xFF000000 or f.rgb.toLong()).copy(alpha = deckkraft)
        Fuellung.Mitte -> schrift.copy(alpha = 0.5f * deckkraft)
        Fuellung.OhneWert -> schrift.copy(alpha = 0.08f)
    }
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titel, style = MaterialTheme.typography.labelMedium)
            when (legende) {
                is FaecherLegende.Stufen -> {
                    val eintraege = legende.eintraege + if (legende.sonstige) listOf(stringResource(Res.string.fan_other) to Fuellung.Farbe(FaecherFarben.SONSTIGE)) else emptyList()
                    eintraege.forEach { (text, f) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(14.dp).background(farbe(f), RoundedCornerShape(2.dp)))
                            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                        }
                    }
                }
                is FaecherLegende.Balken -> if (legende.von != legende.bis) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Oben der groesste Wert, wie in Gramps Web
                    val stufen = (0..10).map { Color(0xFF000000 or FaecherFarben.warm(1 - it / 10.0).toLong()).copy(alpha = deckkraft) }
                    Box(Modifier.width(14.dp).height(120.dp).background(Brush.verticalGradient(stufen), RoundedCornerShape(2.dp)))
                    Column(Modifier.height(120.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        (0..4).forEach { i ->
                            Text(FaecherFarben.balkenText(legende.bis - (legende.bis - legende.von) * i / 4), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                FaecherLegende.Keine -> {}
            }
        }
    }
}
