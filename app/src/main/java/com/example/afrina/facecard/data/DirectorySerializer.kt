package com.example.afrina.facecard.data

import com.example.afrina.facecard.model.BusinessCategory
import com.example.afrina.facecard.model.BusinessProfile
import com.example.afrina.facecard.model.OwnerStatus
import com.example.afrina.facecard.model.SubscriptionPlan
import com.example.afrina.facecard.model.SyncStatus
import com.example.afrina.facecard.model.VerificationStatus
import com.example.afrina.facecard.model.VisitorSalesStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Deterministic normalization, duplicate signature generation, and CSV/JSON import-export
 * for the Tehran Salon & Business Directory.
 *
 * Strictly validates real input fields and never fabricates business names, addresses, or phones.
 */
object DirectorySerializer {

    fun normalizeSignature(name: String, neighborhood: String, phone: String?): String {
        val cleanName = name.trim().lowercase()
            .replace("آ", "ا")
            .replace("ي", "ی")
            .replace("ك", "ک")
            .replace(Regex("\\s+"), " ")
        val cleanHood = neighborhood.trim().lowercase()
            .replace("آ", "ا")
            .replace("ي", "ی")
            .replace("ك", "ک")
            .replace(Regex("\\s+"), " ")
        val cleanPhone = phone.orEmpty().filter { it.isDigit() }
        return "$cleanName|$cleanHood|$cleanPhone"
    }

    data class ParsedBusinessRow(
        val profile: BusinessProfile,
        val signature: String,
    )

    fun parseCsv(csvContent: String, nowMs: Long = System.currentTimeMillis()): Pair<List<ParsedBusinessRow>, Int> {
        val lines = csvContent.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) return emptyList<ParsedBusinessRow>() to 0

        val headerTokens = splitCsvLine(lines.first()).map { it.trim().lowercase() }
        val hasHeader = headerTokens.contains("name") || headerTokens.contains("business_name")
        val dataLines = if (hasHeader) lines.drop(1) else lines

        val nameIdx = headerTokens.indexOfFirst { it == "name" || it == "business_name" }.takeIf { it >= 0 } ?: 0
        val catIdx = headerTokens.indexOfFirst { it == "category" }.takeIf { it >= 0 } ?: 1
        val hoodIdx = headerTokens.indexOfFirst { it == "neighborhood" }.takeIf { it >= 0 } ?: 2
        val addrIdx = headerTokens.indexOfFirst { it == "address" || it == "full_address" }.takeIf { it >= 0 } ?: 3
        val phoneIdx = headerTokens.indexOfFirst { it == "phone" || it == "phone_number" }.takeIf { it >= 0 } ?: 4
        val webIdx = headerTokens.indexOfFirst { it == "website" || it == "public_contact" }.takeIf { it >= 0 } ?: 5
        val descIdx = headerTokens.indexOfFirst { it == "description" }.takeIf { it >= 0 } ?: 6

        val parsed = mutableListOf<ParsedBusinessRow>()
        var invalidCount = 0

        for (line in dataLines) {
            val cols = splitCsvLine(line)
            val name = cols.getOrNull(nameIdx)?.trim().orEmpty()
            val neighborhood = cols.getOrNull(hoodIdx)?.trim().orEmpty()
            val address = cols.getOrNull(addrIdx)?.trim().orEmpty()
            if (name.isBlank() || neighborhood.isBlank() || address.isBlank()) {
                invalidCount++
                continue
            }
            val category = parseCategory(cols.getOrNull(catIdx))
            val phone = cols.getOrNull(phoneIdx)?.trim()?.takeIf { it.isNotBlank() }
            val web = cols.getOrNull(webIdx)?.trim()?.takeIf { it.isNotBlank() }
            val desc = cols.getOrNull(descIdx)?.trim().orEmpty()
            val signature = normalizeSignature(name, neighborhood, phone)

            parsed += ParsedBusinessRow(
                profile = BusinessProfile(
                    id = "biz-${UUID.randomUUID().toString().take(8)}",
                    name = name,
                    category = category,
                    province = "تهران",
                    city = "تهران",
                    neighborhood = neighborhood,
                    fullAddress = address,
                    phoneNumber = phone,
                    websiteOrPublicContact = web,
                    description = desc,
                    verificationStatus = VerificationStatus.UNVERIFIED,
                    ownerStatus = OwnerStatus.UNCLAIMED,
                    visitorStatus = VisitorSalesStatus.NEW,
                    subscriptionPlan = SubscriptionPlan.FREE_DEMO,
                    isDirectorySeed = true,
                    syncStatus = SyncStatus.LOCAL_ONLY,
                    createdAtEpochMs = nowMs,
                    updatedAtEpochMs = nowMs,
                ),
                signature = signature,
            )
        }
        return parsed to invalidCount
    }

    fun parseJson(jsonContent: String, nowMs: Long = System.currentTimeMillis()): Pair<List<ParsedBusinessRow>, Int> {
        val trimmed = jsonContent.trim()
        if (trimmed.isEmpty()) return emptyList<ParsedBusinessRow>() to 0

        val array = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).optJSONArray("businesses") ?: JSONArray()
        }.getOrNull() ?: return emptyList<ParsedBusinessRow>() to 1

        val parsed = mutableListOf<ParsedBusinessRow>()
        var invalidCount = 0

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                invalidCount++
                continue
            }
            val name = obj.optString("name").trim()
            val neighborhood = obj.optString("neighborhood").trim()
            val address = obj.optString("fullAddress", obj.optString("address")).trim()
            if (name.isBlank() || neighborhood.isBlank() || address.isBlank()) {
                invalidCount++
                continue
            }
            val category = parseCategory(obj.optString("category"))
            val phone = obj.optString("phoneNumber", obj.optString("phone")).trim().takeIf { it.isNotBlank() }
            val web = obj.optString("websiteOrPublicContact", obj.optString("website")).trim().takeIf { it.isNotBlank() }
            val desc = obj.optString("description").trim()
            val signature = normalizeSignature(name, neighborhood, phone)

            parsed += ParsedBusinessRow(
                profile = BusinessProfile(
                    id = obj.optString("id").trim().ifBlank { "biz-${UUID.randomUUID().toString().take(8)}" },
                    name = name,
                    category = category,
                    province = obj.optString("province").ifBlank { "تهران" },
                    city = obj.optString("city").ifBlank { "تهران" },
                    neighborhood = neighborhood,
                    fullAddress = address,
                    phoneNumber = phone,
                    websiteOrPublicContact = web,
                    description = desc,
                    verificationStatus = parseVerification(obj.optString("verificationStatus")),
                    ownerStatus = OwnerStatus.UNCLAIMED,
                    visitorStatus = VisitorSalesStatus.NEW,
                    subscriptionPlan = SubscriptionPlan.FREE_DEMO,
                    isDirectorySeed = true,
                    syncStatus = SyncStatus.LOCAL_ONLY,
                    createdAtEpochMs = nowMs,
                    updatedAtEpochMs = nowMs,
                ),
                signature = signature,
            )
        }
        return parsed to invalidCount
    }

    fun exportJson(businesses: List<BusinessProfile>): String {
        val array = JSONArray()
        businesses.forEach { b ->
            array.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("category", b.category.name)
                    put("province", b.province)
                    put("city", b.city)
                    put("neighborhood", b.neighborhood)
                    put("fullAddress", b.fullAddress)
                    put("phoneNumber", b.phoneNumber ?: JSONObject.NULL)
                    put("websiteOrPublicContact", b.websiteOrPublicContact ?: JSONObject.NULL)
                    put("description", b.description)
                    put("verificationStatus", b.verificationStatus.name)
                    put("visitorStatus", b.visitorStatus.name)
                    put("ownerStatus", b.ownerStatus.name)
                    put("subscriptionPlan", b.subscriptionPlan.name)
                    put("createdAtEpochMs", b.createdAtEpochMs)
                    put("updatedAtEpochMs", b.updatedAtEpochMs)
                }
            )
        }
        return JSONObject().put("businesses", array).toString(2)
    }

    fun exportCsv(businesses: List<BusinessProfile>): String {
        val sb = StringBuilder()
        sb.appendLine("id,name,category,province,city,neighborhood,full_address,phone_number,website,verification_status,visitor_status,subscription_plan")
        businesses.forEach { b ->
            sb.appendLine(
                listOf(
                    b.id,
                    b.name,
                    b.category.name,
                    b.province,
                    b.city,
                    b.neighborhood,
                    b.fullAddress,
                    b.phoneNumber.orEmpty(),
                    b.websiteOrPublicContact.orEmpty(),
                    b.verificationStatus.name,
                    b.visitorStatus.name,
                    b.subscriptionPlan.name,
                ).joinToString(",") { escapeCsv(it) }
            )
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result += current.toString()
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result += current.toString()
        return result
    }

    private fun parseCategory(raw: String?): BusinessCategory {
        val norm = raw.orEmpty().trim().uppercase()
        return BusinessCategory.entries.firstOrNull { it.name == norm }
            ?: when {
                norm.contains("BARBER") || norm.contains("MEN") || norm.contains("مردانه") -> BusinessCategory.MENS_BARBERSHOP
                norm.contains("CLINIC") || norm.contains("کلینیک") -> BusinessCategory.BEAUTY_AESTHETIC_CLINIC
                norm.contains("BRIDAL") || norm.contains("عروس") -> BusinessCategory.BRIDAL_WEDDING
                norm.contains("BOUTIQUE") || norm.contains("بوتیک") -> BusinessCategory.FASHION_BOUTIQUE
                norm.contains("WOMEN") || norm.contains("SALON") || norm.contains("بانوان") -> BusinessCategory.WOMENS_BEAUTY_SALON
                else -> BusinessCategory.OTHER_APPOINTMENT
            }
    }

    private fun parseVerification(raw: String?): VerificationStatus {
        val norm = raw.orEmpty().trim().uppercase()
        return VerificationStatus.entries.firstOrNull { it.name == norm } ?: VerificationStatus.UNVERIFIED
    }
}
