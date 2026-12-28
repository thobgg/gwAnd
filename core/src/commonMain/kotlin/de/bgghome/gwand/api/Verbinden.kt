package de.bgghome.gwand.api

import de.bgghome.webtrees.nativ.api.Heimnetz
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException

/**
 * Verbinden per QR-Code aus der Gramps-Desktop-Erweiterung api4gramps-desktop:
 * `https://gwand.bgg-home.de/connect#url=<Adresse>&code=<Einmal-Code>&tree=<Stammbaum>`.
 *
 * Die Angaben stehen hinter `#`: Ist gwAnd nicht installiert und oeffnet ein Browser den Link, schickt er den Teil
 * hinter `#` nicht an den Server. Der Link ist ein App Link der bestaetigten Domain, also nimmt ihn nur gwAnd an.
 * Eingeloest wird erst nach Rueckfrage, denn jeder QR-Code koennte so einen Link enthalten.
 */
data class VerbindenAnfrage(val url: String, val code: String, val baum: String)

fun verbindungAusLink(link: String?): VerbindenAnfrage? {
    val l = link?.trim() ?: return null
    if (!l.startsWith("https://gwand.bgg-home.de/connect")) return null
    val teil = l.substringAfter('#', "").ifEmpty { l.substringAfter('?', "") }
    val werte = teil.split('&').mapNotNull { p ->
        val i = p.indexOf('=')
        if (i <= 0) null else p.substring(0, i) to prozentDecodieren(p.substring(i + 1))
    }.toMap()
    val url = werte["url"]?.trim().orEmpty()
    val code = werte["code"]?.trim().orEmpty()
    if (code.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) return null
    return VerbindenAnfrage(url.trimEnd('/'), code, werte["tree"].orEmpty())
}

/** %XX und + wie in application/x-www-form-urlencoded, UTF-8. */
private fun prozentDecodieren(s: String): String {
    val bytes = ArrayList<Byte>()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '%' && i + 2 < s.length && s.substring(i + 1, i + 3).toIntOrNull(16) != null -> {
                bytes.add(s.substring(i + 1, i + 3).toInt(16).toByte()); i += 3
            }
            c == '+' -> { bytes.add(' '.code.toByte()); i++ }
            else -> { c.toString().encodeToByteArray().forEach { bytes.add(it) }; i++ }
        }
    }
    return bytes.toByteArray().decodeToString()
}

/**
 * Kam zu einer Adresse im Heimnetz gar keine Verbindung zustande (abgelehnt, kein Weg dorthin, Zeit beim Aufbau
 * abgelaufen)? Dann hilft der Text der Ausnahme nicht weiter ("failed to connect to /192.168.178.42 (port 5059) from
 * /… after 20000ms") und nennt obendrein die eigene Adresse des Handys; die App fragt stattdessen nach WLAN, Dienst und
 * Firewall. Eine abgelaufene Zeit beim Lesen zaehlt nicht dazu: da war der Rechner erreichbar.
 */
fun heimnetzNichtErreichbar(e: Throwable, basisUrl: String): Boolean {
    val host = basisUrl.toHttpUrlOrNull()?.host ?: return false
    return Heimnetz.host(host) && verbindungGescheitert(e)
}

/** Kam gar keine Verbindung zustande (abgelehnt, kein Weg dorthin, Zeit beim Aufbau abgelaufen)? */
fun verbindungGescheitert(e: Throwable): Boolean =
    e is ConnectException || e is NoRouteToHostException ||
        (e is SocketTimeoutException && e.message.orEmpty().contains("connect", ignoreCase = true))

private val EIGENE_ADRESSE = Regex(""" from /\S+ \(port \d+\)""")

/**
 * Android nennt in Verbindungsfehlern auch die eigene Adresse des Handys ("… from /203.0.113.7 (port 45562) …"), im
 * Mobilfunk die oeffentliche. Die gehoert in keine Meldung, die jemand als Bildschirmfoto weitergibt.
 */
fun ohneEigeneAdresse(text: String): String = EIGENE_ADRESSE.replace(text, "")
