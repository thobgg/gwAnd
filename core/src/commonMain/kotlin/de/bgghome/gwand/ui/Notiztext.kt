package de.bgghome.gwand.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import de.bgghome.gwand.api.Text as Notiztext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Verweis in einer Notiz im Format von Gramps: `gramps://<Klasse>/<Eigenschaft>/<Wert>`, meist
 * `gramps://Person/handle/<handle>` (gramps/gui/widgets/styledtexteditor.py, editors/editlink.py).
 */
data class GrampsVerweis(val klasse: String, val eigenschaft: String, val wert: String) {
    companion object {
        private val MUSTER = Regex("""^gramps://([A-Za-z]+)/([a-z_]+)/([^/#?\s]+)""")
        fun aus(link: String): GrampsVerweis? = MUSTER.find(link)?.destructured?.let { (k, e, w) -> GrampsVerweis(k, e, w) }
    }
}

/** Abschnitt einer gegliederten Notiz: Fliesstext mit Formaten oder ein Bild im Text. */
sealed interface Notizteil {
    data class Absatz(val text: AnnotatedString) : Notizteil
    data class Bild(val medium: String) : Notizteil
}

/** Platzhalter fuer ein Bild im Text (Gramps Web, inlineImages.js): ein Zeichen U+FFFC mit Link auf ein Medium. */
const val BILD_PLATZHALTER = '\uFFFC'

/**
 * Gramps-Notiz in Abschnitte fuer Compose zerlegen.
 *
 * Gramps zaehlt die Bereiche der Formatangaben in Unicode-Codepunkten (Python-Zeichen; im Editor GTK-Offsets), Kotlin
 * in UTF-16-Einheiten. Gramps Web rechnet ebenso um (src/charUtils.js). Bereiche ausserhalb des Textes werden wie in
 * Gramps' StyledTextBuffer ignoriert bzw. abgeschnitten.
 *
 * @param aufVerweis wird bei einem Tipp auf einen `gramps://`-Link aufgerufen; http(s)-Links oeffnet Compose selbst
 */
fun notizGliedern(text: Notiztext, linkFarbe: Color, aufVerweis: (GrampsVerweis) -> Unit): List<Notizteil> {
    val s = text.string
    // Codepunkt-Index -> UTF-16-Index (eine Stelle mehr fuer das Ende)
    val anfaenge = ArrayList<Int>(s.length + 1)
    run {
        var i = 0
        while (i < s.length) {
            anfaenge += i
            i += if (s[i].isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) 2 else 1
        }
        anfaenge += s.length
    }
    val utf16 = anfaenge.toIntArray()
    fun pos(cp: Int) = utf16[cp.coerceIn(0, utf16.size - 1)]

    val bilder = mutableMapOf<Int, String>()  // UTF-16-Index des Platzhalters -> Medien-Handle
    val formatiert = buildAnnotatedString {
        append(s)
        for (tag in text.tags) {
            val wert = tag.value as? JsonPrimitive
            for (r in tag.ranges) {
                if (r.size < 2) continue
                val von = pos(r[0]); val bis = pos(r[1])
                if (von >= bis) continue
                when (tag.name) {
                    "bold" -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), von, bis)
                    "italic" -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), von, bis)
                    "underline" -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), von, bis)
                    "strikethrough" -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), von, bis)
                    "superscript" -> addStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em), von, bis)
                    "subscript" -> addStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em), von, bis)
                    "fontface" -> if (wert?.content?.contains("mono", ignoreCase = true) == true)
                        addStyle(SpanStyle(fontFamily = FontFamily.Monospace), von, bis)
                    // Gramps-Standard ist 10 pt; relativ zur Schrift der App, damit die Systemgroesse gilt
                    "fontsize" -> wert?.intOrNull?.takeIf { it in 4..72 && it != 10 }?.let {
                        addStyle(SpanStyle(fontSize = (it / 10f).em), von, bis)
                    }
                    // Schwarz und Weiss sind die Standardwerte von Gramps; sie wuerden im dunklen Design unlesbar
                    "fontcolor" -> farbe(wert?.content)?.takeIf { it != Color.Black }?.let { addStyle(SpanStyle(color = it), von, bis) }
                    "highlight" -> farbe(wert?.content)?.takeIf { it != Color.White }?.let { addStyle(SpanStyle(background = it), von, bis) }
                    "link" -> {
                        val link = wert?.content.orEmpty()
                        val verweis = GrampsVerweis.aus(link)
                        if (verweis?.klasse == "Media" && bis - von == 1 && s[von] == BILD_PLATZHALTER) {
                            bilder[von] = verweis.wert
                        } else if (verweis != null) {
                            addLink(LinkAnnotation.Clickable(link, TextLinkStyles(SpanStyle(color = linkFarbe)),
                                LinkInteractionListener { aufVerweis(verweis) }), von, bis)
                        } else if (link.startsWith("https://", true) || link.startsWith("http://", true)) {
                            addLink(LinkAnnotation.Url(link, TextLinkStyles(SpanStyle(color = linkFarbe, textDecoration = TextDecoration.Underline))), von, bis)
                        }
                    }
                    else -> {}
                }
            }
        }
    }
    // an den Bildern teilen; ein Absatzwechsel direkt an einem Bild faellt weg
    val teile = mutableListOf<Notizteil>()
    var start = 0
    for (stelle in bilder.keys.sorted()) {
        val vorher = formatiert.subSequence(start, stelle).trimEnde()
        if (vorher.isNotBlank()) teile += Notizteil.Absatz(vorher)
        teile += Notizteil.Bild(bilder.getValue(stelle))
        start = stelle + 1
        while (start < s.length && s[start] == '\n') start++
    }
    val rest = formatiert.subSequence(start, s.length).trimEnde()
    if (rest.isNotBlank()) teile += Notizteil.Absatz(rest)
    return teile
}

private fun AnnotatedString.trimEnde(): AnnotatedString {
    var e = length
    while (e > 0 && text[e - 1].isWhitespace()) e--
    return subSequence(0, e)
}

/** "#RRGGBB" (Gramps) in eine Farbe; anderes ergibt null. */
internal fun farbe(hex: String?): Color? {
    val h = hex?.trim()?.removePrefix("#") ?: return null
    if (h.length != 6) return null
    return h.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}

/**
 * Notiz mit Formaten, Links und Bildern im Text.
 * @param bildUrl Vorschau-Adresse fuer ein Medium; [aufBild] oeffnet es
 */
@Composable
fun NotizAnzeige(
    text: Notiztext,
    aufVerweis: (GrampsVerweis) -> Unit,
    bildUrl: (String) -> String,
    aufBild: (String) -> Unit,
    modifier: Modifier = Modifier,
    stil: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    val linkFarbe = MaterialTheme.colorScheme.primary
    val teile = remember(text, linkFarbe) { notizGliedern(text, linkFarbe, aufVerweis) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in teile) when (t) {
            is Notizteil.Absatz -> Text(t.text, style = stil)
            is Notizteil.Bild -> AsyncImage(
                model = bildUrl(t.medium), contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clickable { aufBild(t.medium) },
            )
        }
    }
}
