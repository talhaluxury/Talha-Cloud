package com.talhacloud.domain.backup

data class ContactData(
    val displayName: String,
    val familyName: String? = null,
    val givenName: String? = null,
    val middleName: String? = null,
    val prefix: String? = null,
    val suffix: String? = null,
    val phones: List<Pair<String, String>> = emptyList(),   // number to vCard TYPE (CELL, HOME, WORK, VOICE)
    val emails: List<String> = emptyList(),
    val organization: String? = null,
    val title: String? = null,
    val addresses: List<String> = emptyList(),
    val birthday: String? = null,                          // yyyy-MM-dd only
    val note: String? = null,
)

/** Builds standard vCard 3.0 text (RFC 2426): CRLF line endings, escaping and 75-octet line folding. */
object VCardBuilder {
    private const val CRLF = "\r\n"
    private val birthdayRegex = Regex("""\d{4}-\d{2}-\d{2}""")

    fun build(contacts: List<ContactData>): String {
        val sb = StringBuilder()
        for (c in contacts) {
            sb.append("BEGIN:VCARD").append(CRLF)
            sb.append("VERSION:3.0").append(CRLF)
            line(sb, "N:${esc(c.familyName)};${esc(c.givenName)};${esc(c.middleName)};${esc(c.prefix)};${esc(c.suffix)}")
            line(sb, "FN:${esc(c.displayName)}")
            if (!c.organization.isNullOrBlank()) line(sb, "ORG:${esc(c.organization)}")
            if (!c.title.isNullOrBlank()) line(sb, "TITLE:${esc(c.title)}")
            c.phones.forEach { (number, type) -> line(sb, "TEL;TYPE=$type:${esc(number)}") }
            c.emails.forEach { line(sb, "EMAIL;TYPE=INTERNET:${esc(it)}") }
            c.addresses.forEach { line(sb, "ADR:;;${esc(it)};;;;") }
            if (c.birthday != null && birthdayRegex.matches(c.birthday)) line(sb, "BDAY:${c.birthday}")
            if (!c.note.isNullOrBlank()) line(sb, "NOTE:${esc(c.note)}")
            sb.append("END:VCARD").append(CRLF)
        }
        return sb.toString()
    }

    fun esc(value: String?): String {
        if (value == null) return ""
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
            .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n")
    }

    private fun line(sb: StringBuilder, text: String) {
        var bytes = 0
        var limit = 75
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val len = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
            if (bytes + len > limit) {
                sb.append(CRLF).append(' ')
                bytes = 0
                limit = 74
            }
            sb.appendCodePoint(cp)
            bytes += len
            i += Character.charCount(cp)
        }
        sb.append(CRLF)
    }
}
