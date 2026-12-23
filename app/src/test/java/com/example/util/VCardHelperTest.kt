package com.example.util

import com.example.domain.model.Contact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VCardHelperTest {

    @Test
    fun normalizeAndComparePhones() {
        assertEquals("8801712345678", VCardHelper.normalizePhone("+880 1712-345678"))
        assertEquals("8801712345678", VCardHelper.normalizePhone("008801712345678"))
        assertTrue(VCardHelper.isSamePhone("01712345678", "8801712345678"))
        assertFalse(VCardHelper.isSamePhone("01712345678", "01812345678"))
        assertTrue(VCardHelper.isValidPhone("+880 1712-345678"))
        assertFalse(VCardHelper.isValidPhone("12345"))
        assertFalse(VCardHelper.isValidPhone("abc123456"))
    }

    @Test
    fun exportAndParseVCardPreservesFavoritesAndFields() {
        val contacts = listOf(
            Contact(
                id = 1L,
                accountId = 10L,
                name = "Sakibur Rahman",
                phone = "+8801712345678",
                normalizedPhone = "8801712345678",
                email = "sakib@example.com",
                address = "Dhaka, Bangladesh",
                note = "Line 1\nLine 2; important",
                isFavorite = true
            ),
            Contact(
                id = 2L,
                accountId = 10L,
                name = "Amina Karim",
                phone = "+8801812345678",
                normalizedPhone = "8801812345678",
                isFavorite = false
            )
        )

        val vcf = VCardHelper.exportToVCard(contacts)
        val parsed = VCardHelper.parseVCard(vcf)

        assertEquals(2, parsed.size)

        assertEquals("Sakibur Rahman", parsed[0].name)
        assertEquals("+8801712345678", parsed[0].phone)
        assertEquals("sakib@example.com", parsed[0].email)
        assertEquals("Dhaka, Bangladesh", parsed[0].address)
        assertEquals("Line 1\nLine 2; important", parsed[0].note)
        assertTrue(parsed[0].isFavorite)

        assertEquals("Amina Karim", parsed[1].name)
        assertEquals("+8801812345678", parsed[1].phone)
        assertFalse(parsed[1].isFavorite)
    }

    @Test
    fun parseVCardSupportsStarredCategoryAndUnfoldedLines() {
        val raw = """
            BEGIN:VCARD
            VERSION:3.0
            FN:Long Name
             Example
            TEL;TYPE=CELL:+15551234567
            CATEGORIES:Family,Starred
            END:VCARD
        """.trimIndent()

        val parsed = VCardHelper.parseVCard(raw)
        assertEquals(1, parsed.size)
        assertEquals("Long NameExample", parsed[0].name)
        assertEquals("+15551234567", parsed[0].phone)
        assertTrue(parsed[0].isFavorite)
    }
}
