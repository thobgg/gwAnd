package de.bgghome.gwand

import de.bgghome.gwand.api.GwClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** SearchName prueft den ganzen Text je Namensfeld; zwei Woerter brauchen zwei Regeln mit "and". */
class NamensucheTest {
    private fun lesen(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test
    fun einWortEineRegel() {
        val r = lesen(GwClient.namensuche(" Heinrich "))
        assertNull(r["function"])
        assertEquals("Heinrich", r["rules"]!!.jsonArray.single().jsonObject["values"]!!.jsonArray.single().jsonPrimitive.content)
    }

    @Test
    fun zweiWoerterMitUnd() {
        val r = lesen(GwClient.namensuche("Heinrich  Falkenrath"))
        assertEquals("and", r["function"]!!.jsonPrimitive.content)
        val werte = r["rules"]!!.jsonArray.map { it.jsonObject["values"]!!.jsonArray.single().jsonPrimitive.content }
        assertEquals(listOf("Heinrich", "Falkenrath"), werte)
        assertEquals(setOf("SearchName"), r["rules"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }.toSet())
    }
}
