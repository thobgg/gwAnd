package de.bgghome.gwand.api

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
