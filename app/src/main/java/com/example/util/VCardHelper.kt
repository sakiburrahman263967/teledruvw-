package com.example.util

import com.example.domain.model.Contact
import com.example.domain.model.ParsedContact

object VCardHelper {
    const val BACKUP_FILE_PREFIX = "teledruvw_contacts"
    const val BACKUP_FILE_NAME = "teledruvw_contacts_backup.vcf"
    const val VCARD_MIME = "text/vcard"

    /**
     * Normalizes a phone number for duplicate detection by keeping digits only.
     * Strips leading international exit codes like 00 when present and compares
     * consistently across local/international formats via [isSamePhone].
     */
    fun normalizePhone(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            hasPlus -> digits
            digits.startsWith("00") && digits.length > 6 -> digits.removePrefix("00")
            else -> digits
        }
    }

    /**
     * Returns digits suitable for wa.me / t.me links.
     */
    fun phoneDigitsForLink(raw: String): String {
        return raw.filter { it.isDigit() }
    }

    /**
     * Checks whether two normalized phone numbers refer to the same contact.
     * Matches exact digits or the trailing 10 digits when both are >= 10 digits
     * (handles local vs country-code formatting like 01712... vs +8801712...).
     */
    fun isSamePhone(normalizedA: String, normalizedB: String): Boolean {
        if (normalizedA.isEmpty() || normalizedB.isEmpty()) return false
        if (normalizedA == normalizedB) return true
        val minLen = minOf(normalizedA.length, normalizedB.length)
        if (minLen >= 10) {
            return normalizedA.takeLast(10) == normalizedB.takeLast(10)
        }
        return false
    }

    /**
     * Validates a user-entered phone number: allows +, digits, spaces, dashes,
     * parentheses, and dots, requiring 6 to 18 digits.
     */
    fun isValidPhone(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (!trimmed.matches(Regex("^[+]?[0-9\\s\\-().]+$"))) return false
        val digits = trimmed.filter { it.isDigit() }
        return digits.length in 6..18
    }

    fun exportToVCard(contacts: List<Contact>): String {
        val sb = StringBuilder()
        for (contact in contacts) {
            sb.append("BEGIN:VCARD\r\n")
            sb.append("VERSION:3.0\r\n")
            sb.append("FN:").append(escapeValue(contact.name.trim())).append("\r\n")
            sb.append("N:;").append(escapeValue(contact.name.trim())).append(";;;\r\n")
            sb.append("TEL;TYPE=CELL:").append(contact.phone.trim()).append("\r\n")
            if (contact.email.isNotBlank()) {
                sb.append("EMAIL;TYPE=INTERNET:").append(escapeValue(contact.email.trim())).append("\r\n")
            }
            if (contact.address.isNotBlank()) {
                sb.append("ADR;TYPE=HOME:;;").append(escapeValue(contact.address.trim())).append(";;;;\r\n")
            }
            if (contact.note.isNotBlank()) {
                sb.append("NOTE:").append(escapeValue(contact.note.trim())).append("\r\n")
            }
            if (contact.isFavorite) {
                sb.append("CATEGORIES:Teledruvw,Favorites\r\n")
            } else {
                sb.append("CATEGORIES:Teledruvw\r\n")
            }
            sb.append("END:VCARD\r\n")
        }
        return sb.toString()
    }

    fun parseVCard(content: String): List<ParsedContact> {
        val unfolded = unfoldLines(content)
        val results = mutableListOf<ParsedContact>()
        var insideCard = false
        var fn = ""
        var n = ""
        var phone = ""
        var email = ""
        var address = ""
        var note = ""
        var isFavorite = false

        for (rawLine in unfolded) {
            val line = rawLine.trim()
            if (line.equals("BEGIN:VCARD", ignoreCase = true)) {
                insideCard = true
                fn = ""
                n = ""
                phone = ""
                email = ""
                address = ""
                note = ""
                isFavorite = false
                continue
            }
            if (line.equals("END:VCARD", ignoreCase = true)) {
                if (insideCard) {
                    val resolvedName = fn.ifBlank { n }.ifBlank { phone }
                    if (resolvedName.isNotBlank() && phone.isNotBlank()) {
                        results.add(
                            ParsedContact(
                                name = resolvedName.trim(),
                                phone = phone.trim(),
                                email = email.trim(),
                                address = address.trim(),
                                note = note.trim(),
                                isFavorite = isFavorite
                            )
                        )
                    }
                }
                insideCard = false
                continue
            }
            if (!insideCard) continue

            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val keyPart = line.substring(0, colonIdx).uppercase()
            val valuePart = line.substring(colonIdx + 1)
            val baseProp = keyPart.substringBefore(';').substringAfter('.')

            when (baseProp) {
                "FN" -> if (fn.isBlank()) fn = unescapeValue(valuePart)
                "N" -> if (n.isBlank()) {
                    val parts = valuePart.split(';').map { unescapeValue(it).trim() }
                    val given = parts.getOrNull(1).orEmpty()
                    val family = parts.getOrNull(0).orEmpty()
                    n = listOf(given, family).filter { it.isNotBlank() }.joinToString(" ")
                }
                "TEL" -> if (phone.isBlank() || keyPart.contains("PREF")) {
                    val cleaned = unescapeValue(valuePart).trim()
                    if (cleaned.isNotBlank()) phone = cleaned
                }
                "EMAIL" -> if (email.isBlank()) email = unescapeValue(valuePart)
                "ADR" -> if (address.isBlank()) {
                    val parts = valuePart.split(';').map { unescapeValue(it).trim() }.filter { it.isNotBlank() }
                    address = parts.joinToString(", ")
                }
                "NOTE" -> if (note.isBlank()) note = unescapeValue(valuePart)
                "CATEGORIES" -> {
                    val cats = valuePart.split(',').map { unescapeValue(it).trim().lowercase() }
                    if (cats.any { it == "favorites" || it == "favorite" || it == "starred" }) {
                        isFavorite = true
                    }
                }
            }
        }
        return results
    }

    fun buildWhatsAppUrl(phone: String): String {
        val digits = phoneDigitsForLink(phone)
        return "https://wa.me/$digits"
    }

    fun buildTelegramUrl(phone: String): String {
        val digits = phoneDigitsForLink(phone)
        return "https://t.me/+$digits"
    }

    private fun unfoldLines(content: String): List<String> {
        val rawLines = content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = mutableListOf<String>()
        for (line in rawLines) {
            if ((line.startsWith(" ") || line.startsWith("\t")) && out.isNotEmpty()) {
                out[out.lastIndex] = out.last() + line.substring(1)
            } else {
                out.add(line)
            }
        }
        return out
    }

    private fun escapeValue(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\r\n", "\\n")
            .replace("\n", "\\n")
            .replace("\r", "\\n")
            .replace(";", "\\;")
            .replace(",", "\\,")
    }

    private fun unescapeValue(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                val next = value[i + 1]
                when (next) {
                    'n', 'N' -> sb.append('\n')
                    ';' -> sb.append(';')
                    ',' -> sb.append(',')
                    '\\' -> sb.append('\\')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}
