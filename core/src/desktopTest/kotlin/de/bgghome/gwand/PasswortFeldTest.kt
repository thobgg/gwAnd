package de.bgghome.gwand

import androidx.compose.ui.text.AnnotatedString
import de.bgghome.gwand.ui.ZuletztSichtbar
import kotlin.test.Test
import kotlin.test.assertEquals

/** Passwortfeld: nur das eben getippte Zeichen sichtbar, sonst Punkte; Laenge und Cursor bleiben. */
class PasswortFeldTest {
    private fun zeige(text: String, sichtbar: Int) = ZuletztSichtbar(sichtbar).filter(AnnotatedString(text)).text.text

    @Test
    fun letztesZeichenKurzSichtbar() {
        assertEquals("•••4", zeige("abc4", 3))
        assertEquals("••••", zeige("abc4", -1))
        assertEquals("", zeige("", -1))
    }
}
