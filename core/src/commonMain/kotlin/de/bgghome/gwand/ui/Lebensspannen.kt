package de.bgghome.gwand.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.bgghome.gwand.daten.Lebensspannen
import de.bgghome.gwand.daten.Spannendiagramm
import de.bgghome.gwand.daten.Spannenzeile
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.span_central
import de.bgghome.gwand.res.span_children
import de.bgghome.gwand.res.span_generation
import de.bgghome.gwand.res.span_grandparents
import de.bgghome.gwand.res.span_great_grandparents
import de.bgghome.gwand.res.span_parents
import de.bgghome.webtrees.nativ.res.Res as WRes
import de.bgghome.webtrees.nativ.res.tree_fit
import de.bgghome.webtrees.nativ.res.tree_fullscreen
import de.bgghome.webtrees.nativ.res.tree_zoom_in
import de.bgghome.webtrees.nativ.res.tree_zoom_out
import de.bgghome.webtrees.nativ.ui.forSex
import de.bgghome.webtrees.nativ.ui.treeColors
import org.jetbrains.compose.resources.stringResource

/** Farben der Ereignisarten wie in der Zeitleiste von Gramps Web (charts/LifespanChart.js:17-22, charts/palette.js:27-36). */
private val FARBE_GEBURT = Color(0xFF2A78D6)
private val FARBE_HEIRAT = Color(0xFF1BAF7A)

/**
 * Zeichen fuer Geburt, Heirat und Tod. Gramps Web nimmt sie aus einer Einstellung (`getSymbols`,
 * components/GrampsjsLifespanChart.js:214); hier fest die genealogischen Zeichen, die die App auch sonst zeigt.
 */
private const val ZEICHEN_GEBURT = "*"
private const val ZEICHEN_HEIRAT = "⚭"
private const val ZEICHEN_TOD = "†"

/** Hoehe der Zeitachse in dp; sie steht fest am oberen Rand. */
private const val ACHSE = 30f

/** Lebensspannen der Vorfahren und Kinder der Mittelperson; solange nichts geladen ist, das Wartezeichen. */
@Composable
fun LebensspannenAnsicht(s: Zustand, viewModel: GwViewModel, modifier: Modifier = Modifier) {
    val d = s.lebensspannen
    if (d == null) {
        Box(modifier.fillMaxSize().background(treeColors.canvas ?: MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    SpannenFlaeche(d, vollbild = s.baumVollbild, onPerson = viewModel::profilOeffnen,
        onVollbild = { viewModel.baumVollbild(!s.baumVollbild) }, modifier = modifier)
}

/** Ueberschrift einer Generation (components/GrampsjsLifespanChart.js:182-193). */
@Composable
private fun kopftext(generation: Int): String = when (generation) {
    -1 -> stringResource(Res.string.span_children)
    0 -> stringResource(Res.string.span_central)
    1 -> stringResource(Res.string.span_parents)
    2 -> stringResource(Res.string.span_grandparents)
    3 -> stringResource(Res.string.span_great_grandparents)
    else -> stringResource(Res.string.span_generation, generation)
}

/** Die fertig gemessenen Texte einer Zeile. */
private class Zeilentext(val name: TextLayoutResult, val jahre: TextLayoutResult?, val ende: TextLayoutResult?, val kindalter: List<TextLayoutResult?>)

/**
 * Lebensspannen-Diagramm nach Gramps Web (charts/LifespanChart.js): je Person ein Balken auf einer gemeinsamen Zeitachse,
 * je Generation eine Ueberschrift. Unsichere Daten laufen als Verlauf aus und haben einen gestrichelten Umriss; im Balken
 * stehen die Geburten der Kinder (mit dem Alter des Elternteils) und die Heiraten, dahinter das Alter. Zwei Finger oder die
 * Knoepfe zoomen die Zeitachse (1- bis 40-fach), Ziehen verschiebt waagerecht und senkrecht, Tipp auf Balken oder Namen
 * oeffnet das Profil. Schmal (unter 560 dp) stehen Name und Jahre ueber dem Balken, sonst links in einer Spalte.
 *
 * Anders als in Gramps Web steht die Zeitachse fest am oberen Rand statt unter der letzten Zeile: so bleibt sie beim
 * senkrechten Verschieben sichtbar und liegt nicht unter den Knoepfen am unteren Rand. Was gezeichnet wird, rechnet
 * [Lebensspannen]. Ohne ViewModel, damit sich die Flaeche fuer sich pruefen laesst (LebensspannenBildTest).
 */
@Composable
internal fun SpannenFlaeche(d: Spannendiagramm, vollbild: Boolean, onPerson: (String) -> Unit, onVollbild: () -> Unit, modifier: Modifier = Modifier) {
    val farben = treeColors
    val grund = farben.canvas ?: MaterialTheme.colorScheme.background
    val schrift = MaterialTheme.colorScheme.onSurface
    val akzent = MaterialTheme.colorScheme.primary
    val messer = rememberTextMeasurer(cacheSize = 0)
    val achsenmesser = rememberTextMeasurer(cacheSize = 32)
    val dichte = LocalDensity.current
    val koepfe = d.zeilen.map { it.generation }.distinct().associateWith { kopftext(it) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var versatz by remember { mutableFloatStateOf(0f) }
    var rollen by remember { mutableFloatStateOf(0f) }
    var zentriert by remember { mutableStateOf<Any?>(null) }

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().background(grund)) {
        val b = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val e = dichte.density
        // Oben Platz fuer die feste Achse, unten fuer die Knoepfe, die ueber der Flaeche liegen
        val plan = remember(d.zeilen, b, e) { Lebensspannen.anordnen(d.zeilen, b / e, oben = ACHSE + 4f, unten = 76f) }
        val links = plan.links * e
        val breite = (b - plan.rechts * e - links).coerceAtLeast(1f)
        val hoehe = plan.hoehe * e
        val rollenMax = (hoehe - h).coerceAtLeast(0f)
        val halb = Lebensspannen.BALKEN_HOEHE * e / 2

        // Neue Mittelperson oder andere Generationenzahl: auf die Zeile der Mittelperson (GrampsjsLifespanChart.js:126-130)
        val schluessel = listOf(d.mitte, d.zeilen.size)
        if (zentriert != schluessel && h > 0) {
            zentriert = schluessel
            rollen = (plan.balkenMitte["p"] ?: 0f) * e - h / 2
        }
        rollen = rollen.coerceIn(0f, rollenMax)
        versatz = versatz.coerceIn(-(zoom - 1) * breite, 0f)

        fun x(tag: Double): Float = links + ((tag - d.von) / (d.bis - d.von)).toFloat() * breite * zoom + versatz
        fun zoomen(faktor: Float, um: Float, schub: Float = 0f) {
            val (k, v) = Lebensspannen.zoomen(zoom, versatz, faktor, um - links, schub, breite)
            zoom = k; versatz = v
        }

        val stil = TextStyle(color = schrift.copy(alpha = 0.9f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        val klein = TextStyle(color = schrift.copy(alpha = 0.6f), fontSize = 12.sp)
        val texte = remember(d, plan.schmal, b, dichte, schrift) {
            fun messen(text: String, s: TextStyle, max: Float = Float.MAX_VALUE) = messer.measure(text, s, overflow = TextOverflow.Ellipsis, maxLines = 1,
                softWrap = false, constraints = Constraints(maxWidth = if (max == Float.MAX_VALUE) Constraints.Infinity else max.toInt().coerceAtLeast(1)), density = dichte)
            d.zeilen.associate { z ->
                val jahre = z.jahre.takeIf { it.isNotEmpty() }?.let { messen(it, if (plan.schmal) klein.copy(fontSize = 13.sp, color = schrift.copy(alpha = 0.5f)) else klein.copy(color = schrift.copy(alpha = 0.5f))) }
                // Schmal teilen sich Name und Jahre eine Zeile, sonst hat der Name die linke Spalte (LifespanChart.js:606-613)
                val platz = if (plan.schmal) b - 24 * e - (jahre?.let { it.size.width + 8 * e } ?: 0f) else (Lebensspannen.NAMENSSPALTE - 24) * e
                z.schluessel to Zeilentext(
                    name = messen(z.name, stil, platz), jahre = jahre,
                    ende = z.endtext(ZEICHEN_TOD).takeIf { it.isNotEmpty() }?.let { messen(it, klein) },
                    kindalter = z.kinder.map { k -> k.alter?.let { messen("$it", klein) } },
                )
            }
        }
        val sternchen = remember(dichte) { messer.measure(ZEICHEN_GEBURT, TextStyle(color = FARBE_GEBURT, fontSize = 12.sp, fontWeight = FontWeight.Bold), density = dichte) }
        val ringe = remember(dichte) { messer.measure(ZEICHEN_HEIRAT, TextStyle(color = FARBE_HEIRAT, fontSize = 13.sp), density = dichte) }
        val kopfzeilen = remember(koepfe, dichte, schrift) {
            koepfe.mapValues { messer.measure(it.value, TextStyle(color = schrift.copy(alpha = 0.5f), fontSize = 13.sp, fontWeight = FontWeight.Medium), density = dichte) }
        }
        val nachSchluessel = remember(d) { d.zeilen.associateBy { it.schluessel } }

        /** Die Zeile unter dem Bildpunkt, wenn dort ihr Balken oder ihr Name liegt (in Gramps Web sind beide anklickbar, LifespanChart.js:551-617). */
        fun zeileBei(p: Offset): Spannenzeile? {
            if (p.y < ACHSE * e) return null
            val y = p.y + rollen
            val z = d.zeilen.firstOrNull { val oben = (plan.bahnOben[it.schluessel] ?: return@firstOrNull false) * e; y >= oben && y < oben + plan.bahn * e } ?: return null
            if (z.privat) return null
            val mitte = (plan.balkenMitte[z.schluessel] ?: return null) * e
            // Der Name: schmal die Zeile ueber dem Balken, sonst die linke Spalte
            if (if (plan.schmal) y < mitte - halb else p.x < links) return z
            val balken = z.balken ?: return null
            val rand = 12 * e
            return z.takeIf { p.x >= maxOf(links, x(balken.start) - rand) && p.x <= x(balken.ende) + rand }
        }

        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(d.mitte, b, h, plan) {
                    detectTransformGestures { mitte, schub, faktor, _ ->
                        zoomen(faktor, mitte.x, schub.x)
                        rollen = (rollen - schub.y).coerceIn(0f, rollenMax)
                    }
                }
                .pointerInput(d, plan, b) { detectTapGestures(onTap = { p -> zeileBei(p)?.let { onPerson(it.handle) } }) },
        ) {
            val dp = e
            val fuellung = schrift.copy(alpha = 0.10f)
            val umriss = schrift.copy(alpha = 0.22f)
            val sichtbar = (rollen - plan.bahn * dp)..(rollen + h + plan.bahn * dp)

            // Balken, Linien und Marken: links an der Namensspalte beschnitten, rechts bleibt Platz fuer das Alter (LifespanChart.js:890-901)
            clipRect(left = links, top = ACHSE * dp, right = b - 4 * dp, bottom = h) {
                translate(top = -rollen) {
                    val heuteX = x(d.heute)
                    drawLine(akzent.copy(alpha = 0.6f), Offset(heuteX, 0f), Offset(heuteX, hoehe), 1 * dp,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 3 * dp)))

                    // Eltern und Kind verbindet eine gestrichelte Linie am Geburtstag des Kindes (LifespanChart.js:657-678)
                    for (k in d.kanten) {
                        val geburt = nachSchluessel[k.kind]?.geburt ?: continue
                        val oben = (plan.balkenMitte[k.eltern] ?: continue) * dp
                        val unten = (plan.balkenMitte[k.kind] ?: continue) * dp
                        val kx = x(geburt)
                        drawLine(schrift.copy(alpha = 0.3f), Offset(kx, if (oben < unten) oben + halb else oben - halb),
                            Offset(kx, if (unten < oben) unten + halb else unten - halb), 1 * dp,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * dp, 2 * dp)))
                    }

                    for (z in d.zeilen) {
                        val balken = z.balken ?: continue
                        val cy = (plan.balkenMitte[z.schluessel] ?: continue) * dp
                        if (cy !in sichtbar) continue
                        val x0 = x(balken.start)
                        val x1 = x(balken.ende)
                        val oben = cy - halb
                        val unten = cy + halb
                        val text = texte[z.schluessel]
                        if (x1 > x0) {
                            // Links rund, rechts nur bei Verstorbenen: der Balken Lebender endet gerade an "heute" (LifespanChart.js:308-320)
                            val r = CornerRadius(minOf(5 * dp, maxOf(1 * dp, (x1 - x0) / 2)))
                            val rechts = if (z.lebt) CornerRadius.Zero else r
                            val pfad = Path().apply { addRoundRect(RoundRect(Rect(x0, oben, x1, unten), topLeft = r, bottomLeft = r, topRight = rechts, bottomRight = rechts)) }
                            val stufen = Lebensspannen.stufen(balken)
                            fun verlauf(farbe: Color): Brush =
                                if (stufen.size < 2) androidx.compose.ui.graphics.SolidColor(farbe)
                                else Brush.horizontalGradient(*stufen.map { it.first to farbe.copy(alpha = farbe.alpha * it.second) }.toTypedArray(), startX = x0, endX = x1)
                            drawPath(pfad, verlauf(fuellung))
                            // Der Umriss bleibt; wo die Daten unsicher sind, ist er gestrichelt (LifespanChart.js:761-783)
                            for ((a, bis) in Lebensspannen.durchgezogen(balken)) clipRect(x(a), oben - 2 * dp, x(bis), unten + 2 * dp) {
                                drawPath(pfad, umriss, style = Stroke(1 * dp))
                            }
                            for ((a, bis) in Lebensspannen.gestrichelt(balken)) clipRect(x(a), oben - 2 * dp, x(bis), unten + 2 * dp) {
                                drawPath(pfad, umriss, style = Stroke(1 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 2 * dp))))
                            }
                            // Geschlecht: ein schmaler Strich am unteren Rand statt eines farbigen Balkens (LifespanChart.js:785-793)
                            val strich = (x1 - x0 - 4 * dp).coerceAtLeast(0f)
                            if (strich > 0) drawRoundRect(verlauf(farben.forSex(z.geschlecht)), Offset(x0 + 2 * dp, unten - 2.5f * dp), Size(strich, 2.5f * dp), CornerRadius(1.25f * dp))
                        }
                        text?.ende?.let { drawText(it, topLeft = Offset(x1 + 5 * dp, cy - it.size.height / 2f)) }

                        // Geburten der Kinder im Balken; das Alter nur, wo bis zur naechsten Marke Platz ist (LifespanChart.js:819-867)
                        val marken = z.kinder.mapIndexed { i, k -> i to x(k.tag) }.filter { it.second >= x0 + 2 * dp && it.second <= x1 - 2 * dp }
                        marken.forEachIndexed { i, (index, kx) ->
                            drawText(sternchen, topLeft = Offset(kx - 1 * dp - sternchen.size.width, cy - sternchen.size.height / 2f + 2 * dp))
                            val naechste = marken.getOrNull(i + 1)
                            val alter = text?.kindalter?.getOrNull(index)
                            if (alter != null && (naechste == null || naechste.second - kx >= Lebensspannen.KINDMARKE_BREITE * dp)) {
                                drawText(alter, topLeft = Offset(kx + 1 * dp, cy - alter.size.height / 2f))
                            }
                        }
                        for (heirat in z.heiraten) {
                            val mx = x(heirat)
                            if (mx < x0 + 2 * dp || mx > x1 - 2 * dp) continue
                            drawText(ringe, topLeft = Offset(mx - ringe.size.width / 2f, cy - ringe.size.height / 2f))
                        }
                    }
                }
            }

            // Ueberschriften, Namen und Jahre haengen nicht am Zoom der Zeitachse
            clipRect(left = 0f, top = ACHSE * dp, right = b, bottom = h) {
                translate(top = -rollen) {
                    for (kopf in plan.koepfe) {
                        val y = kopf.y * dp
                        if (y !in sichtbar) continue
                        drawLine(schrift.copy(alpha = 0.2f), Offset(8 * dp, y), Offset(b - 8 * dp, y), 1 * dp,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * dp, 3 * dp)))
                        kopfzeilen[kopf.generation]?.let { drawText(it, topLeft = Offset(12 * dp, y + 3 * dp)) }
                    }
                    for (z in d.zeilen) {
                        val cy = (plan.balkenMitte[z.schluessel] ?: continue) * dp
                        if (cy !in sichtbar) continue
                        val text = texte[z.schluessel] ?: continue
                        if (plan.schmal) {
                            val unten = cy - halb - 3 * dp
                            drawText(text.name, topLeft = Offset(8 * dp, unten - text.name.size.height))
                            text.jahre?.let { drawText(it, topLeft = Offset(b - 8 * dp - it.size.width, unten - it.size.height)) }
                        } else {
                            val jahre = text.jahre
                            if (jahre == null) drawText(text.name, topLeft = Offset(12 * dp, cy - text.name.size.height / 2f))
                            else {
                                drawText(text.name, topLeft = Offset(12 * dp, cy + 1 * dp - text.name.size.height))
                                drawText(jahre, topLeft = Offset(12 * dp, cy + 1 * dp))
                            }
                        }
                    }
                }
            }

            // Zeitachse, fest am oberen Rand
            drawRect(grund, Offset.Zero, Size(b, ACHSE * dp))
            val achseY = ACHSE * dp - 1 * dp
            val linie = schrift.copy(alpha = 0.5f)
            drawLine(linie, Offset(links, achseY), Offset(links + breite, achseY), 1.5f * dp)
            val von = d.von + (links - x(d.von)) / (breite * zoom) * (d.bis - d.von)
            val bis = von + (d.bis - d.von) / zoom
            val marken = Lebensspannen.achse(von, bis, maxOf(3, (breite / (90 * dp)).toInt()))
            clipRect(left = 0f, top = 0f, right = b, bottom = ACHSE * dp) {
                for (m in marken) {
                    val mx = x(m.tag)
                    drawLine(linie, Offset(mx, achseY - 5 * dp), Offset(mx, achseY), 1.5f * dp)
                    val name = if (m.monat == 0) "${m.jahr}"
                    else java.time.Month.of(m.monat).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
                    val t = achsenmesser.measure(name, TextStyle(color = linie, fontSize = 12.sp, fontWeight = FontWeight.Medium), density = dichte)
                    drawText(t, topLeft = Offset((mx - t.size.width / 2f).coerceIn(0f, b - t.size.width), achseY - 6 * dp - t.size.height))
                }
            }
        }

        // Vollbild, Alles zeigen, Zoom der Zeitachse (auch am Handy: in Gramps Web zoomen Beruehrgeraete nur ueber die Knoepfe,
        // LifespanChart.js:917-921). Nebeneinander am unteren Rand statt wie sonst uebereinander: rechts stehen Alter und
        // Jahre, die eine Spalte von Knoepfen verdeckte; unter der letzten Zeile ist dafuer Platz gelassen. Schmal faellt
        // "Alles zeigen" weg, damit die Reihe neben die Wahl der Diagrammart passt.
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Rundknopf(if (vollbild) "⤡" else "⤢", stringResource(WRes.string.tree_fullscreen), onVollbild)
            if (!plan.schmal) Rundknopf("▣", stringResource(WRes.string.tree_fit)) { zoom = 1f; versatz = 0f }
            Rundknopf("+", stringResource(WRes.string.tree_zoom_in)) { zoomen(Lebensspannen.ZOOM_SCHRITT, links + breite / 2) }
            Rundknopf("−", stringResource(WRes.string.tree_zoom_out)) { zoomen(1 / Lebensspannen.ZOOM_SCHRITT, links + breite / 2) }
        }
    }
}
