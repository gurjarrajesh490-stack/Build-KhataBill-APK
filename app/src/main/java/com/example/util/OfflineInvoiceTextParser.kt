package com.example.util

import com.example.model.BillType
import com.example.model.BulkBillDraft
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceSource
import com.example.model.PaymentStatus
import com.example.model.TaxType
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * 100% on-device offline parser for Indian GST bills:
 * - Tally Prime / ERP9 / RedBill XML backups (even when saved with .txt extension like tallybackup.txt)
 * - OCR text extracted from bill photos and multi-page PDFs (e.g. RedBill / Vyapar / Tally PDFs)
 * - Multi-bill plain text / WhatsApp / key-value billing exports
 */
object OfflineInvoiceTextParser {

    private val GSTIN_REGEX = Regex("""\b(\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z])\b""")
    private val VEHICLE_REGEX = Regex("""\b([A-Z]{2}[\s-]?\d{1,2}[\s-]?[A-Z]{1,3}[\s-]?\d{4})\b""")
    private val MOBILE_REGEX = Regex("""(?<!\d)([6-9]\d{9})(?!\d)""")
    private val DATE_DMY_REGEX = Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4})\b""")
    private val DATE_TEXT_REGEX = Regex(
        """\b(\d{1,2})[\s\-/](Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[\s\-/,]+(\d{2,4})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val DATE_YMD_REGEX = Regex("""\b(20\d{2})[/.\-](\d{1,2})[/.\-](\d{1,2})\b""")
    private val UNIT_PATTERN =
        """TONS?|TONNES?|MT|MTS|KG|KGS|QTL|QUINTAL|BAG|BAGS|PCS|PIECES|NOS|NO|BOX|BOXES|MTR|MTRS|LTR|LTRS|CFT|CUM|SET|UNIT|UNITS|PKT|PACK|DRUM|TIN|ROLL|SQFT|SQM"""
    private val QTY_UNIT_REGEX = Regex(
        """(\d+(?:,\d{3})*(?:\.\d+)?)\s*($UNIT_PATTERN)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val NUMBER_TOKEN_REGEX = Regex("""(?:₹|Rs\.?|INR)?\s*(\d{1,3}(?:,\d{2,3})*(?:\.\d{1,3})?|\d+(?:\.\d{1,3})?)""")

    private val GST_STATE_CODE_MAP = mapOf(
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
        "27" to "Maharashtra",
        "29" to "Karnataka",
        "30" to "Goa",
        "32" to "Kerala",
        "33" to "Tamil Nadu",
        "34" to "Puducherry",
        "36" to "Telangana",
        "37" to "Andhra Pradesh",
        "38" to "Ladakh",
    )

    private val MONTH_MAP = mapOf(
        "jan" to "01", "feb" to "02", "mar" to "03", "apr" to "04",
        "may" to "05", "jun" to "06", "jul" to "07", "aug" to "08",
        "sep" to "09", "sept" to "09", "oct" to "10", "nov" to "11", "dec" to "12",
    )

    fun looksLikeTallyXml(rawText: String): Boolean {
        val sample = rawText.take(4000).uppercase(Locale.US)
        return sample.contains("<VOUCHER") ||
            sample.contains("<TALLYMESSAGE") ||
            (sample.contains("<ENVELOPE") && sample.contains("VOUCHER"))
    }

    /**
     * Parses Tally XML backups (Tally Prime / ERP9 / RedBill Export-to-Tally),
     * including files named tallybackup.txt.
     */
    fun parseTallyXml(
        rawText: String,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): List<BulkBillDraft> {
        val voucherRegex = Regex("""<VOUCHER\b[^>]*>.*?</VOUCHER>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val matches = voucherRegex.findAll(rawText).toList()
        if (matches.isEmpty()) return emptyList()

        val drafts = mutableListOf<BulkBillDraft>()
        matches.forEachIndexed { idx, match ->
            val block = match.value
            val vchType = extractXmlTag(block, "VOUCHERTYPENAME")
                .ifBlank { extractXmlAttr(block, "VCHTYPE") }

            // Skip purely accounting vouchers (Receipt/Payment/Contra) unless they contain inventory lines
            val hasInventory = block.contains("INVENTORYENTRIES.LIST", ignoreCase = true)
            val isSale = vchType.contains("sale", ignoreCase = true) || vchType.contains("tax invoice", ignoreCase = true)
            val isPurchase = vchType.contains("purch", ignoreCase = true) || vchType.contains("buy", ignoreCase = true)
            if (!hasInventory && !isSale && !isPurchase) {
                val lowerType = vchType.lowercase(Locale.US)
                if (lowerType.contains("receipt") || lowerType.contains("payment") || lowerType.contains("contra") || lowerType.contains("journal")) {
                    return@forEachIndexed
                }
            }

            val billType = when {
                isPurchase -> BillType.PURCHASE
                isSale -> BillType.SALE
                else -> defaultBillType
            }

            val invoiceNo = extractXmlTag(block, "VOUCHERNUMBER")
                .ifBlank { extractXmlTag(block, "REFERENCE") }
                .ifBlank { "TALLY-${idx + 1}" }

            val rawDate = extractXmlTag(block, "DATE")
            val formattedDate = formatTallyDate(rawDate).ifBlank { IndianGstCalculator.todayFormatted() }

            val buyerName = extractXmlTag(block, "PARTYLEDGERNAME")
                .ifBlank { extractXmlTag(block, "PARTYNAME") }
                .ifBlank { extractXmlTag(block, "BASICBUYERNAME") }
                .ifBlank { "Tally Party ${idx + 1}" }

            val buyerGstin = extractXmlTag(block, "PARTYGSTIN")
                .ifBlank { extractXmlTag(block, "CONSIGNEEGSTIN") }
                .uppercase(Locale.US)

            val buyerState = extractXmlTag(block, "PLACEOFSUPPLY")
                .ifBlank { extractXmlTag(block, "STATENAME") }
                .ifBlank { extractXmlTag(block, "CONSIGNEESTATENAME") }
                .ifBlank { stateFromGstin(buyerGstin) }
                .ifBlank { sellerState }

            val addressLines = extractAllXmlTags(block, "ADDRESS").filter { it.isNotBlank() }
            val buyerAddress = addressLines.joinToString(", ")

            val vehicleNo = extractXmlTag(block, "BASICSHIPVESSELNO")
                .ifBlank { extractXmlTag(block, "VEHICLENO") }
                .uppercase(Locale.US)
            val ewayBill = extractXmlTag(block, "EWAYBILLNO")
                .ifBlank { extractXmlTag(block, "BILLNO") }
            val deliveryNote = extractXmlTag(block, "BASICSHIPDOCUMENTNO")
            val paymentMode = extractXmlTag(block, "BASICDUEDATEOFPYMT")
            val consigneeName = extractXmlTag(block, "CONSIGNEEMAILINGNAME")
                .ifBlank { extractXmlTag(block, "BASICBUYERNAME") }
                .takeIf { !it.equals(buyerName, ignoreCase = true) }
                .orEmpty()
            val destination = extractXmlTag(block, "BASICFINALDESTINATION")
            val dispatchedThrough = extractXmlTag(block, "BASICSHIPPEDBY")

            // Detect tax amounts & type from ledger entries
            var igstLedgerAmt = 0.0
            var cgstLedgerAmt = 0.0
            var sgstLedgerAmt = 0.0
            var detectedLedgerGstRate = 0.0
            var partyLedgerTotal = 0.0

            val ledgerRegex = Regex(
                """<(?:ALL)?LEDGERENTRIES\.LIST\b[^>]*>.*?</(?:ALL)?LEDGERENTRIES\.LIST>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
            ledgerRegex.findAll(block).forEach { ledgerMatch ->
                val lBlock = ledgerMatch.value
                val ledgerName = extractXmlTag(lBlock, "LEDGERNAME")
                val amount = abs(parseNum(extractXmlTag(lBlock, "AMOUNT")))
                val upper = ledgerName.uppercase(Locale.US)
                when {
                    upper.contains("IGST") -> {
                        igstLedgerAmt += amount
                        extractGstPercentFromText(ledgerName)?.let { detectedLedgerGstRate = it }
                    }
                    upper.contains("CGST") -> {
                        cgstLedgerAmt += amount
                        extractGstPercentFromText(ledgerName)?.let {
                            detectedLedgerGstRate = if (it <= 14.0) it * 2.0 else it
                        }
                    }
                    upper.contains("SGST") || upper.contains("UTGST") -> {
                        sgstLedgerAmt += amount
                    }
                    ledgerName.equals(buyerName, ignoreCase = true) -> {
                        if (amount > partyLedgerTotal) partyLedgerTotal = amount
                    }
                }
            }

            // Parse inventory line items
            val items = mutableListOf<InvoiceLineItem>()
            val invRegex = Regex(
                """<(?:ALL)?INVENTORYENTRIES\.LIST\b[^>]*>.*?</(?:ALL)?INVENTORYENTRIES\.LIST>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
            invRegex.findAll(block).forEach { invMatch ->
                val iBlock = invMatch.value
                val stockName = extractXmlTag(iBlock, "STOCKITEMNAME").ifBlank { "Goods / Material" }
                val rawQty = extractXmlTag(iBlock, "BILLEDQTY").ifBlank { extractXmlTag(iBlock, "ACTUALQTY") }
                val (qty, unitFromQty) = parseQtyAndUnit(rawQty)
                val rawRate = extractXmlTag(iBlock, "RATE")
                val rateParsed = parseRateFromTally(rawRate)
                val amount = abs(parseNum(extractXmlTag(iBlock, "AMOUNT")))
                val unitFromRate = rawRate.substringAfter("/", "").trim().uppercase(Locale.US)
                val unit = unitFromQty.ifBlank { unitFromRate }.ifBlank { "PCS" }.take(20)
                val finalQty = if (qty > 0.0) qty else 1.0
                val finalRate = if (rateParsed > 0.0) rateParsed else if (amount > 0.0) amount / finalQty else 0.0
                val hsn = extractXmlTag(iBlock, "GSTHSNCODE")
                    .ifBlank { extractXmlTag(iBlock, "HSNCODE") }
                    .ifBlank { extractXmlTag(iBlock, "GSTHSNNAME") }
                val itemGst = parseNum(extractXmlTag(iBlock, "GSTRATE"))
                    .let { if (it > 0.0) it else detectedLedgerGstRate }

                items.add(
                    InvoiceLineItem(
                        description = stockName.take(150),
                        hsnSac = hsn.take(20),
                        quantity = finalQty,
                        rate = finalRate,
                        unit = unit,
                        gstRate = itemGst.coerceIn(0.0, 100.0),
                    ),
                )
            }

            val totalTaxAmt = igstLedgerAmt + cgstLedgerAmt + sgstLedgerAmt
            if (items.isEmpty()) {
                val taxableFallback = (partyLedgerTotal - totalTaxAmt).coerceAtLeast(0.0)
                val inferredRate = if (taxableFallback > 0.0 && totalTaxAmt > 0.0) {
                    snapCommonGstRate((totalTaxAmt / taxableFallback) * 100.0)
                } else {
                    detectedLedgerGstRate
                }
                if (taxableFallback > 0.0 || partyLedgerTotal > 0.0) {
                    items.add(
                        InvoiceLineItem(
                            description = vchType.ifBlank { "Goods / Material" },
                            quantity = 1.0,
                            rate = if (taxableFallback > 0.0) taxableFallback else partyLedgerTotal,
                            unit = "PCS",
                            gstRate = inferredRate,
                        ),
                    )
                } else {
                    return@forEachIndexed
                }
            } else if (totalTaxAmt > 0.0 && items.all { it.gstRate == 0.0 }) {
                val taxableSum = items.sumOf { it.quantity * it.rate }
                if (taxableSum > 0.0) {
                    val inferred = snapCommonGstRate((totalTaxAmt / taxableSum) * 100.0)
                    for (k in items.indices) {
                        items[k] = items[k].copy(gstRate = inferred)
                    }
                }
            }

            val taxType = when {
                igstLedgerAmt > 0.0 -> TaxType.IGST
                cgstLedgerAmt > 0.0 || sgstLedgerAmt > 0.0 -> TaxType.CGST_SGST
                items.all { it.gstRate == 0.0 } -> TaxType.EXEMPT
                else -> IndianGstCalculator.detectTaxType(sellerState, buyerState)
            }

            val invoice = IndianGstCalculator.recalculateInvoice(
                Invoice(
                    invoiceNumber = invoiceNo.take(50),
                    invoiceDate = formattedDate.take(30),
                    billType = billType.name,
                    paymentStatus = PaymentStatus.UNPAID.name,
                    paymentMode = paymentMode.take(80),
                    source = InvoiceSource.BULK_CSV.name,
                    ewayBillNumber = ewayBill.take(50),
                    deliveryNote = deliveryNote.take(100),
                    vehicleNumber = vehicleNo.take(40),
                    buyerName = buyerName.take(150),
                    buyerAddress = buyerAddress.take(400),
                    buyerGstin = buyerGstin.take(25),
                    buyerState = buyerState.take(100),
                    consigneeName = consigneeName.take(150),
                    dispatchedThrough = dispatchedThrough.take(100),
                    destination = destination.take(150),
                    taxType = taxType.name,
                    items = items.take(50),
                ),
            )
            drafts.add(
                BulkBillDraft(
                    localId = UUID.randomUUID().toString(),
                    fileName = fileName,
                    sourceFormat = "TALLY_XML",
                    invoice = invoice,
                ),
            )
        }
        return drafts
    }

    /**
     * Parses unstructured bill text (OCR output from a PDF page or photo, RedBill/Tally text dump,
     * or WhatsApp pasted bills). Automatically splits multi-bill text into separate invoices.
     */
    fun parseUnstructuredText(
        rawText: String,
        fileName: String,
        sourceFormat: String,
        sellerState: String,
        defaultBillType: BillType,
        pageIndex: Int? = null,
    ): List<BulkBillDraft> {
        val cleaned = rawText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (cleaned.length < 15) return emptyList()

        val sections = if (pageIndex != null) {
            // Single PDF page or single photo -> treat as one bill section unless clearly multiple TAX INVOICE headers exist
            splitMultiBillSections(cleaned)
        } else {
            splitMultiBillSections(cleaned)
        }

        val drafts = mutableListOf<BulkBillDraft>()
        sections.forEachIndexed { idx, section ->
            val seqNumber = pageIndex ?: (idx + 1)
            val parsed = parseSingleBillSection(
                text = section,
                fileName = fileName,
                sourceFormat = sourceFormat,
                sellerState = sellerState,
                defaultBillType = defaultBillType,
                fallbackIndex = seqNumber,
                pageIndex = pageIndex,
            )
            if (parsed != null) drafts.add(parsed)
        }
        return drafts
    }

    private fun splitMultiBillSections(text: String): List<String> {
        val lines = text.lines()
        val splitIndices = mutableListOf<Int>()

        lines.forEachIndexed { index, rawLine ->
            val trimmed = rawLine.trim()
            val upper = trimmed.uppercase(Locale.US)
            val isHardBoundary =
                upper == "TAX INVOICE" ||
                    upper == "RETAIL INVOICE" ||
                    upper == "BILL OF SUPPLY" ||
                    upper == "PURCHASE INVOICE" ||
                    upper == "CREDIT NOTE" ||
                    upper.startsWith("TAX INVOICE ") ||
                    Regex("""^[-=_*]{8,}$""").matches(trimmed) ||
                    (index > 0 && Regex("""^(?:INVOICE|BILL|VOUCHER)\s*(?:NO\.?|NUMBER|#)\s*[:\-]""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed))

            if (isHardBoundary) {
                val last = splitIndices.lastOrNull()
                // Require at least 4 lines between invoice starts so repeated labels inside one invoice don't over-split
                if (last == null || index - last >= 5) {
                    splitIndices.add(index)
                }
            }
        }

        if (splitIndices.size <= 1) return listOf(text)

        val sections = mutableListOf<String>()
        for (i in splitIndices.indices) {
            val start = splitIndices[i]
            val end = if (i + 1 < splitIndices.size) splitIndices[i + 1] else lines.size
            val chunk = lines.subList(start, end).joinToString("\n").trim()
            if (chunk.length >= 25) sections.add(chunk)
        }
        return if (sections.isEmpty()) listOf(text) else sections
    }

    private fun parseSingleBillSection(
        text: String,
        fileName: String,
        sourceFormat: String,
        sellerState: String,
        defaultBillType: BillType,
        fallbackIndex: Int,
        pageIndex: Int? = null,
    ): BulkBillDraft? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val upperAll = text.uppercase(Locale.US)

        // 1. Invoice / Bill Number
        val invoiceNo = extractInvoiceNumber(lines)
            ?: "BILL-$fallbackIndex"

        // 2. Date
        val invoiceDate = extractDate(lines) ?: IndianGstCalculator.todayFormatted()

        // 3. Bill Type
        val billType = when {
            upperAll.contains("PURCHASE INVOICE") || upperAll.contains("PURCHASE BILL") || upperAll.contains("PURCHASE VOUCHER") -> BillType.PURCHASE
            upperAll.contains("TAX INVOICE") || upperAll.contains("SALE INVOICE") || upperAll.contains("SALES INVOICE") -> BillType.SALE
            else -> defaultBillType
        }

        // 4. GSTINs (if 2+ distinct GSTINs appear, first is typically seller and second is buyer)
        val gstins = GSTIN_REGEX.findAll(upperAll).map { it.groupValues[1] }.distinct().toList()
        val buyerGstin = extractLabeledGstin(lines)
            ?: if (gstins.size >= 2) gstins[1] else gstins.firstOrNull().orEmpty()

        // 5. Buyer Name & Address
        val (buyerName, buyerAddress) = extractBuyerNameAndAddress(lines, fallbackIndex)

        // 6. Buyer State
        val buyerState = extractLabeledState(lines)
            ?: stateFromGstin(buyerGstin).takeIf { it.isNotBlank() }
            ?: sellerState

        // 7. Vehicle No, E-Way Bill, Mobile, Payment Mode
        val vehicleNo = extractVehicleNumber(lines, upperAll)
        val ewayBill = extractEwayBill(lines)
        val buyerMobile = extractBuyerMobile(lines)
        val paymentMode = extractLabeledValue(
            lines,
            listOf("mode/terms of payment", "payment mode", "mode of payment", "terms of payment", "payment terms"),
        )

        // 8. Tax type & GST %
        val hasIgst = upperAll.contains("IGST")
        val hasCgstSgst = upperAll.contains("CGST") || upperAll.contains("SGST") || upperAll.contains("UTGST")
        val detectedGstRate = detectOverallGstRate(lines)

        // 9. Extract line items
        val extractedItems = extractLineItems(lines, detectedGstRate)

        // 10. Detect summary totals (Taxable Value, Tax Amount, Grand Total)
        val summaryGrandTotal = extractSummaryAmount(
            lines,
            listOf("grand total", "invoice total", "net payable", "net amount", "bill amount", "total amount", "payable amount", "total"),
        )
        val summaryTaxable = extractSummaryAmount(
            lines,
            listOf("taxable value", "taxable amount", "sub total", "subtotal", "assessable value"),
        )
        val summaryTax = extractSummaryAmount(
            lines,
            listOf("total tax", "igst", "gst amount", "tax amount"),
        )

        val finalItems = mutableListOf<InvoiceLineItem>()
        if (extractedItems.isNotEmpty()) {
            finalItems.addAll(extractedItems)
        } else {
            val inferredGst = when {
                detectedGstRate > 0.0 -> detectedGstRate
                summaryTaxable > 0.0 && summaryTax > 0.0 -> snapCommonGstRate((summaryTax / summaryTaxable) * 100.0)
                summaryTaxable > 0.0 && summaryGrandTotal > summaryTaxable ->
                    snapCommonGstRate(((summaryGrandTotal - summaryTaxable) / summaryTaxable) * 100.0)
                else -> 0.0
            }
            val baseAmount = when {
                summaryTaxable > 0.0 -> summaryTaxable
                summaryGrandTotal > 0.0 && inferredGst > 0.0 ->
                    IndianGstCalculator.round2(summaryGrandTotal / (1.0 + inferredGst / 100.0))
                summaryGrandTotal > 0.0 -> summaryGrandTotal
                else -> 0.0
            }

            // Skip completely empty non-invoice cover/summary pages that have no invoice number, no GSTIN, and no amount
            if (baseAmount <= 0.0 && buyerGstin.isBlank() && invoiceNo == "BILL-$fallbackIndex") {
                return null
            }

            val fallbackDesc = extractFirstGoodsHint(lines) ?: "Goods / Material"
            val fallbackHsn = extractFirstHsn(lines)
            val fallbackQtyUnit = extractFirstQtyUnit(lines)
            val qty = fallbackQtyUnit?.first?.takeIf { it > 0.0 } ?: 1.0
            val unit = fallbackQtyUnit?.second ?: "PCS"
            val rate = if (baseAmount > 0.0 && qty > 0.0) IndianGstCalculator.round2(baseAmount / qty) else 0.0

            finalItems.add(
                InvoiceLineItem(
                    description = fallbackDesc.take(150),
                    hsnSac = fallbackHsn.take(20),
                    quantity = qty,
                    rate = rate,
                    unit = unit.take(20),
                    gstRate = inferredGst,
                ),
            )
        }

        val effectiveTaxType = when {
            hasIgst && !hasCgstSgst -> TaxType.IGST
            hasCgstSgst && !hasIgst -> TaxType.CGST_SGST
            finalItems.all { it.gstRate == 0.0 } -> TaxType.EXEMPT
            else -> IndianGstCalculator.detectTaxType(sellerState, buyerState)
        }

        val invoice = IndianGstCalculator.recalculateInvoice(
            Invoice(
                invoiceNumber = invoiceNo.take(50),
                invoiceDate = invoiceDate.take(30),
                billType = billType.name,
                paymentStatus = if (upperAll.contains("PAID") && !upperAll.contains("UNPAID")) {
                    PaymentStatus.PAID.name
                } else {
                    PaymentStatus.UNPAID.name
                },
                paymentMode = paymentMode.take(80),
                source = InvoiceSource.BULK_AI.name,
                ewayBillNumber = ewayBill.take(50),
                vehicleNumber = vehicleNo.take(40),
                buyerName = buyerName.take(150),
                buyerAddress = buyerAddress.take(400),
                buyerGstin = buyerGstin.take(25),
                buyerState = buyerState.take(100),
                buyerMobile = buyerMobile.take(30),
                taxType = effectiveTaxType.name,
                items = finalItems.take(50),
            ),
        )

        return BulkBillDraft(
            localId = UUID.randomUUID().toString(),
            fileName = if (pageIndex != null) "$fileName (Pg $pageIndex)" else fileName,
            sourceFormat = sourceFormat,
            invoice = invoice,
        )
    }

    private fun extractInvoiceNumber(lines: List<String>): String? {
        val labelRegex = Regex(
            """(?:invoice\s*no\.?|inv\.?\s*no\.?|bill\s*no\.?|voucher\s*no\.?|invoice\s*number|bill\s*number|receipt\s*no\.?)\s*[:#\-]?\s*([A-Za-z0-9][A-Za-z0-9/\-_]{0,30})""",
            RegexOption.IGNORE_CASE,
        )
        for (i in lines.indices) {
            val line = lines[i]
            val match = labelRegex.find(line)
            if (match != null) {
                val candidate = match.groupValues[1].trim()
                if (candidate.isNotBlank() && !candidate.equals("dated", ignoreCase = true) && !candidate.equals("date", ignoreCase = true)) {
                    return candidate
                }
            }
            // Sometimes OCR puts "Invoice No." on one line and the number on the very next line
            if (Regex("""^(?:invoice|inv\.?|bill|voucher)\s*(?:no\.?|number)\s*[:#\-]?$""", RegexOption.IGNORE_CASE).matches(line) &&
                i + 1 < lines.size
            ) {
                val next = lines[i + 1].trim().split(Regex("""\s+""")).firstOrNull().orEmpty()
                if (Regex("""^[A-Za-z0-9][A-Za-z0-9/\-_]{0,25}$""").matches(next) &&
                    !next.equals("dated", ignoreCase = true)
                ) {
                    return next
                }
            }
        }
        return null
    }

    private fun extractDate(lines: List<String>): String? {
        // Prioritize lines that contain "Date" / "Dated"
        val prioritized = lines.filter { it.contains("date", ignoreCase = true) } + lines
        for (line in prioritized) {
            DATE_DMY_REGEX.find(line)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return@let
                val mo = m.groupValues[2].toIntOrNull() ?: return@let
                val yRaw = m.groupValues[3]
                val y = if (yRaw.length == 2) "20$yRaw" else yRaw
                if (d in 1..31 && mo in 1..12) {
                    return String.format(Locale.US, "%02d/%02d/%s", d, mo, y)
                }
            }
            DATE_TEXT_REGEX.find(line)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return@let
                val monKey = m.groupValues[2].lowercase(Locale.US).take(3)
                val mo = MONTH_MAP[monKey] ?: return@let
                val yRaw = m.groupValues[3]
                val y = if (yRaw.length == 2) "20$yRaw" else yRaw
                if (d in 1..31) {
                    return String.format(Locale.US, "%02d/%s/%s", d, mo, y)
                }
            }
            DATE_YMD_REGEX.find(line)?.let { m ->
                val y = m.groupValues[1]
                val mo = m.groupValues[2].toIntOrNull() ?: return@let
                val d = m.groupValues[3].toIntOrNull() ?: return@let
                if (d in 1..31 && mo in 1..12) {
                    return String.format(Locale.US, "%02d/%02d/%s", d, mo, y)
                }
            }
        }
        return null
    }

    private fun extractLabeledGstin(lines: List<String>): String? {
        var inBuyerBlock = false
        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            if (lower.contains("buyer") || lower.contains("bill to") || lower.contains("billed to") || lower.contains("party name") || lower.contains("customer")) {
                inBuyerBlock = true
            }
            if (inBuyerBlock) {
                val found = GSTIN_REGEX.find(line.uppercase(Locale.US))?.groupValues?.get(1)
                if (found != null) return found
            }
            if (lower.contains("description of goods") || lower.contains("particulars") || lower.contains("hsn/sac")) {
                break
            }
        }
        return null
    }

    private fun extractBuyerNameAndAddress(lines: List<String>, fallbackIndex: Int): Pair<String, String> {
        val buyerTriggers = listOf(
            "buyer (bill to)",
            "buyer(bill to)",
            "bill to",
            "billed to",
            "buyer name",
            "party name",
            "customer name",
            "customer",
            "buyer",
            "party",
            "m/s",
        )
        for (i in lines.indices) {
            val line = lines[i]
            val lower = line.lowercase(Locale.US)
            val trigger = buyerTriggers.firstOrNull { t ->
                lower.startsWith(t) || lower.contains("$t:") || lower.contains("$t ")
            } ?: continue

            val afterColon = line.substringAfter(":", "").trim()
            val afterTrigger = if (afterColon.isNotBlank()) {
                afterColon
            } else {
                val idx = lower.indexOf(trigger)
                line.substring(idx + trigger.length).trimStart(':', '-', ' ', '.', ')').trim()
            }

            // Strip trailing unrelated columns (like "Invoice No..." on the same horizontal OCR row)
            val cleanedInline = stripRightSideInvoiceLabels(afterTrigger)
            var name = cleanedInline
            val addrParts = mutableListOf<String>()

            var cursor = i + 1
            while (cursor < lines.size && cursor <= i + 4) {
                val nextLine = stripRightSideInvoiceLabels(lines[cursor])
                val nextLower = nextLine.lowercase(Locale.US)
                if (nextLine.isBlank() ||
                    nextLower.startsWith("gstin") ||
                    nextLower.startsWith("state") ||
                    nextLower.startsWith("sl") ||
                    nextLower.startsWith("description") ||
                    nextLower.startsWith("consignee") ||
                    nextLower.startsWith("item")
                ) {
                    break
                }
                if (name.isBlank()) {
                    name = nextLine
                } else {
                    addrParts.add(nextLine)
                }
                cursor++
            }
            if (name.isNotBlank() && name.length >= 2) {
                return name to addrParts.joinToString(", ")
            }
        }
        return "Imported Party $fallbackIndex" to ""
    }

    private fun stripRightSideInvoiceLabels(text: String): String {
        val cutMarkers = listOf(
            "invoice no", "dated", "delivery note", "mode/terms", "buyer's order",
            "dispatch doc", "dispatched through", "terms of delivery", "eway bill", "e-way",
        )
        val lower = text.lowercase(Locale.US)
        var end = text.length
        for (marker in cutMarkers) {
            val pos = lower.indexOf(marker)
            if (pos in 2 until end) end = pos
        }
        return text.substring(0, end).trim(' ', '|', '-', ':')
    }

    private fun extractLabeledState(lines: List<String>): String? {
        val stateLines = lines.filter {
            it.contains("state", ignoreCase = true) || it.contains("place of supply", ignoreCase = true)
        }
        // Prefer the last matching state line (buyer state comes after seller state on standard invoices)
        for (line in stateLines.reversed()) {
            for (state in IndianGstCalculator.INDIAN_STATES) {
                if (line.contains(state, ignoreCase = true)) return state
            }
        }
        return null
    }

    private fun extractVehicleNumber(lines: List<String>, upperAll: String): String {
        val vehicleLines = lines.filter {
            it.contains("vehicle", ignoreCase = true) ||
                it.contains("truck", ignoreCase = true) ||
                it.contains("lorry", ignoreCase = true) ||
                it.contains("motor", ignoreCase = true)
        }
        for (l in vehicleLines) {
            VEHICLE_REGEX.find(l.uppercase(Locale.US))?.let {
                return it.groupValues[1].replace(" ", "").replace("-", "")
            }
        }
        return VEHICLE_REGEX.find(upperAll)?.groupValues?.get(1)?.replace(" ", "")?.replace("-", "").orEmpty()
    }

    private fun extractEwayBill(lines: List<String>): String {
        for (l in lines) {
            if (l.contains("e-way", ignoreCase = true) || l.contains("eway", ignoreCase = true)) {
                Regex("""\b(\d{12})\b""").find(l)?.let { return it.groupValues[1] }
            }
        }
        return ""
    }

    private fun extractBuyerMobile(lines: List<String>): String {
        val phoneLines = lines.filter {
            it.contains("mob", ignoreCase = true) || it.contains("phone", ignoreCase = true) || it.contains("contact", ignoreCase = true)
        }
        for (l in phoneLines.reversed()) {
            MOBILE_REGEX.find(l)?.let { return it.groupValues[1] }
        }
        return ""
    }

    private fun extractLabeledValue(lines: List<String>, labels: List<String>): String {
        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            for (label in labels) {
                val idx = lower.indexOf(label)
                if (idx >= 0) {
                    val tail = line.substring(idx + label.length).trimStart(':', '-', ' ')
                    if (tail.isNotBlank()) return tail.take(80)
                }
            }
        }
        return ""
    }

    private fun detectOverallGstRate(lines: List<String>): Double {
        var igstRate = 0.0
        var cgstRate = 0.0
        var sgstRate = 0.0
        var genericGstRate = 0.0

        for (line in lines) {
            val upper = line.uppercase(Locale.US)
            val pct = extractGstPercentFromText(line) ?: continue
            when {
                upper.contains("IGST") -> igstRate = maxOf(igstRate, pct)
                upper.contains("CGST") -> cgstRate = maxOf(cgstRate, pct)
                upper.contains("SGST") || upper.contains("UTGST") -> sgstRate = maxOf(sgstRate, pct)
                upper.contains("GST") || upper.contains("TAX") -> genericGstRate = maxOf(genericGstRate, pct)
            }
        }
        return when {
            igstRate > 0.0 -> igstRate
            cgstRate > 0.0 && sgstRate > 0.0 -> cgstRate + sgstRate
            cgstRate > 0.0 -> cgstRate * 2.0
            sgstRate > 0.0 -> sgstRate * 2.0
            genericGstRate > 0.0 -> genericGstRate
            else -> 0.0
        }
    }

    private fun extractGstPercentFromText(text: String): Double? {
        val match = Regex("""(\d{1,2}(?:\.\d{1,2})?)\s*%""").find(text) ?: return null
        val v = match.groupValues[1].toDoubleOrNull() ?: return null
        return if (v in 0.0..40.0) v else null
    }

    private fun extractLineItems(lines: List<String>, defaultGstRate: Double): List<InvoiceLineItem> {
        val items = mutableListOf<InvoiceLineItem>()
        val skipKeywords = listOf(
            "subtotal", "sub total", "grand total", "total amount", "round off", "rounding",
            "igst", "cgst", "sgst", "utgst", "taxable value", "amount chargeable", "declaration",
            "bank details", "a/c no", "ifsc", "authorised signatory", "receiver", "description of goods",
            "hsn/sac", "sl no", "sr no", "s.no",
        )

        for (line in lines) {
            val lower = line.lowercase(Locale.US)
            if (skipKeywords.any { lower.contains(it) }) continue

            val qtyMatch = QTY_UNIT_REGEX.find(line) ?: continue
            val qty = parseNum(qtyMatch.groupValues[1])
            if (qty <= 0.0) continue
            val unit = normalizeUnit(qtyMatch.groupValues[2])

            // Description is generally the text before HSN or before Qty
            val beforeQty = line.substring(0, qtyMatch.range.first).trim()
            val afterQty = line.substring(qtyMatch.range.last + 1).trim()

            // Extract optional 4-8 digit HSN code before qty
            val hsnMatch = Regex("""\b(\d{4,8})\b""").findAll(beforeQty).lastOrNull()
            val hsn = hsnMatch?.groupValues?.get(1).orEmpty()

            var desc = beforeQty
            if (hsnMatch != null) {
                desc = desc.removeRange(hsnMatch.range).trim()
            }
            // Strip leading row index like "1.", "1)", "01 "
            desc = desc.replace(Regex("""^\d{1,2}\s*[.):\-]?\s+"""), "").trim()
            if (desc.length < 2) continue

            // Extract numeric values after quantity (typically Rate and/or Amount)
            val afterNumbers = NUMBER_TOKEN_REGEX.findAll(afterQty)
                .map { parseNum(it.groupValues[1]) }
                .filter { it > 0.0 }
                .toList()

            val gstInLine = extractGstPercentFromText(line) ?: defaultGstRate

            val rate = when {
                afterNumbers.size >= 2 -> {
                    // Check if first * qty ~= last (rate & amount pair)
                    val first = afterNumbers.first()
                    val last = afterNumbers.last()
                    if (abs(first * qty - last) <= maxOf(5.0, last * 0.05)) {
                        first
                    } else if (abs(afterNumbers[0] * qty - afterNumbers[1]) <= maxOf(5.0, afterNumbers[1] * 0.05)) {
                        afterNumbers[0]
                    } else {
                        first
                    }
                }
                afterNumbers.size == 1 -> {
                    val onlyVal = afterNumbers.first()
                    // Heuristic: if qty > 1 and onlyVal looks like line total vs unit rate, keep as unit rate if reasonable
                    onlyVal
                }
                else -> 0.0
            }

            if (rate > 0.0) {
                items.add(
                    InvoiceLineItem(
                        description = desc.take(150),
                        hsnSac = hsn.take(20),
                        quantity = qty,
                        rate = rate,
                        unit = unit,
                        gstRate = gstInLine.coerceIn(0.0, 100.0),
                    ),
                )
            }
        }
        return items
    }

    private fun extractSummaryAmount(lines: List<String>, labels: List<String>): Double {
        for (label in labels) {
            for (line in lines.reversed()) {
                val lower = line.lowercase(Locale.US)
                if (!lower.contains(label)) continue
                // Avoid matching "Total Qty" or "Total Items"
                if (label == "total" && (lower.contains("qty") || lower.contains("weight") || lower.contains("quantity"))) {
                    continue
                }
                val nums = NUMBER_TOKEN_REGEX.findAll(line)
                    .map { parseNum(it.groupValues[1]) }
                    .filter { it >= 1.0 }
                    .toList()
                val candidate = nums.lastOrNull()
                if (candidate != null && candidate > 0.0) return candidate
            }
        }
        return 0.0
    }

    private fun extractFirstGoodsHint(lines: List<String>): String? {
        val headerIdx = lines.indexOfFirst { l ->
            val low = l.lowercase(Locale.US)
            low.contains("description of goods") || low.contains("particulars") || low.contains("item name")
        }
        if (headerIdx >= 0 && headerIdx + 1 < lines.size) {
            val candidate = lines[headerIdx + 1]
                .replace(Regex("""^\d{1,2}\s*[.):\-]?\s+"""), "")
                .replace(Regex("""\b\d+(?:[.,]\d+)+\b.*$"""), "")
                .trim()
            if (candidate.length in 3..80) return candidate
        }
        return null
    }

    private fun extractFirstHsn(lines: List<String>): String {
        for (line in lines) {
            if (line.contains("hsn", ignoreCase = true) || line.contains("sac", ignoreCase = true)) {
                Regex("""\b(\d{4,8})\b""").find(line)?.let { return it.groupValues[1] }
            }
        }
        return ""
    }

    private fun extractFirstQtyUnit(lines: List<String>): Pair<Double, String>? {
        for (line in lines) {
            val m = QTY_UNIT_REGEX.find(line) ?: continue
            val q = parseNum(m.groupValues[1])
            if (q > 0.0) return q to normalizeUnit(m.groupValues[2])
        }
        return null
    }

    private fun stateFromGstin(gstin: String): String {
        if (gstin.length < 2) return ""
        return GST_STATE_CODE_MAP[gstin.take(2)].orEmpty()
    }

    private fun normalizeUnit(raw: String): String {
        return when (raw.trim().uppercase(Locale.US)) {
            "TONS", "TONNE", "TONNES", "MT", "MTS" -> "TON"
            "KGS" -> "KG"
            "PIECES" -> "PCS"
            "NO" -> "NOS"
            "BAGS" -> "BAG"
            "BOXES" -> "BOX"
            "MTRS" -> "MTR"
            "LTRS" -> "LTR"
            "QUINTAL" -> "QTL"
            "UNITS" -> "PCS"
            else -> raw.trim().uppercase(Locale.US)
        }
    }

    private fun parseQtyAndUnit(raw: String): Pair<Double, String> {
        val m = QTY_UNIT_REGEX.find(raw)
        if (m != null) {
            return parseNum(m.groupValues[1]) to normalizeUnit(m.groupValues[2])
        }
        val num = NUMBER_TOKEN_REGEX.find(raw)?.groupValues?.get(1)?.let { parseNum(it) } ?: 0.0
        val unitToken = raw.replace(Regex("""[\d.,\-+/]"""), " ").trim().split(Regex("""\s+""")).firstOrNull().orEmpty()
        return num to (if (unitToken.length in 1..10) normalizeUnit(unitToken) else "")
    }

    private fun parseRateFromTally(raw: String): Double {
        val beforeSlash = raw.substringBefore("/").trim()
        return abs(parseNum(beforeSlash))
    }

    private fun formatTallyDate(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.length == 8) {
            val y = digits.substring(0, 4)
            val m = digits.substring(4, 6)
            val d = digits.substring(6, 8)
            return "$d/$m/$y"
        }
        return raw.trim()
    }

    private fun snapCommonGstRate(raw: Double): Double {
        val slabs = listOf(0.0, 3.0, 5.0, 12.0, 18.0, 28.0)
        val nearest = slabs.minByOrNull { abs(it - raw) } ?: raw
        return if (abs(nearest - raw) <= 1.2) nearest else IndianGstCalculator.round2(raw.coerceIn(0.0, 100.0))
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val regex = Regex("""<$tag\b[^>]*>(.*?)</$tag>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val raw = regex.find(xml)?.groupValues?.get(1) ?: return ""
        return decodeXmlEntities(raw).trim()
    }

    private fun extractAllXmlTags(xml: String, tag: String): List<String> {
        val regex = Regex("""<$tag\b[^>]*>(.*?)</$tag>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        return regex.findAll(xml).map { decodeXmlEntities(it.groupValues[1]).trim() }.toList()
    }

    private fun extractXmlAttr(xml: String, attr: String): String {
        val regex = Regex("""$attr\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        return decodeXmlEntities(regex.find(xml)?.groupValues?.get(1).orEmpty()).trim()
    }

    private fun decodeXmlEntities(text: String): String =
        text.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace(Regex("""&#\d+;"""), "")

    private fun parseNum(raw: String): Double {
        val cleaned = raw.replace("₹", "").replace(",", "").replace(" ", "").trim()
        return cleaned.toDoubleOrNull() ?: 0.0
    }
}
