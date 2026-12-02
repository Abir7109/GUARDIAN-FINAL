package com.example

import com.example.domain.EvidenceLensImeiStatus
import com.example.domain.EvidenceLensParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceLensParserTest {

    @Test
    fun extractsImeiDeviceAndReceiptFields() {
        val extraction = EvidenceLensParser.parse(
            """
            Samsung Galaxy A54 5G
            IMEI: 490154203237518
            Phone: 01712345678
            https://example.com/receipt
            Date: 12/05/2026
            """.trimIndent(),
        )

        assertEquals("490154203237518", extraction.imei)
        assertEquals("Samsung", extraction.brand)
        assertEquals("Galaxy A54 5G", extraction.model)
        assertEquals(listOf("01712345678"), extraction.phoneNumbers)
        assertEquals(listOf("https://example.com/receipt"), extraction.urls)
        assertEquals(listOf("12/05/2026"), extraction.dates)
    }

    @Test
    fun supportsBanglaDigitsAndModelFamilyAliases() {
        val extraction = EvidenceLensParser.parse(
            """
            Xiaomi Redmi Note 14 Pro+ 5G
            IMEI: ৪৯০১৫৪২০৩২৩৭৫১৮
            """.trimIndent(),
        )

        assertEquals("490154203237518", extraction.imei)
        assertEquals("Xiaomi", extraction.brand)
        assertEquals("Redmi Note 14 Pro+ 5G", extraction.model)
    }

    @Test
    fun failsClosedWhenImeiChecksumIsInvalid() {
        val extraction = EvidenceLensParser.parse("Samsung Galaxy A54\nIMEI: 490154203237519")

        assertNull(extraction.imei)
        assertEquals("490154203237519", extraction.imeiCandidate)
        assertEquals(EvidenceLensImeiStatus.INVALID, EvidenceLensParser.compareImei(extraction, ""))
    }

    @Test
    fun comparesExtractedImeiWithStoredIncidentImei() {
        val extraction = EvidenceLensParser.parse("Google Pixel 7\nIMEI: 490154203237518")

        assertEquals(EvidenceLensImeiStatus.MATCH, EvidenceLensParser.compareImei(extraction, "490154203237518"))
        assertEquals(EvidenceLensImeiStatus.MISMATCH, EvidenceLensParser.compareImei(extraction, "490154203237519"))
        assertEquals(EvidenceLensImeiStatus.NOT_SAVED, EvidenceLensParser.compareImei(extraction, ""))
        assertTrue(extraction.hasText)
    }

    @Test
    fun handlesImageWithoutImei() {
        val extraction = EvidenceLensParser.parse("Walton Primo\nPurchase receipt")

        assertNull(extraction.imei)
        assertNull(extraction.imeiCandidate)
        assertEquals(EvidenceLensImeiStatus.NOT_FOUND, EvidenceLensParser.compareImei(extraction, "490154203237518"))
    }
}
