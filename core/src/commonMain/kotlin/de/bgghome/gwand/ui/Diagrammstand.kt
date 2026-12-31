package de.bgghome.gwand.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset

/**
 * Ausschnitt einer Diagrammflaeche: Zoom, Verschiebung und Rollstand. Er lebt ausserhalb der Flaeche, damit er bleibt,
 * wenn die Baumseite die Komposition verlaesst (Profil am Handy, Profil daneben am Tablet, Vollbild) - wie `BaumAnsicht`
 * fuer die Baumansicht.
 */
class Flaechenstand {
    val massstab = mutableFloatStateOf(1f)
    val versatz = mutableStateOf(Offset.Zero)
    /** Je Diagramm: kleinster Zoom (Beziehung) oder der Zoom von "Alles zeigen" (Faecher). */
    val grenze = mutableFloatStateOf(1f)
    val rollen = mutableFloatStateOf(0f)
    /** Wofuer der Ausschnitt gilt (Diagramm, Mittelperson); aendert es sich, wird neu eingepasst. */
    var schluessel: Any? = null
    /** Groesse der Flaeche beim letzten Zeichnen in Bildpunkten. */
    var flaeche: Offset? = null

    /**
     * Andere Flaeche bei gleichem Diagramm (Profil daneben, Vollbild, gedreht): der Ausschnitt bleibt, nur die Bildmitte
     * wandert mit. Wahr, wenn sich die Groesse geaendert hat.
     */
    fun flaecheAnpassen(b: Float, h: Float): Boolean {
        val alt = flaeche
        val neu = Offset(b, h)
        if (alt == neu) return false
        flaeche = neu
        if (alt != null) versatz.value += Offset((b - alt.x) / 2, (h - alt.y) / 2)
        return true
    }
}

/** Die Ausschnitte der drei Diagramme; in `HauptBildschirm` gemerkt. */
class Diagrammstaende {
    val faecher = Flaechenstand()
    val beziehung = Flaechenstand()
    val spannen = Flaechenstand()
}

/** Null in Pruefungen, die eine Flaeche fuer sich zeichnen: dann merkt sie sich den Ausschnitt selbst. */
val LocalDiagramme = compositionLocalOf<Diagrammstaende?> { null }
