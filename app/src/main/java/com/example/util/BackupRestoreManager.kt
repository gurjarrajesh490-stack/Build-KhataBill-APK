package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceSource
import com.example.model.InvoiceTemplate
import com.example.model.Party
import com.example.model.PartyType
import com.example.model.PaymentStatus
import com.example.model.TaxType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BillingBackupBundle(
    val format: String = FORMAT_V1,
    val exportedAt: String = "",
    val latestInvoiceCounter: Long = 1001L,
    val businessProfile: BusinessProfile? = null,
    val parties: List<Party> = emptyList(),
    val inventory: List<InventoryItem> = emptyList(),
    val invoices: List<Invoice> = emptyList(),
) {
    companion object {
        const val FORMAT_V1 = "khatabill_backup_v1"
    }
}

data class RestoreSummary(
    val restoredInvoices: Int,
    val restoredParties: Int,
    val restoredInventory: Int,
    val nextInvoiceNumber: Long,
)

object BackupRestoreManager {

    fun defaultBackupFileName(): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return "billing_backup_$dateStr.json"
    }

    fun extractNumericInvoiceNumber(invoiceNumber: String): Long? {
        val trimmed = invoiceNumber.trim()
        if (trimmed.isEmpty()) return null
        // Take the trailing contiguous digit sequence (e.g. "INV-1534" -> 1534, "1534" -> 1534)
        val trailingDigits = trimmed.takeLastWhile { it.isDigit() }
        if (trailingDigits.isNotEmpty()) {
            return trailingDigits.toLongOrNull()
        }
        return trimmed.filter { it.isDigit() }.toLongOrNull()
    }

    fun computeNextInvoiceCounter(
        profileNextCounter: Long?,
        invoices: List<Invoice>,
        explicitCounter: Long? = null,
    ): Long {
        val highestInvoiceNo = invoices
            .mapNotNull { extractNumericInvoiceNumber(it.invoiceNumber) }
            .maxOrNull() ?: 0L
        val fromInvoices = if (highestInvoiceNo > 0L) highestInvoiceNo + 1L else 1001L
        return maxOf(
            profileNextCounter ?: 1001L,
            explicitCounter ?: 1001L,
            fromInvoices,
        ).coerceIn(1L, 99999999L)
    }

    fun buildBackupJson(
        profile: BusinessProfile?,
        parties: List<Party>,
        inventory: List<InventoryItem>,
        invoices: List<Invoice>,
    ): String {
        val exportedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        val latestCounter = computeNextInvoiceCounter(profile?.nextInvoiceNumber, invoices)

        val root = JSONObject().apply {
            put("format", BillingBackupBundle.FORMAT_V1)
            put("app", "KhataBill")
            put("exportedAt", exportedAt)
            put("latestInvoiceCounter", latestCounter)
            if (profile != null) {
                put("businessSettings", encodeProfile(profile.copy(nextInvoiceNumber = latestCounter)))
            }
            put("parties", JSONArray().apply {
                parties.forEach { put(encodeParty(it)) }
            })
            put("inventory", JSONArray().apply {
                inventory.forEach { put(encodeInventory(it)) }
            })
            put("invoices", JSONArray().apply {
                invoices.forEach { put(encodeInvoice(it)) }
            })
        }
        return root.toString(2)
    }

    fun shareBackupViaChooser(context: Context, jsonContent: String): Result<String> = runCatching {
        val fileName = defaultBackupFileName()
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, fileName)
        file.writeText(jsonContent, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "KhataBill Backup ($fileName)")
            putExtra(Intent.EXTRA_TEXT, "KhataBill offline backup file: $fileName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Backup (WhatsApp / Drive / Files)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        fileName
    }

    fun writeBackupToUri(context: Context, uri: Uri, jsonContent: String): Result<Unit> = runCatching {
        val output = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Could not open selected location for writing.")
        output.use { stream ->
            stream.write(jsonContent.toByteArray(Charsets.UTF_8))
            stream.flush()
        }
    }

    fun readBackupFromUri(context: Context, uri: Uri): Result<BillingBackupBundle> = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        } ?: throw IllegalArgumentException("Could not read selected backup file.")
        parseBackupJson(raw)
    }

    fun parseBackupJson(rawJson: String): BillingBackupBundle {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) {
            "Invalid backup file: expected a JSON object."
        }
        val root = JSONObject(trimmed)

        val profileObj = root.optJSONObject("businessSettings")
            ?: root.optJSONObject("businessProfile")
            ?: root.optJSONObject("settings")
        val parsedProfile = profileObj?.let { decodeProfile(it) }

        val partiesArr = root.optJSONArray("parties")
            ?: root.optJSONArray("customers")
            ?: root.optJSONArray("buyers")
            ?: JSONArray()
        val parsedParties = buildList {
            for (i in 0 until partiesArr.length()) {
                partiesArr.optJSONObject(i)?.let { obj ->
                    val p = decodeParty(obj)
                    if (p.name.isNotBlank()) add(p)
                }
            }
        }

        val inventoryArr = root.optJSONArray("inventory")
            ?: root.optJSONArray("items")
            ?: JSONArray()
        val parsedInventory = buildList {
            for (i in 0 until inventoryArr.length()) {
                inventoryArr.optJSONObject(i)?.let { obj ->
                    val item = decodeInventory(obj)
                    if (item.name.isNotBlank()) add(item)
                }
            }
        }

        val invoicesArr = root.optJSONArray("invoices")
            ?: root.optJSONArray("bills")
            ?: JSONArray()
        val parsedInvoices = buildList {
            for (i in 0 until invoicesArr.length()) {
                invoicesArr.optJSONObject(i)?.let { obj ->
                    val inv = decodeInvoice(
                        obj = obj,
                        sellerState = parsedProfile?.state.orEmpty(),
                        parties = parsedParties,
                    )
                    if (inv.invoiceNumber.isNotBlank() && inv.buyerName.isNotBlank()) {
                        add(inv)
                    }
                }
            }
        }

        require(
            parsedProfile != null ||
                parsedParties.isNotEmpty() ||
                parsedInventory.isNotEmpty() ||
                parsedInvoices.isNotEmpty(),
        ) {
            "This JSON file does not contain any recognizable billing backup data."
        }

        val explicitCounter = root.optLong("latestInvoiceCounter", 0L).takeIf { it > 0L }
            ?: root.optLong("nextInvoiceNumber", 0L).takeIf { it > 0L }
        val nextCounter = computeNextInvoiceCounter(
            profileNextCounter = parsedProfile?.nextInvoiceNumber,
            invoices = parsedInvoices,
            explicitCounter = explicitCounter,
        )

        return BillingBackupBundle(
            format = root.optString("format", BillingBackupBundle.FORMAT_V1),
            exportedAt = root.optString("exportedAt", ""),
            latestInvoiceCounter = nextCounter,
            businessProfile = parsedProfile?.copy(nextInvoiceNumber = nextCounter),
            parties = parsedParties,
            inventory = parsedInventory,
            invoices = parsedInvoices,
        )
    }

    private fun encodeProfile(p: BusinessProfile): JSONObject = JSONObject().apply {
        put("companyName", p.companyName)
        put("address", p.address)
        put("city", p.city)
        put("state", p.state)
        put("email", p.email)
        put("gstin", p.gstin)
        put("mobile", p.mobile)
        put("bankName", p.bankName)
        put("accountNo", p.accountNo)
        put("ifscCode", p.ifscCode)
        put("panNo", p.panNo)
        put("declaration", p.declaration)
        put("signatoryName", p.signatoryName)
        put("invoicePrefix", p.invoicePrefix)
        put("nextInvoiceNumber", p.nextInvoiceNumber)
        put("logoBase64", p.logoBase64)
        put("signatureBase64", p.signatureBase64)
        put("invoiceTemplate", InvoiceTemplate.fromRaw(p.invoiceTemplate).name)
    }

    private fun decodeProfile(obj: JSONObject): BusinessProfile = BusinessProfile(
        companyName = obj.optString("companyName", "").trim(),
        address = obj.optString("address", "").trim(),
        city = obj.optString("city", "").trim(),
        state = obj.optString("state", "Rajasthan").trim().ifBlank { "Rajasthan" },
        email = obj.optString("email", "").trim(),
        gstin = obj.optString("gstin", "").trim(),
        mobile = obj.optString("mobile", "").trim(),
        bankName = obj.optString("bankName", "").trim(),
        accountNo = obj.optString("accountNo", "").trim(),
        ifscCode = obj.optString("ifscCode", "").trim(),
        panNo = obj.optString("panNo", "").trim(),
        declaration = obj.optString("declaration", BusinessProfile.DEFAULT_DECLARATION)
            .ifBlank { BusinessProfile.DEFAULT_DECLARATION },
        signatoryName = obj.optString("signatoryName", "Authorised Signatory")
            .ifBlank { "Authorised Signatory" },
        invoicePrefix = obj.optString("invoicePrefix", "").trim(),
        nextInvoiceNumber = obj.optLong("nextInvoiceNumber", 1001L).coerceIn(1L, 99999999L),
        logoBase64 = obj.optString("logoBase64", ""),
        signatureBase64 = obj.optString("signatureBase64", ""),
        invoiceTemplate = InvoiceTemplate.fromRaw(obj.optString("invoiceTemplate", InvoiceTemplate.CLASSIC_GST.name)).name,
    )

    private fun encodeParty(p: Party): JSONObject = JSONObject().apply {
        put("name", p.name)
        put("partyType", p.partyType)
        put("address", p.address)
        put("cityPin", p.cityPin)
        put("state", p.state)
        put("gstin", p.gstin)
        put("mobile", p.mobile)
        put("email", p.email)
        put("consigneeName", p.consigneeName)
        put("consigneeAddress", p.consigneeAddress)
        put("consigneeState", p.consigneeState)
    }

    private fun decodeParty(obj: JSONObject): Party = Party(
        name = obj.optString("name", "").trim(),
        partyType = PartyType.fromRaw(obj.optString("partyType", PartyType.BUYER.name)).name,
        address = obj.optString("address", "").trim(),
        cityPin = obj.optString("cityPin", "").trim(),
        state = obj.optString("state", "").trim(),
        gstin = obj.optString("gstin", "").trim(),
        mobile = obj.optString("mobile", "").trim(),
        email = obj.optString("email", "").trim(),
        consigneeName = obj.optString("consigneeName", "").trim(),
        consigneeAddress = obj.optString("consigneeAddress", "").trim(),
        consigneeState = obj.optString("consigneeState", "").trim(),
    )

    private fun encodeInventory(i: InventoryItem): JSONObject = JSONObject().apply {
        put("name", i.name)
        put("hsnSac", i.hsnSac)
        put("unit", i.unit)
        put("currentStock", i.currentStock)
        put("minStockAlert", i.minStockAlert)
        put("saleRate", i.saleRate)
        put("purchaseRate", i.purchaseRate)
        put("gstRate", i.gstRate)
        put("category", i.category)
        put("description", i.description)
    }

    private fun decodeInventory(obj: JSONObject): InventoryItem = InventoryItem(
        name = obj.optString("name", "").trim(),
        hsnSac = obj.optString("hsnSac", "").trim(),
        unit = obj.optString("unit", "PCS").trim().ifBlank { "PCS" },
        currentStock = obj.optDouble("currentStock", 0.0).takeIf { it.isFinite() } ?: 0.0,
        minStockAlert = obj.optDouble("minStockAlert", 10.0).takeIf { it.isFinite() } ?: 10.0,
        saleRate = obj.optDouble("saleRate", 0.0).takeIf { it.isFinite() } ?: 0.0,
        purchaseRate = obj.optDouble("purchaseRate", 0.0).takeIf { it.isFinite() } ?: 0.0,
        gstRate = obj.optDouble("gstRate", 5.0).takeIf { it.isFinite() } ?: 5.0,
        category = obj.optString("category", "").trim(),
        description = obj.optString("description", "").trim(),
    )

    private fun encodeInvoice(inv: Invoice): JSONObject = JSONObject().apply {
        put("invoiceNumber", inv.invoiceNumber)
        put("invoiceDate", inv.invoiceDate)
        put("billType", inv.billType)
        put("paymentStatus", inv.paymentStatus)
        put("paymentMode", inv.paymentMode)
        put("source", inv.source)
        put("ewayBillNumber", inv.ewayBillNumber)
        put("deliveryNote", inv.deliveryNote)
        put("vehicleNumber", inv.vehicleNumber)
        put("buyerName", inv.buyerName)
        put("buyerAddress", inv.buyerAddress)
        put("buyerCityPin", inv.buyerCityPin)
        put("buyerGstin", inv.buyerGstin)
        put("buyerState", inv.buyerState)
        put("buyerMobile", inv.buyerMobile)
        put("consigneeName", inv.consigneeName)
        put("consigneeAddress", inv.consigneeAddress)
        put("consigneeState", inv.consigneeState)
        put("buyerOrderNo", inv.buyerOrderNo)
        put("buyerOrderDate", inv.buyerOrderDate)
        put("dispatchDocNo", inv.dispatchDocNo)
        put("deliveryNoteDate", inv.deliveryNoteDate)
        put("dispatchedThrough", inv.dispatchedThrough)
        put("destination", inv.destination)
        put("termsOfDelivery", inv.termsOfDelivery)
        put("taxType", inv.taxType)
        put("items", JSONArray().apply {
            inv.items.forEach { line ->
                put(
                    JSONObject().apply {
                        put("inventoryItemId", line.inventoryItemId)
                        put("description", line.description)
                        put("hsnSac", line.hsnSac)
                        put("quantity", line.quantity)
                        put("rate", line.rate)
                        put("unit", line.unit)
                        put("gstRate", line.gstRate)
                        put("taxableAmount", line.taxableAmount)
                        put("taxAmount", line.taxAmount)
                        put("lineTotal", line.lineTotal)
                    },
                )
            }
        })
        put("totalQty", inv.totalQty)
        put("taxableValue", inv.taxableValue)
        put("igstAmount", inv.igstAmount)
        put("cgstAmount", inv.cgstAmount)
        put("sgstAmount", inv.sgstAmount)
        put("totalTax", inv.totalTax)
        put("roundOff", inv.roundOff)
        put("grandTotal", inv.grandTotal)
        put("amountInWords", inv.amountInWords)
        put("stockUpdated", inv.stockUpdated)
        put("notes", inv.notes)
    }

    private fun readDecimal(obj: JSONObject, vararg keys: String, default: Double = 0.0): Double {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val raw = obj.opt(key)
            val parsed = when (raw) {
                is Number -> raw.toDouble()
                is String -> IndianGstCalculator.parseDecimalNumber(raw)
                else -> Double.NaN
            }
            if (parsed.isFinite()) return parsed
        }
        return default
    }

    private fun decodeInvoice(
        obj: JSONObject,
        sellerState: String = "",
        parties: List<Party> = emptyList(),
    ): Invoice {
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        val lineItems = buildList {
            for (i in 0 until itemsArr.length()) {
                itemsArr.optJSONObject(i)?.let { line ->
                    add(
                        InvoiceLineItem(
                            inventoryItemId = line.optString("inventoryItemId", ""),
                            description = line.optString("description", "").trim()
                                .ifBlank { line.optString("name", "").trim() },
                            hsnSac = line.optString("hsnSac", "").trim()
                                .ifBlank { line.optString("hsn", "").trim() },
                            quantity = readDecimal(line, "quantity", "weight", "qty", "weightTons", "netWeight", default = 0.0),
                            rate = readDecimal(line, "rate", "price", "unitRate", default = 0.0),
                            unit = line.optString("unit", "TON").ifBlank { "TON" },
                            gstRate = readDecimal(line, "gstRate", "gst", "taxRate", default = 0.0),
                            taxableAmount = readDecimal(line, "taxableAmount", "taxable", default = 0.0),
                            taxAmount = readDecimal(line, "taxAmount", "tax", default = 0.0),
                            lineTotal = readDecimal(line, "lineTotal", "total", default = 0.0),
                        ),
                    )
                }
            }
        }
        val raw = Invoice(
            invoiceNumber = obj.optString("invoiceNumber", "").trim(),
            invoiceDate = obj.optString("invoiceDate", "").trim()
                .ifBlank { IndianGstCalculator.todayFormatted() },
            billType = BillType.fromRaw(obj.optString("billType", BillType.SALE.name)).name,
            paymentStatus = PaymentStatus.fromRaw(obj.optString("paymentStatus", PaymentStatus.UNPAID.name)).name,
            paymentMode = obj.optString("paymentMode", "").trim(),
            source = InvoiceSource.fromRaw(obj.optString("source", InvoiceSource.MANUAL.name)).name,
            ewayBillNumber = obj.optString("ewayBillNumber", "").trim(),
            deliveryNote = obj.optString("deliveryNote", "").trim(),
            vehicleNumber = obj.optString("vehicleNumber", "").trim(),
            buyerName = obj.optString("buyerName", "").trim(),
            buyerAddress = obj.optString("buyerAddress", "").trim(),
            buyerCityPin = obj.optString("buyerCityPin", "").trim(),
            buyerGstin = obj.optString("buyerGstin", "").trim(),
            buyerState = obj.optString("buyerState", "").trim(),
            buyerMobile = obj.optString("buyerMobile", "").trim(),
            consigneeName = obj.optString("consigneeName", "").trim(),
            consigneeAddress = obj.optString("consigneeAddress", "").trim(),
            consigneeState = obj.optString("consigneeState", "").trim(),
            buyerOrderNo = obj.optString("buyerOrderNo", "").trim(),
            buyerOrderDate = obj.optString("buyerOrderDate", "").trim(),
            dispatchDocNo = obj.optString("dispatchDocNo", "").trim(),
            deliveryNoteDate = obj.optString("deliveryNoteDate", "").trim(),
            dispatchedThrough = obj.optString("dispatchedThrough", "").trim(),
            destination = obj.optString("destination", "").trim(),
            termsOfDelivery = obj.optString("termsOfDelivery", "").trim(),
            taxType = obj.optString("taxType", "").trim(),
            items = lineItems,
            totalQty = readDecimal(obj, "totalQty", default = 0.0),
            taxableValue = readDecimal(obj, "taxableValue", default = 0.0),
            igstAmount = readDecimal(obj, "igstAmount", default = 0.0),
            cgstAmount = readDecimal(obj, "cgstAmount", default = 0.0),
            sgstAmount = readDecimal(obj, "sgstAmount", default = 0.0),
            totalTax = readDecimal(obj, "totalTax", default = 0.0),
            roundOff = readDecimal(obj, "roundOff", default = 0.0),
            grandTotal = readDecimal(obj, "grandTotal", default = 0.0),
            amountInWords = obj.optString("amountInWords", "").trim(),
            stockUpdated = obj.optBoolean("stockUpdated", false),
            notes = obj.optString("notes", "").trim(),
        )
        return IndianGstCalculator.normalizeInvoice(
            invoice = raw,
            sellerState = sellerState,
            parties = parties,
        )
    }
}
