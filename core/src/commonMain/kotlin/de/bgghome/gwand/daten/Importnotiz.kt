package de.bgghome.gwand.daten

/**
 * Notizen, die Gramps beim GEDCOM-Import schreibt: Protokolle („Nicht importierte Datensätze …"), keine
 * Forschungsnotizen. Gramps legt die Art als eigene Art mit dem Text in der Sprache an, in der der Import lief
 * (libgedcom.py: `NoteType.CUSTOM, _("GEDCOM import")`); darum hier alle Übersetzungen aus Gramps 6.0.
 */
object Importnotiz {
    private val ARTEN = setOf(
        "GEDCOM Import", "GEDCOM Uvoz", "GEDCOM import", "GEDCOM importálás", "GEDCOM innflutningur", "GEDCOM içe aktarma", "GEDCOM įkėlimas",
        "GEDCOM இறக்குமதி", "GEDCOM 文件导入", "GEDCOM 檔案匯入", "GEDCOM-Import", "GEDCOM-import", "GEDCOM-importo", "GEDCOM-tuonti", "GEDCOMインポート",
        "Import GEDCOM", "Importació GEDCOM", "Importación de GEDCOM", "Importation GEDCOM", "Importazione GEDCOM", "Importação GEDCOM",
        "Importowanie GEDCOM", "Iompórtáil GEDCOM", "Nhập GEDCOM", "Uvoz GEDCOM", "Εισαγωγή GEDCOM", "Імпорт GEDCOM",
        "Внасяне от файл във формат GEDCOM", "Импорт GEDCOM", "Увоз ГЕДКОМ-а", "ייבוא מקובץ GEDCOM", "إستيراد GEDCOM",
    ).map { it.lowercase() }.toSet()

    fun ist(art: String): Boolean = art.trim().lowercase() in ARTEN
}
