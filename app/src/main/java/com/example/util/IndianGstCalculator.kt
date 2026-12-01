package com.example.util

import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.HsnTaxSummary
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.Party
import com.example.model.TaxType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

object IndianGstCalculator {

    val INDIAN_STATES = listOf(
        "Andhra Pradesh",
        "Arunachal Pradesh",
        "Assam",
        "Bihar",
        "Chhattisgarh",
        "Delhi",
        "Goa",
        "Gujarat",
        "Haryana",
        "Himachal Pradesh",
        "Jammu & Kashmir",
        "Jharkhand",
        "Karnataka",
        "Kerala",
        "Ladakh",
        "Madhya Pradesh",
        "Maharashtra",
        "Manipur",
        "Meghalaya",
        "Mizoram",
        "Nagaland",
        "Odisha",
        "Puducherry",
        "Punjab",
        "Rajasthan",
        "Sikkim",
        "Tamil Nadu",
        "Telangana",
        "Tripura",
        "Uttar Pradesh",
        "Uttarakhand",
        "West Bengal",
    )

    val GST_CODE_TO_STATE: Map<String, String> = mapOf(
        "01" to "Jammu & Kashmir",
        "02" to "Himachal Pradesh",
        "03" to "Punjab",
        "04" to "Chandigarh",
        "05" to "Uttarakhand",
        "06" to "Haryana",
        "07" to "Delhi",
        "08" to "Rajasthan",
        "09" to "Uttar Pradesh",
        "10" to "Bihar",
        "11" to "Sikkim",
        "12" to "Arunachal Pradesh",
        "13" to "Nagaland",
        "14" to "Manipur",
        "15" to "Mizoram",
        "16" to "Tripura",
        "17" to "Meghalaya",
        "18" to "Assam",
        "19" to "West Bengal",
        "20" to "Jharkhand",
        "21" to "Odisha",
        "22" to "Chhattisgarh",
        "23" to "Madhya Pradesh",
        "24" to "Gujarat",
        "26" to "Dadra & Nagar Haveli and Daman & Diu",
        "27" to "Maharashtra",
        "29" to "Karnataka",
        "30" to "Goa",
        "31" to "Lakshadweep",
        "32" to "Kerala",
        "33" to "Tamil Nadu",
        "34" to "Puducherry",
        "35" to "Andaman & Nicobar Islands",
        "36" to "Telangana",
        "37" to "Andhra Pradesh",
        "38" to "Ladakh",
    )

    private val STATE_NAME_TO_CODE: Map<String, String> = GST_CODE_TO_STATE.entries
        .associate { (code, name) -> name.lowercase(Locale.US) to code } + mapOf(
        "up" to "09",
        "u.p." to "09",
        "rj" to "08",
        "raj" to "08",
        "mp" to "23",
        "m.p." to "23",
        "hr" to "06",
        "dl" to "07",
        "new delhi" to "07",
        "mh" to "27",
        "gj" to "24",
        "pb" to "03",
        "uk" to "05",
        "wb" to "19",
        "ap" to "37",
        "tn" to "33",
        "ka" to "29",
        "kl" to "32",
        "br" to "10",
        "jh" to "20",
        "cg" to "22",
        "orissa" to "21",
        "jammu and kashmir" to "01",
    )

    val COMMON_UNITS = listOf("TON", "KG", "QTL", "BAG", "PCS", "CFT", "CUM", "LTR", "MTR", "BOX", "NOS")
    val COMMON_GST_RATES = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    fun todayFormatted(): String =
        SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date())

    fun round2(value: Double): Double =
        (value * 100.0).roundToLong() / 100.0

    fun round3(value: Double): Double =
        (value * 1000.0).roundToLong() / 1000.0

    /**
     * Parses a decimal number strictly (like JS parseFloat), preserving exact decimal weights
     * such as "3.10" or "43.995" without ever multiplying by 100.
     */
    fun parseDecimalNumber(raw: String): Double {
        val cleaned = raw.trim()
            .replace("₹", "")
            .replace(",", "")
            .replace(" ", "")
        if (cleaned.isEmpty()) return 0.0
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    }

    fun stateNameFromGstin(gstin: String): String {
        val clean = gstin.trim().uppercase(Locale.US)
        if (clean.length < 2) return ""
        return GST_CODE_TO_STATE[clean.substring(0, 2)].orEmpty()
    }

    fun stateCodeFor(stateName: String, gstin: String = ""): String {
        val cleanGstin = gstin.trim().uppercase(Locale.US)
        if (cleanGstin.length >= 2) {
            val prefix = cleanGstin.substring(0, 2)
            if (prefix in GST_CODE_TO_STATE) return prefix
        }
        val cleanState = stateName.trim()
        if (cleanState.isEmpty()) return ""
        // Handle already-formatted strings like "Rajasthan (08)" or "08-Rajasthan"
        val embeddedCode = Regex("""\b(\d{2})\b""").find(cleanState)?.groupValues?.get(1)
        if (embeddedCode != null && embeddedCode in GST_CODE_TO_STATE) return embeddedCode

        val normalized = cleanState
            .replace(Regex("""\s*\(\d{2}\)\s*"""), "")
            .trim()
            .lowercase(Locale.US)
        return STATE_NAME_TO_CODE[normalized]
            ?: STATE_NAME_TO_CODE.entries.firstOrNull { (k, _) ->
                normalized.contains(k) || k.contains(normalized)
            }?.value.orEmpty()
    }

    fun cleanStateName(stateName: String, gstin: String = ""): String {
        val stripped = stateName
            .replace(Regex("""\s*\(\d{2}\)\s*"""), "")
            .replace(Regex("""^\d{2}\s*[-–:]\s*"""), "")
            .trim()
        if (stripped.isNotBlank()) {
            val code = stateCodeFor(stripped, gstin)
            return GST_CODE_TO_STATE[code] ?: stripped
        }
        return stateNameFromGstin(gstin)
    }

    fun formatStateWithCode(stateName: String, gstin: String = ""): String {
        val cleanName = cleanStateName(stateName, gstin)
        val code = stateCodeFor(cleanName, gstin)
        return when {
            cleanName.isNotBlank() && code.isNotBlank() -> "$cleanName ($code)"
            cleanName.isNotBlank() -> cleanName
            code.isNotBlank() -> GST_CODE_TO_STATE[code]?.let { "$it ($code)" } ?: "Code $code"
            else -> ""
        }
    }

    fun resolveFullBillingAddress(invoice: Invoice): String =
        listOf(invoice.buyerAddress.trim(), invoice.buyerCityPin.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")

    fun resolveShippingName(invoice: Invoice): String =
        invoice.consigneeName.trim().ifBlank { invoice.buyerName.trim() }

    fun resolveShippingAddress(invoice: Invoice): String {
        val ship = invoice.consigneeAddress.trim()
        if (ship.isNotBlank()) return ship
        return resolveFullBillingAddress(invoice)
    }

    fun resolveShippingState(invoice: Invoice, fallbackState: String = ""): String {
        val raw = invoice.consigneeState.trim()
            .ifBlank { invoice.buyerState.trim() }
            .ifBlank { stateNameFromGstin(invoice.buyerGstin) }
            .ifBlank { fallbackState.trim() }
        return cleanStateName(raw, invoice.buyerGstin)
    }

    fun resolvePlaceOfSupply(invoice: Invoice, sellerState: String = ""): String {
        val shipState = resolveShippingState(invoice, sellerState)
        val gstinForCode = if (invoice.consigneeState.isBlank() ||
            cleanStateName(invoice.consigneeState).equals(cleanStateName(invoice.buyerState, invoice.buyerGstin), ignoreCase = true)
        ) {
            invoice.buyerGstin
        } else {
            ""
        }
        return formatStateWithCode(shipState, gstinForCode)
    }

    fun detectTaxType(sellerState: String, buyerState: String): TaxType {
        val sCode = stateCodeFor(sellerState)
        val bCode = stateCodeFor(buyerState)
        if (sCode.isNotBlank() && bCode.isNotBlank()) {
            return if (sCode == bCode) TaxType.CGST_SGST else TaxType.IGST
        }
        val s = cleanStateName(sellerState).lowercase(Locale.US)
        val b = cleanStateName(buyerState).lowercase(Locale.US)
        if (s.isBlank() || b.isBlank()) return TaxType.IGST
        return if (s == b) TaxType.CGST_SGST else TaxType.IGST
    }

    /**
     * Automatically normalizes any new, saved, or restored invoice so that:
     * 1. Buyer GSTIN / Address / State are filled from GSTIN prefix or matching saved Party when missing.
     * 2. Shipped To / Consignee Address and State always fall back to Billing Address when blank.
     * 3. Exact decimal weights (e.g. 3.10 Ton) are preserved without scaling.
     * 4. Tax type (IGST vs CGST+SGST) and GST breakup (taxable, CGST, SGST, IGST, total, words) are complete.
     */
    fun normalizeInvoice(
        invoice: Invoice,
        sellerState: String = "",
        parties: List<Party> = emptyList(),
    ): Invoice {
        val matchedParty = parties.firstOrNull { party ->
            (invoice.buyerGstin.isNotBlank() && party.gstin.equals(invoice.buyerGstin, ignoreCase = true)) ||
                (invoice.buyerName.isNotBlank() && party.name.trim().equals(invoice.buyerName.trim(), ignoreCase = true))
        }

        val resolvedBuyerGstin = invoice.buyerGstin.trim().uppercase(Locale.US)
            .ifBlank { matchedParty?.gstin?.trim()?.uppercase(Locale.US).orEmpty() }
        val resolvedBuyerAddress = invoice.buyerAddress.trim()
            .ifBlank { matchedParty?.address?.trim().orEmpty() }
        val resolvedBuyerCityPin = invoice.buyerCityPin.trim()
            .ifBlank { matchedParty?.cityPin?.trim().orEmpty() }
        val resolvedBuyerMobile = invoice.buyerMobile.trim()
            .ifBlank { matchedParty?.mobile?.trim().orEmpty() }
        val resolvedBuyerState = cleanStateName(
            stateName = invoice.buyerState.trim()
                .ifBlank { matchedParty?.state?.trim().orEmpty() }
                .ifBlank { stateNameFromGstin(resolvedBuyerGstin) }
                .ifBlank { sellerState.trim() },
            gstin = resolvedBuyerGstin,
        )

        val billingFullAddr = listOf(resolvedBuyerAddress, resolvedBuyerCityPin)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")

        val resolvedConsigneeName = invoice.consigneeName.trim()
            .ifBlank { matchedParty?.consigneeName?.trim().orEmpty() }
            .ifBlank { invoice.buyerName.trim() }
        val resolvedConsigneeAddress = invoice.consigneeAddress.trim()
            .ifBlank { matchedParty?.consigneeAddress?.trim().orEmpty() }
            .ifBlank { billingFullAddr }
        val resolvedConsigneeState = cleanStateName(
            stateName = invoice.consigneeState.trim()
                .ifBlank { matchedParty?.consigneeState?.trim().orEmpty() }
                .ifBlank { resolvedBuyerState },
            gstin = if (invoice.consigneeState.isBlank()) resolvedBuyerGstin else "",
        )

        val rawTaxType = TaxType.fromRaw(invoice.taxType)
        val hasAnyPositiveGstRate = invoice.items.any { it.gstRate > 0.0 }
        val resolvedTaxType = when {
            rawTaxType == TaxType.EXEMPT && !hasAnyPositiveGstRate -> TaxType.EXEMPT
            invoice.taxType.isBlank() || (hasAnyPositiveGstRate && invoice.totalTax <= 0.0) ->
                detectTaxType(sellerState, resolvedBuyerState)
            else -> rawTaxType
        }

        val normalizedBase = invoice.copy(
            buyerAddress = resolvedBuyerAddress,
            buyerCityPin = resolvedBuyerCityPin,
            buyerGstin = resolvedBuyerGstin,
            buyerState = resolvedBuyerState,
            buyerMobile = resolvedBuyerMobile,
            consigneeName = resolvedConsigneeName,
            consigneeAddress = resolvedConsigneeAddress,
            consigneeState = resolvedConsigneeState,
            taxType = resolvedTaxType.name,
        )

        val missingTaxBreakup = normalizedBase.items.isNotEmpty() && (
            normalizedBase.grandTotal <= 0.0 ||
                normalizedBase.taxableValue <= 0.0 ||
                normalizedBase.amountInWords.isBlank() ||
                (hasAnyPositiveGstRate && resolvedTaxType != TaxType.EXEMPT && normalizedBase.totalTax <= 0.0) ||
                (resolvedTaxType == TaxType.CGST_SGST && normalizedBase.totalTax > 0.0 && normalizedBase.cgstAmount <= 0.0 && normalizedBase.sgstAmount <= 0.0) ||
                (resolvedTaxType == TaxType.IGST && normalizedBase.totalTax > 0.0 && normalizedBase.igstAmount <= 0.0)
            )

        return if (missingTaxBreakup) {
            recalculateInvoice(normalizedBase, enableRoundOff = true)
        } else {
            normalizedBase
        }
    }

    fun computeLineItem(item: InvoiceLineItem, taxType: TaxType): InvoiceLineItem {
        val qty = item.quantity.coerceAtLeast(0.0)
        val rate = item.rate.coerceAtLeast(0.0)
        val gst = if (taxType == TaxType.EXEMPT) 0.0 else item.gstRate.coerceIn(0.0, 100.0)
        val taxable = round2(qty * rate)
        val tax = round2(taxable * gst / 100.0)
        val total = round2(taxable + tax)
        return item.copy(
            quantity = round3(qty),
            rate = round2(rate),
            gstRate = gst,
            taxableAmount = taxable,
            taxAmount = tax,
            lineTotal = total,
        )
    }

    fun recalculateInvoice(
        invoice: Invoice,
        enableRoundOff: Boolean = true,
    ): Invoice {
        val taxType = TaxType.fromRaw(invoice.taxType)
        val computedItems = invoice.items.map { computeLineItem(it, taxType) }
        val totalQty = round3(computedItems.sumOf { it.quantity })
        val taxableValue = round2(computedItems.sumOf { it.taxableAmount })
        val totalTax = round2(computedItems.sumOf { it.taxAmount })

        val igst: Double
        val cgst: Double
        val sgst: Double
        when (taxType) {
            TaxType.IGST -> {
                igst = totalTax
                cgst = 0.0
                sgst = 0.0
            }
            TaxType.CGST_SGST -> {
                igst = 0.0
                cgst = round2(totalTax / 2.0)
                sgst = round2(totalTax - cgst)
            }
            TaxType.EXEMPT -> {
                igst = 0.0
                cgst = 0.0
                sgst = 0.0
            }
        }

        val rawGrand = round2(taxableValue + igst + cgst + sgst)
        val roundedGrand = if (enableRoundOff) rawGrand.roundToLong().toDouble() else rawGrand
        val roundOff = round2(roundedGrand - rawGrand)
        val words = amountToIndianRupeesWords(roundedGrand)

        return invoice.copy(
            items = computedItems,
            totalQty = totalQty,
            taxableValue = taxableValue,
            igstAmount = igst,
            cgstAmount = cgst,
            sgstAmount = sgst,
            totalTax = round2(igst + cgst + sgst),
            roundOff = roundOff,
            grandTotal = roundedGrand,
            amountInWords = words,
        )
    }

    fun buildHsnSummaries(invoice: Invoice): List<HsnTaxSummary> {
        val taxType = TaxType.fromRaw(invoice.taxType)
        return invoice.items
            .groupBy { Pair(it.hsnSac.ifBlank { "-" }, it.gstRate) }
            .map { (key, list) ->
                val taxable = round2(list.sumOf { it.taxableAmount })
                val tax = round2(list.sumOf { it.taxAmount })
                val igst = if (taxType == TaxType.IGST) tax else 0.0
                val cgst = if (taxType == TaxType.CGST_SGST) round2(tax / 2.0) else 0.0
                val sgst = if (taxType == TaxType.CGST_SGST) round2(tax - cgst) else 0.0
                HsnTaxSummary(
                    hsnSac = key.first,
                    taxableValue = taxable,
                    gstRate = if (taxType == TaxType.EXEMPT) 0.0 else key.second,
                    taxType = taxType,
                    igstAmount = igst,
                    cgstAmount = cgst,
                    sgstAmount = sgst,
                    totalTax = round2(igst + cgst + sgst),
                )
            }
    }

    fun formatIndianCurrency(amount: Double, includeSymbol: Boolean = true): String {
        val negative = amount < 0
        val absVal = abs(round2(amount))
        val paiseTotal = (absVal * 100.0).roundToLong()
        val rupees = paiseTotal / 100
        val paise = paiseTotal % 100
        val rupeeStr = formatIndianInteger(rupees)
        val prefix = buildString {
            if (negative) append("-")
            if (includeSymbol) append("₹")
        }
        return "$prefix$rupeeStr.${paise.toString().padStart(2, '0')}"
    }

    fun formatIndianInteger(number: Long): String {
        val str = number.toString()
        if (str.length <= 3) return str
        val lastThree = str.takeLast(3)
        val remaining = str.dropLast(3)
        val grouped = remaining.reversed().chunked(2).joinToString(",").reversed()
        return "$grouped,$lastThree"
    }

    fun formatQty(qty: Double): String {
        val rounded = round3(qty)
        val asLong = rounded.toLong()
        return if (abs(rounded - asLong) < 0.0001) {
            asLong.toString()
        } else {
            String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    fun formatQtyFixed3(qty: Double): String =
        String.format(Locale.US, "%.3f", round3(qty))

    fun amountToIndianRupeesWords(amount: Double): String {
        val absVal = abs(round2(amount))
        val paiseTotal = (absVal * 100.0).roundToLong()
        val rupees = paiseTotal / 100
        val paise = (paiseTotal % 100).toInt()

        val rupeeWords = if (rupees == 0L) "Zero" else numberToIndianWords(rupees)
        return if (paise > 0) {
            "Indian Rupees $rupeeWords and ${numberToIndianWords(paise.toLong())} Paise Only"
        } else {
            "Indian Rupees $rupeeWords Only"
        }
    }

    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen",
    )
    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety",
    )

    private fun twoDigits(n: Int): String = when {
        n == 0 -> ""
        n < 20 -> ONES[n]
        else -> {
            val t = TENS[n / 10]
            val o = ONES[n % 10]
            if (o.isEmpty()) t else "$t $o"
        }
    }

    private fun threeDigits(n: Int): String {
        val h = n / 100
        val rem = n % 100
        return buildString {
            if (h > 0) {
                append(ONES[h])
                append(" Hundred")
                if (rem > 0) append(" ")
            }
            if (rem > 0) append(twoDigits(rem))
        }
    }

    private fun numberToIndianWords(num: Long): String {
        if (num == 0L) return "Zero"
        var n = num
        val parts = mutableListOf<String>()

        val crore = (n / 10_000_000L).toInt()
        n %= 10_000_000L
        if (crore > 0) parts.add("${numberToIndianWords(crore.toLong())} Crore")

        val lakh = (n / 100_000L).toInt()
        n %= 100_000L
        if (lakh > 0) parts.add("${twoDigits(lakh)} Lakh")

        val thousand = (n / 1_000L).toInt()
        n %= 1_000L
        if (thousand > 0) parts.add("${twoDigits(thousand)} Thousand")

        val rest = n.toInt()
        if (rest > 0) parts.add(threeDigits(rest))

        return parts.joinToString(" ").trim()
    }

    // --- SMART AUTO-INCREMENTING INVOICE NUMBER & DUPLICATE CHECK ---

    data class ParsedInvoiceNumber(
        val prefix: String,
        val number: Long,
        val digitWidth: Int,
    )

    private val TRAILING_DIGITS_REGEX = Regex("""^(.*?)(\d+)$""")

    fun parseInvoiceNumberParts(raw: String): ParsedInvoiceNumber? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val match = TRAILING_DIGITS_REGEX.matchEntire(trimmed) ?: return null
        val prefix = match.groupValues[1]
        val digits = match.groupValues[2]
        val numeric = digits.toLongOrNull() ?: return null
        return ParsedInvoiceNumber(
            prefix = prefix,
            number = numeric,
            digitWidth = digits.length,
        )
    }

    fun formatIncrementedInvoiceNumber(prefix: String, nextNumber: Long, digitWidth: Int): String {
        val formattedDigits = if (digitWidth > 1) {
            nextNumber.toString().padStart(digitWidth, '0')
        } else {
            nextNumber.toString()
        }
        return "$prefix$formattedDigits"
    }

    /**
     * Scans all saved invoices to determine the highest invoice number (preserving prefix & zero-padding,
     * e.g., INV-045 -> INV-046, 45 -> 46, SB/26-27/009 -> SB/26-27/010) and guarantees uniqueness.
     */
    fun suggestNextInvoiceNumber(
        existingInvoices: List<Invoice>,
        billType: BillType,
        profile: BusinessProfile,
    ): String {
        val sameTypeInvoices = existingInvoices.filter { it.billType == billType.name }
        val pool = if (sameTypeInvoices.isNotEmpty()) {
            sameTypeInvoices
        } else if (billType == BillType.SALE) {
            existingInvoices
        } else {
            emptyList()
        }

        var bestParsed: ParsedInvoiceNumber? = null
        for (inv in pool) {
            val parsed = parseInvoiceNumberParts(inv.invoiceNumber) ?: continue
            if (bestParsed == null || parsed.number > bestParsed.number) {
                bestParsed = parsed
            }
        }

        val usedKeys = existingInvoices
            .map { it.invoiceNumber.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .toSet()

        val basePrefix: String
        var candidateNum: Long
        val digitWidth: Int

        if (bestParsed != null) {
            basePrefix = bestParsed.prefix
            digitWidth = bestParsed.digitWidth
            val fromHighest = bestParsed.number + 1L
            candidateNum = if (billType == BillType.SALE && profile.nextInvoiceNumber > fromHighest) {
                profile.nextInvoiceNumber
            } else {
                fromHighest
            }
        } else {
            basePrefix = if (billType == BillType.PURCHASE && profile.invoicePrefix.isBlank()) {
                "PUR-"
            } else {
                profile.invoicePrefix
            }
            digitWidth = 0
            candidateNum = if (billType == BillType.SALE) {
                profile.nextInvoiceNumber.coerceAtLeast(1L)
            } else {
                1L
            }
        }

        var suggestion = formatIncrementedInvoiceNumber(basePrefix, candidateNum, digitWidth)
        var guard = 0
        while (suggestion.trim().lowercase(Locale.US) in usedKeys && guard < 10_000) {
            candidateNum++
            suggestion = formatIncrementedInvoiceNumber(basePrefix, candidateNum, digitWidth)
            guard++
        }
        return suggestion
    }

    fun isDuplicateInvoiceNumber(
        candidate: String,
        existingInvoices: List<Invoice>,
        excludeInvoiceId: String = "",
    ): Boolean {
        val normalized = candidate.trim()
        if (normalized.isEmpty()) return false
        return existingInvoices.any { inv ->
            inv.id != excludeInvoiceId &&
                inv.invoiceNumber.trim().equals(normalized, ignoreCase = true)
        }
    }

    // --- DATE RANGE PARSING FOR BILL HISTORY FILTERING ---

    fun parseInvoiceDateMillis(rawDate: String): Long? {
        val trimmed = rawDate.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf("dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "dd-MMM-yyyy", "dd MMM yyyy", "d/M/yyyy", "d-M-yyyy")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(trimmed) ?: continue
                return normalizeToUtcDayStart(parsed.time)
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    fun normalizeToUtcDayStart(epochMillis: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun formatDateMillis(epochMillis: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochMillis))
    }
}
