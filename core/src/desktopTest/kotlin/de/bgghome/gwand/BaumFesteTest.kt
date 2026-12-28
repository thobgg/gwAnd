package de.bgghome.gwand

import de.bgghome.gwand.daten.Jahrestage
import de.bgghome.gwand.ui.Jahrestag
import de.bgghome.webtrees.nativ.api.Person
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BaumFesteTest {
    private val heute = LocalDate.of(2026, 12, 28)
    private fun p(x: String, tot: Boolean = false) = Person(xref = x, name = x, isDead = tot)
    private fun j(typ: String, leute: List<Person>, monat: Int, tag: Int, lebend: Boolean = true) =
        Jahrestag(leute, typ, typ, monat, tag, 30, lebend)

    @Test
    fun geburtstageUndHochzeitstageDerNaechstenTage() {
        val feste = Jahrestage.fuerBaum(listOf(
            j("Birth", listOf(p("a")), 12, 30),                    // in 2 Tagen
            j("Birth", listOf(p("b")), 1, 2),                      // in 5 Tagen, ueber den Jahreswechsel
            j("Birth", listOf(p("c")), 1, 20),                     // zu weit weg
            j("Death", listOf(p("d")), 12, 29, lebend = false),    // Todestage nie
            j("Birth", listOf(p("e", tot = true)), 12, 29, lebend = false),
            j("Marriage", listOf(p("m"), p("f")), 12, 31),
        ), heute)
        assertEquals(setOf("a", "b"), feste.geburtstage.keys)
        assertTrue(feste.hochzeitstag("f" to "m") != null)
    }
}
