package com.example.domain

import com.example.security.KeystoreCryptoManager

data class EvidenceLensExtraction(
    val rawText: String,
    val imei: String?,
    val imeiCandidate: String?,
    val brand: String?,
    val model: String?,
    val phoneNumbers: List<String>,
    val urls: List<String>,
    val dates: List<String>,
) {
    val hasText: Boolean get() = rawText.isNotBlank()
}

enum class EvidenceLensImeiStatus {
    MATCH,
    MISMATCH,
    NOT_SAVED,
    INVALID,
    NOT_FOUND,
}

object EvidenceLensParser {
    private val imeiPattern = Regex("(?<!\\d)(?:\\d[ \\t-]?){14}\\d(?!\\d)")
    private val phonePattern = Regex("(?<!\\d)(?:\\+?880|0)1[3-9]\\d{8}(?!\\d)")
    private val urlPattern = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val datePattern = Regex(
        "\\b(?:\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\s+(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\s+\\d{2,4})\\b",
        RegexOption.IGNORE_CASE,
    )
    private val labelPrefix = Regex("(?i)^\\s*(?:brand|device|phone|product|model|item)\\s*[:#-]?\\s*")
    private val imeiLabel = Regex("(?i)\\bimei\\s*[:#-]?")
    private val whitespace = Regex("\\s+")
    private val trailingUrlPunctuation = Regex("[.,;:!?)\\]}]+$")

    private data class BrandAlias(val brand: String, val alias: String)

    private val brands = listOf(
        BrandAlias("Samsung", "Samsung"),
        BrandAlias("Samsung", "Galaxy"),
        BrandAlias("Xiaomi", "Xiaomi"),
        BrandAlias("Xiaomi", "Redmi"),
        BrandAlias("Xiaomi", "POCO"),
        BrandAlias("Google", "Google"),
        BrandAlias("Google", "Pixel"),
        BrandAlias("Apple", "Apple"),
        BrandAlias("Apple", "iPhone"),
        BrandAlias("OnePlus", "OnePlus"),
        BrandAlias("Oppo", "Oppo"),
        BrandAlias("Vivo", "Vivo"),
        BrandAlias("Realme", "Realme"),
        BrandAlias("Nokia", "Nokia"),
        BrandAlias("Motorola", "Motorola"),
        BrandAlias("Motorola", "Moto"),
        BrandAlias("Huawei", "Huawei"),
        BrandAlias("Honor", "Honor"),
        BrandAlias("Tecno", "Tecno"),
        BrandAlias("Infinix", "Infinix"),
        BrandAlias("Walton", "Walton"),
        BrandAlias("Symphony", "Symphony"),
        BrandAlias("Nothing", "Nothing"),
    )

    fun parse(rawText: String): EvidenceLensExtraction {
        val text = normalizeDigits(rawText).replace('\u00A0', ' ')
        val candidates = imeiPattern.findAll(text)
            .map { it.value.filter(Char::isDigit) }
            .filter { it.length == 15 }
            .distinct()
            .toList()
        val validImei = candidates.firstOrNull { KeystoreCryptoManager.isValidLuhnImei(it) }
        val candidate = validImei ?: candidates.firstOrNull()
        val (brand, model) = extractBrandModel(text)

        return EvidenceLensExtraction(
            rawText = rawText.trim(),
            imei = validImei,
            imeiCandidate = candidate,
            brand = brand,
            model = model,
            phoneNumbers = phonePattern.findAll(text).map { it.value }.distinct().toList(),
            urls = urlPattern.findAll(text)
                .map { it.value.replace(trailingUrlPunctuation, "") }
                .distinct()
                .toList(),
            dates = datePattern.findAll(text).map { it.value }.distinct().toList(),
        )
    }

    fun compareImei(extraction: EvidenceLensExtraction, storedImei: String?): EvidenceLensImeiStatus {
        val stored = normalizeImei(storedImei)
        return when {
            extraction.imei != null && stored.isNotBlank() ->
                if (extraction.imei == stored) EvidenceLensImeiStatus.MATCH else EvidenceLensImeiStatus.MISMATCH
            extraction.imei != null -> EvidenceLensImeiStatus.NOT_SAVED
            extraction.imeiCandidate != null -> EvidenceLensImeiStatus.INVALID
            else -> EvidenceLensImeiStatus.NOT_FOUND
        }
    }

    fun normalizeImei(value: String?): String = value.orEmpty().filter(Char::isDigit)

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { char ->
            append(
                when (char) {
                    in '\u09E6'..'\u09EF' -> '0' + (char - '\u09E6')
                    in '\u0660'..'\u0669' -> '0' + (char - '\u0660')
                    else -> char
                },
            )
        }
    }

    private fun extractBrandModel(text: String): Pair<String?, String?> {
        val lines = text.lines().map { it.trim().trim('|', ',', ';') }.filter { it.isNotBlank() }
        for (line in lines) {
            val normalizedLine = line.replace(labelPrefix, "").trim()
            val match = brands.firstOrNull { containsWord(normalizedLine, it.alias) } ?: continue
            return match.brand to cleanModel(normalizedLine, match)
        }
        val modelLine = lines.firstOrNull { it.startsWith("model", ignoreCase = true) }
        if (modelLine != null) {
            val value = if (':' in modelLine) modelLine.substringAfter(':') else modelLine.drop("model".length)
            val cleaned = cleanNoise(value)
            if (cleaned.isNotBlank()) return null to cleaned
        }
        return null to null
    }

    private fun cleanModel(line: String, match: BrandAlias): String? {
        val cleaned = cleanNoise(line.replace(labelPrefix, "").trim())
        if (cleaned.isBlank()) return null
        val withoutBrand = if (match.alias.equals(match.brand, ignoreCase = true)) {
            cleaned.replaceFirst(Regex("(?i)\\b${Regex.escape(match.alias)}\\b"), "").trim()
        } else {
            cleaned
        }
        val model = if (withoutBrand.length < 3 || withoutBrand.all { it.isDigit() }) cleaned else withoutBrand
        val candidate = model.trim(':', '-', '|', ',', ';', '.', ' ')
        return candidate.takeIf { it.length >= 2 && it.any(Char::isLetterOrDigit) }
    }

    private fun cleanNoise(value: String): String = value
        .replace(imeiPattern, " ")
        .replace(phonePattern, " ")
        .replace(urlPattern, " ")
        .replace(imeiLabel, " ")
        .replace(whitespace, " ")
        .trim()

    private fun containsWord(value: String, word: String): Boolean =
        Regex("(?i)(?<![A-Za-z])${Regex.escape(word)}(?![A-Za-z])").containsMatchIn(value)
}
