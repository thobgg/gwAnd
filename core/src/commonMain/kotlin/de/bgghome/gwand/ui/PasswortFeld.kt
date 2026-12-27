package de.bgghome.gwand.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.bgghome.gwand.res.Res
import de.bgghome.gwand.res.login_password_hide
import de.bgghome.gwand.res.login_password_show
import org.jetbrains.compose.resources.stringResource

/*
 * Passwortfeld wie in wtAnd (ab 2.x): verdeckt, das zuletzt getippte Zeichen bleibt kurz sichtbar (wie Android es
 * macht), und das Auge am Feldende zeigt das ganze Passwort oder verbirgt es wieder. So lassen sich Tippfehler sehen,
 * ohne dass das Passwort offen dasteht.
 */
@Composable
internal fun PasswortFeld(wert: String, onWert: (String) -> Unit, label: String, onGo: () -> Unit, modifier: Modifier = Modifier) {
    var offen by remember { mutableStateOf(false) }
    // Stelle des eben getippten Zeichens; -1 = keins sichtbar
    var zuletzt by remember { mutableStateOf(-1) }
    LaunchedEffect(zuletzt, wert) {
        if (zuletzt >= 0) { kotlinx.coroutines.delay(1500); zuletzt = -1 }
    }
    OutlinedTextField(
        value = wert,
        onValueChange = { neu -> zuletzt = if (neu.length == wert.length + 1) neu.length - 1 else -1; onWert(neu) },
        label = { Text(label) }, singleLine = true,
        visualTransformation = if (offen) VisualTransformation.None else ZuletztSichtbar(zuletzt),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        trailingIcon = {
            IconButton(onClick = { offen = !offen }) {
                Icon(if (offen) VerborgenIcon else SichtbarIcon,
                    contentDescription = stringResource(if (offen) Res.string.login_password_hide else Res.string.login_password_show))
            }
        },
        modifier = modifier,
    )
}

/** Alle Zeichen als Punkt, ausser dem an [sichtbar] (das eben getippte). Laenge bleibt gleich, die Cursorpositionen auch. */
internal class ZuletztSichtbar(private val sichtbar: Int) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val maske = text.text.mapIndexed { i, c -> if (i == sichtbar) c else '\u2022' }.joinToString("")
        return TransformedText(AnnotatedString(maske), OffsetMapping.Identity)
    }
    override fun equals(other: Any?) = other is ZuletztSichtbar && other.sichtbar == sichtbar
    override fun hashCode() = sichtbar
}

/** Symbol aus einem SVG-Pfad (Material-Symbole, Apache 2.0), 24er-Raster. */
private fun pfadSymbol(name: String, pfad: String): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(pfad).toNodes(), fill = SolidColor(Color.Black))
        .build()

/** Auge fuer "Passwort anzeigen" (Material "visibility"). */
private val SichtbarIcon: ImageVector by lazy {
    pfadSymbol("Sichtbar", "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z")
}

/** Durchgestrichenes Auge fuer "Passwort verbergen" (Material "visibility_off"). */
private val VerborgenIcon: ImageVector by lazy {
    pfadSymbol("Verborgen", "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78 3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z")
}
