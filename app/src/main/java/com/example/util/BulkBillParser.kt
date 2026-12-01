package com.example.util

import com.example.model.BillType
import com.example.model.BulkBillDraft
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceSource
import com.example.model.PaymentStatus
import com.example.model.TaxType
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Multi-format deterministic parser for bulk old bill uploads (CSV, TSV, JSON, Vyapar/Tally exports).
 * Supports flexible column header aliases and groups multi-line invoices by Invoice Number.
 */
object BulkBillParser {

    fun sampleCsvTemplate(): String = buildString {
        appendLine(
            "Invoice No,Date,Bill Type,Buyer Name,Buyer Address,Buyer City PIN,Buyer GSTIN,Buyer State,Buyer Mobile,Consignee Name,Consignee State,Vehicle Number,Eway Bill Number,Payment Mode,Payment Status,Description of Goods,HSN/SAC,Qty,Unit,Rate,GST %"
        )
        appendLine(
            "1534,01/10/2026,SALE,Rajeev Prakash Singh,\"00, HISAMPUR, LINE BAZAR JAUNPUR\",\"JAUNPUR, UTTAR PRADESH - 222002\",09CKOPS7953J1Z3,Uttar Pradesh,9198326800,\"Technocraft Ventures Limited, Kotputli\",Rajasthan,RJ32GD0192,,Credit,UNPAID,20mm Grit,251710,43.995,TON,730.00,5"
        )
        appendLine(
            "1535,02/10/2026,SALE,Sharma Infra Projects,\"Plot 14, Industrial Area\",\"Jaipur, Rajasthan - 302013\",08AABCS1429B1Z5,Rajasthan,9829011223,Sharma Infra Site B,Rajasthan,RJ14GE8821,341098221100,NEFT,PAID,10mm Grit,251710,32.500,TON,690.00,5"
        )
        appendLine(
            "PUR-204,03/10/2026,PURCHASE,Aravali Stone Crusher,\"NH-48, Behror\",\"Alwar, Rajasthan - 301701\",08AAECA9087K1Z2,Rajasthan,9414055667,Self Yard,Rajasthan,RJ32GA4410,,RTGS,PAID,20mm Grit,251710,120.000,TON,580.00,5"
        )
    }

    fun parseTextContent(
        rawText: String,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType = BillType.SALE,
    ): List<BulkBillDraft> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        // 1. Tally XML format (even if saved as .txt like tallybackup.txt)
        if (OfflineInvoiceTextParser.looksLikeTallyXml(trimmed)) {
            val fromTally = runCatching {
                OfflineInvoiceTextParser.parseTallyXml(trimmed, fileName, sellerState, defaultBillType)
            }.getOrNull()
            if (!fromTally.isNullOrEmpty()) return fromTally
        }

        // 2. JSON format (single invoice object or array of invoices)
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = runCatching { parseJson(trimmed, fileName, sellerState, defaultBillType) }.getOrNull()
            if (!fromJson.isNullOrEmpty()) return fromJson
        }

        // 3. Delimited tabular format (CSV / TSV / semicolon-separated / pipe-separated)
        // Scan first 10 lines to handle exports that have a company title or date banner above headers
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2) {
            val maxHeaderIdx = minOf(9, lines.size - 2)
            for (headerIdx in 0..maxHeaderIdx) {
                val slice = lines.subList(headerIdx, lines.size)
                val delimiter = detectDelimiter(slice.first())
                val fromDelimited = parseDelimited(slice, delimiter, fileName, sellerState, defaultBillType)
                if (fromDelimited.isNotEmpty()) return fromDelimited
            }
        }

        return emptyList()
    }

    private fun detectDelimiter(headerLine: String): Char {
        val candidates = listOf(',', '\t', ';', '|')
        return candidates.maxByOrNull { delim -> splitDelimitedLine(headerLine, delim).size } ?: ','
    }

    private fun parseDelimited(
        lines: List<String>,
        delimiter: Char,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): List<BulkBillDraft> {
        val headers = splitDelimitedLine(lines.first(), delimiter)
            .map { normalizeHeader(it) }
        if (headers.size < 2) return emptyList()

        // Verify at least one recognizable billing column header exists
        val knownCols = headers.count { col ->
            col in HEADER_INVOICE_NO || col in HEADER_BUYER || col in HEADER_ITEM ||
                col in HEADER_QTY || col in HEADER_RATE || col in HEADER_TOTAL
        }
        if (knownCols < 2) return emptyList()

        data class RowRecord(
            val invoiceNo: String,
            val invoiceDate: String,
            val billType: BillType,
            val buyerName: String,
            val buyerAddress: String,
            val buyerCityPin: String,
            val buyerGstin: String,
            val buyerState: String,
            val buyerMobile: String,
            val consigneeName: String,
            val consigneeAddress: String,
            val consigneeState: String,
            val vehicleNo: String,
            val ewayBillNo: String,
            val deliveryNote: String,
            val paymentMode: String,
            val paymentStatus: PaymentStatus,
            val item: InvoiceLineItem,
        )

        val rows = mutableListOf<RowRecord>()
        var autoCounter = 1

        for (lineIndex in 1 until lines.size) {
            val cols = splitDelimitedLine(lines[lineIndex], delimiter)
            if (cols.all { it.isBlank() }) continue

            fun getAny(aliases: Set<String>): String {
                val idx = headers.indexOfFirst { it in aliases }
                return if (idx in cols.indices) cols[idx].trim() else ""
            }

            val invoiceNo = getAny(HEADER_INVOICE_NO).ifBlank { "IMP-${autoCounter++}" }
            val date = getAny(HEADER_DATE).ifBlank { IndianGstCalculator.todayFormatted() }
            val rawType = getAny(HEADER_BILL_TYPE)
            val billType = when {
                rawType.contains("purch", ignoreCase = true) || rawType.contains("buy", ignoreCase = true) -> BillType.PURCHASE
                rawType.contains("sale", ignoreCase = true) || rawType.contains("sell", ignoreCase = true) -> BillType.SALE
                else -> defaultBillType
            }
            val buyerName = getAny(HEADER_BUYER).ifBlank { "Cash / Walk-in Party" }
            val buyerAddress = getAny(HEADER_BUYER_ADDRESS)
            val buyerCityPin = getAny(HEADER_BUYER_CITY_PIN)
            val buyerGstin = getAny(HEADER_BUYER_GSTIN).uppercase(Locale.US)
            val buyerState = getAny(HEADER_BUYER_STATE).ifBlank { sellerState }
            val buyerMobile = getAny(HEADER_BUYER_MOBILE)
            val consigneeName = getAny(HEADER_CONSIGNEE_NAME)
            val consigneeAddress = getAny(HEADER_CONSIGNEE_ADDRESS)
            val consigneeState = getAny(HEADER_CONSIGNEE_STATE)
            val vehicleNo = getAny(HEADER_VEHICLE_NO).uppercase(Locale.US)
            val ewayBillNo = getAny(HEADER_EWAY_NO)
            val deliveryNote = getAny(HEADER_DELIVERY_NOTE)
            val paymentMode = getAny(HEADER_PAYMENT_MODE)
            val rawPayStatus = getAny(HEADER_PAYMENT_STATUS)
            val payStatus = when {
                rawPayStatus.contains("paid", ignoreCase = true) && !rawPayStatus.contains("unpaid", ignoreCase = true) -> PaymentStatus.PAID
                rawPayStatus.contains("part", ignoreCase = true) -> PaymentStatus.PARTIAL
                else -> PaymentStatus.UNPAID
            }

            val itemDesc = getAny(HEADER_ITEM).ifBlank { "Goods / Material" }
            val hsn = getAny(HEADER_HSN)
            val qty = parseNumber(getAny(HEADER_QTY)).let { if (it <= 0.0) 1.0 else it }
            val unit = getAny(HEADER_UNIT).uppercase(Locale.US).ifBlank { "PCS" }
            val rawRate = parseNumber(getAny(HEADER_RATE))
            val rawTotal = parseNumber(getAny(HEADER_TOTAL))
            val rate = if (rawRate > 0.0) rawRate else if (rawTotal > 0.0 && qty > 0.0) rawTotal / qty else 0.0
            val gst = parseNumber(getAny(HEADER_GST).replace("%", ""))

            rows.add(
                RowRecord(
                    invoiceNo = invoiceNo,
                    invoiceDate = date,
                    billType = billType,
                    buyerName = buyerName,
                    buyerAddress = buyerAddress,
                    buyerCityPin = buyerCityPin,
                    buyerGstin = buyerGstin,
                    buyerState = buyerState,
                    buyerMobile = buyerMobile,
                    consigneeName = consigneeName,
                    consigneeAddress = consigneeAddress,
                    consigneeState = consigneeState,
                    vehicleNo = vehicleNo,
                    ewayBillNo = ewayBillNo,
                    deliveryNote = deliveryNote,
                    paymentMode = paymentMode,
                    paymentStatus = payStatus,
                    item = InvoiceLineItem(
                        description = itemDesc,
                        hsnSac = hsn,
                        quantity = qty,
                        rate = rate,
                        unit = unit,
                        gstRate = gst,
                    ),
                )
            )
        }

        // Group rows sharing the same Invoice Number into multi-item invoices
        val grouped = rows.groupBy { it.invoiceNo }
        return grouped.map { (_, groupRows) ->
            val first = groupRows.first()
            val taxType = IndianGstCalculator.detectTaxType(sellerState, first.buyerState)
            val draftInvoice = IndianGstCalculator.recalculateInvoice(
                Invoice(
                    invoiceNumber = first.invoiceNo.take(50),
                    invoiceDate = first.invoiceDate.take(30),
                    billType = first.billType.name,
                    paymentStatus = first.paymentStatus.name,
                    paymentMode = first.paymentMode.take(80),
                    source = InvoiceSource.BULK_CSV.name,
                    ewayBillNumber = first.ewayBillNo.take(50),
                    deliveryNote = first.deliveryNote.take(100),
                    vehicleNumber = first.vehicleNo.take(40),
                    buyerName = first.buyerName.take(150),
                    buyerAddress = first.buyerAddress.take(400),
                    buyerCityPin = first.buyerCityPin.take(150),
                    buyerGstin = first.buyerGstin.take(25),
                    buyerState = first.buyerState.take(100),
                    buyerMobile = first.buyerMobile.take(30),
                    consigneeName = first.consigneeName.take(150),
                    consigneeAddress = first.consigneeAddress.take(400),
                    consigneeState = first.consigneeState.take(100),
                    taxType = taxType.name,
                    items = groupRows.map { it.item }.take(50),
                )
            )
            BulkBillDraft(
                localId = UUID.randomUUID().toString(),
                fileName = fileName,
                sourceFormat = if (delimiter == '\t') "TSV" else "CSV",
                invoice = draftInvoice,
            )
        }
    }

    private fun parseJson(
        rawJson: String,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): List<BulkBillDraft> {
        val array = when {
            rawJson.startsWith("[") -> JSONArray(rawJson)
            else -> {
                val obj = JSONObject(rawJson)
                when {
                    obj.has("invoices") -> obj.getJSONArray("invoices")
                    obj.has("bills") -> obj.getJSONArray("bills")
                    obj.has("vouchers") -> obj.getJSONArray("vouchers")
                    obj.has("sales") -> obj.getJSONArray("sales")
                    obj.has("purchases") -> obj.getJSONArray("purchases")
                    obj.has("records") -> obj.getJSONArray("records")
                    obj.has("billList") -> obj.getJSONArray("billList")
                    obj.has("transactions") -> obj.getJSONArray("transactions")
                    obj.has("data") && obj.optJSONArray("data") != null -> obj.getJSONArray("data")
                    else -> JSONArray().put(obj)
                }
            }
        }
        val drafts = mutableListOf<BulkBillDraft>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val invNo = obj.optString("invoiceNumber")
                .ifBlank { obj.optString("invoiceNo") }
                .ifBlank { obj.optString("billNo") }
                .ifBlank { "JSON-${i + 1}" }
            val date = obj.optString("invoiceDate")
                .ifBlank { obj.optString("date") }
                .ifBlank { IndianGstCalculator.todayFormatted() }
            val buyerName = obj.optString("buyerName")
                .ifBlank { obj.optString("partyName") }
                .ifBlank { obj.optString("customer") }
                .ifBlank { "Imported Party" }
            val buyerState = obj.optString("buyerState")
                .ifBlank { obj.optString("state") }
                .ifBlank { sellerState }
            val rawType = obj.optString("billType")
            val billType = if (rawType.isNotBlank()) BillType.fromRaw(rawType) else defaultBillType
            val taxType = obj.optString("taxType").takeIf { it.isNotBlank() }
                ?.let { TaxType.fromRaw(it) }
                ?: IndianGstCalculator.detectTaxType(sellerState, buyerState)

            val itemsList = mutableListOf<InvoiceLineItem>()
            val itemsArr = obj.optJSONArray("items")
            if (itemsArr != null) {
                for (j in 0 until itemsArr.length().coerceAtMost(50)) {
                    val itemObj = itemsArr.optJSONObject(j) ?: continue
                    itemsList.add(
                        InvoiceLineItem(
                            description = itemObj.optString("description")
                                .ifBlank { itemObj.optString("name", "Goods") },
                            hsnSac = itemObj.optString("hsnSac").ifBlank { itemObj.optString("hsn") },
                            quantity = itemObj.optDouble("quantity", itemObj.optDouble("qty", 1.0)).coerceAtLeast(0.0),
                            rate = itemObj.optDouble("rate", itemObj.optDouble("price", 0.0)).coerceAtLeast(0.0),
                            unit = itemObj.optString("unit", "PCS").uppercase(Locale.US),
                            gstRate = itemObj.optDouble("gstRate", itemObj.optDouble("gst", 0.0)).coerceIn(0.0, 100.0),
                        )
                    )
                }
            }
            if (itemsList.isEmpty()) {
                itemsList.add(
                    InvoiceLineItem(
                        description = obj.optString("item", "Goods"),
                        hsnSac = obj.optString("hsnSac", ""),
                        quantity = obj.optDouble("qty", 1.0).coerceAtLeast(0.0),
                        rate = obj.optDouble("rate", obj.optDouble("grandTotal", 0.0)).coerceAtLeast(0.0),
                        unit = obj.optString("unit", "PCS").uppercase(Locale.US),
                        gstRate = obj.optDouble("gstRate", 0.0).coerceIn(0.0, 100.0),
                    )
                )
            }

            val invoice = IndianGstCalculator.recalculateInvoice(
                Invoice(
                    invoiceNumber = invNo.take(50),
                    invoiceDate = date.take(30),
                    billType = billType.name,
                    paymentStatus = PaymentStatus.fromRaw(obj.optString("paymentStatus")).name,
                    paymentMode = obj.optString("paymentMode").take(80),
                    source = InvoiceSource.BULK_CSV.name,
                    ewayBillNumber = obj.optString("ewayBillNumber").take(50),
                    deliveryNote = obj.optString("deliveryNote").take(100),
                    vehicleNumber = obj.optString("vehicleNumber").uppercase(Locale.US).take(40),
                    buyerName = buyerName.take(150),
                    buyerAddress = obj.optString("buyerAddress").take(400),
                    buyerCityPin = obj.optString("buyerCityPin").take(150),
                    buyerGstin = obj.optString("buyerGstin").uppercase(Locale.US).take(25),
                    buyerState = buyerState.take(100),
                    buyerMobile = obj.optString("buyerMobile").take(30),
                    consigneeName = obj.optString("consigneeName").take(150),
                    consigneeAddress = obj.optString("consigneeAddress").take(400),
                    consigneeState = obj.optString("consigneeState").take(100),
                    buyerOrderNo = obj.optString("buyerOrderNo").take(60),
                    buyerOrderDate = obj.optString("buyerOrderDate").take(30),
                    dispatchDocNo = obj.optString("dispatchDocNo").take(60),
                    deliveryNoteDate = obj.optString("deliveryNoteDate").take(30),
                    dispatchedThrough = obj.optString("dispatchedThrough").take(100),
                    destination = obj.optString("destination").take(150),
                    termsOfDelivery = obj.optString("termsOfDelivery").take(200),
                    taxType = taxType.name,
                    items = itemsList,
                )
            )
            drafts.add(
                BulkBillDraft(
                    localId = UUID.randomUUID().toString(),
                    fileName = fileName,
                    sourceFormat = "JSON",
                    invoice = invoice,
                )
            )
        }
        return drafts
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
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
                c == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    private fun parseNumber(raw: String): Double {
        val cleaned = raw.replace("₹", "").replace(",", "").trim()
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    private val HEADER_INVOICE_NO = setOf("invoiceno", "invoicenumber", "billno", "billnumber", "invno", "inv", "voucherno")
    private val HEADER_DATE = setOf("date", "dated", "invoicedate", "billdate")
    private val HEADER_BILL_TYPE = setOf("billtype", "type", "txntype", "transactiontype", "vouchertype")
    private val HEADER_BUYER = setOf("buyername", "buyer", "partyname", "party", "customer", "customername", "billto", "supplier")
    private val HEADER_BUYER_ADDRESS = setOf("buyeraddress", "address", "partyaddress", "billingaddress")
    private val HEADER_BUYER_CITY_PIN = setOf("buyercitypin", "citypin", "city", "pincode")
    private val HEADER_BUYER_GSTIN = setOf("buyergstin", "gstin", "partygstin", "gstno", "gstnumber")
    private val HEADER_BUYER_STATE = setOf("buyerstate", "state", "placeofsupply", "pos")
    private val HEADER_BUYER_MOBILE = setOf("buyermobile", "mobile", "phone", "contact", "phoneno")
    private val HEADER_CONSIGNEE_NAME = setOf("consigneename", "consignee", "shipto")
    private val HEADER_CONSIGNEE_ADDRESS = setOf("consigneeaddress", "shippingaddress")
    private val HEADER_CONSIGNEE_STATE = setOf("consigneestate", "shipstate")
    private val HEADER_VEHICLE_NO = setOf("vehiclenumber", "vehicleno", "truckno", "gaadino", "lorryno")
    private val HEADER_EWAY_NO = setOf("ewaybillnumber", "ewaybillno", "ewaybill", "eway")
    private val HEADER_DELIVERY_NOTE = setOf("deliverynote", "challanno", "lrno")
    private val HEADER_PAYMENT_MODE = setOf("paymentmode", "mode", "modeofpayment", "paymentterms")
    private val HEADER_PAYMENT_STATUS = setOf("paymentstatus", "status")
    private val HEADER_ITEM = setOf("descriptionofgoods", "description", "item", "itemname", "goods", "product", "particulars", "material")
    private val HEADER_HSN = setOf("hsnsac", "hsn", "sac", "hsncode")
    private val HEADER_QTY = setOf("qty", "quantity", "weight", "netweight", "nos")
    private val HEADER_UNIT = setOf("unit", "per", "uom")
    private val HEADER_RATE = setOf("rate", "price", "unitprice", "saleprice")
    private val HEADER_GST = setOf("gst", "gstrate", "taxrate", "tax", "igst", "gstpercent")
    private val HEADER_TOTAL = setOf("amount", "total", "grandtotal", "taxablevalue", "linetotal")
}
