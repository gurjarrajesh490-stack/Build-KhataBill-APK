package com.example.util

import com.example.model.HsnTaxSummary
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.TaxType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

    val COMMON_UNITS = listOf("TON", "KG", "QTL", "BAG", "PCS", "CFT", "CUM", "LTR", "MTR", "BOX", "NOS")
    val COMMON_GST_RATES = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    fun todayFormatted(): String =
        SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date())

    fun round2(value: Double): Double =
        (value * 100.0).roundToLong() / 100.0

    fun round3(value: Double): Double =
        (value * 1000.0).roundToLong() / 1000.0

    fun detectTaxType(sellerState: String, buyerState: String): TaxType {
        val s = sellerState.trim().lowercase(Locale.US)
        val b = buyerState.trim().lowercase(Locale.US)
        if (s.isBlank() || b.isBlank()) return TaxType.IGST
        return if (s == b) TaxType.CGST_SGST else TaxType.IGST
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
}
