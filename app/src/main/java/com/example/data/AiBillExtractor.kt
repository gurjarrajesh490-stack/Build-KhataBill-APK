package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import com.example.model.BillType
import com.example.model.BulkBillDraft
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceSource
import com.example.model.PaymentStatus
import com.example.model.TaxType
import com.example.util.IndianGstCalculator
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private const val TAG = "AiBillExtractor"

/**
 * Uses Firebase AI Logic (gemini-3.8-flash) with strict structured JSON Schema output
 * to extract Indian GST Tax Invoices from any uploaded format:
 * - Bill Photos / Scans (JPEG, PNG, WebP)
 * - PDF Invoices (rendered via Android PdfRenderer)
 * - Arbitrary unstructured text / WhatsApp / Excel / Tally / Vyapar paste dumps
 */
class AiBillExtractor {

    private val invoiceItemSchema = Schema.obj(
        properties = mapOf(
            "description" to Schema.string(description = "Description of goods or item name"),
            "hsnSac" to Schema.string(description = "HSN or SAC code, empty string if absent"),
            "quantity" to Schema.double(description = "Quantity or weight (e.g. 43.995)"),
            "unit" to Schema.string(description = "Unit such as TON, KG, PCS, BAG, MTR, NOS"),
            "rate" to Schema.double(description = "Unit rate before tax"),
            "gstRate" to Schema.double(description = "GST percentage such as 5, 12, 18, 28, or 0"),
        ),
        optionalProperties = listOf("hsnSac", "unit", "gstRate"),
    )

    private val invoiceObjectSchema = Schema.obj(
        properties = mapOf(
            "invoiceNumber" to Schema.string(description = "Invoice or bill number"),
            "invoiceDate" to Schema.string(description = "Date in dd/MM/yyyy format"),
            "billType" to Schema.enumeration(listOf("SALE", "PURCHASE"), description = "SALE or PURCHASE"),
            "paymentStatus" to Schema.enumeration(listOf("PAID", "UNPAID", "PARTIAL"), description = "Payment status"),
            "paymentMode" to Schema.string(description = "Mode or terms of payment"),
            "ewayBillNumber" to Schema.string(description = "E-Way Bill number if present"),
            "deliveryNote" to Schema.string(description = "Delivery note or challan number"),
            "vehicleNumber" to Schema.string(description = "Vehicle or truck registration number"),
            "buyerName" to Schema.string(description = "Buyer (Bill To) name"),
            "buyerAddress" to Schema.string(description = "Buyer street address"),
            "buyerCityPin" to Schema.string(description = "Buyer city, state, and PIN code"),
            "buyerGstin" to Schema.string(description = "Buyer 15-char GSTIN"),
            "buyerState" to Schema.string(description = "Buyer Indian state name"),
            "buyerMobile" to Schema.string(description = "Buyer mobile or phone number"),
            "consigneeName" to Schema.string(description = "Consignee (Ship To) name"),
            "consigneeAddress" to Schema.string(description = "Consignee address"),
            "consigneeState" to Schema.string(description = "Consignee state"),
            "buyerOrderNo" to Schema.string(description = "Buyer order number"),
            "buyerOrderDate" to Schema.string(description = "Buyer order date"),
            "dispatchDocNo" to Schema.string(description = "Dispatched document number"),
            "deliveryNoteDate" to Schema.string(description = "Delivery note date"),
            "dispatchedThrough" to Schema.string(description = "Dispatched through"),
            "destination" to Schema.string(description = "Destination"),
            "termsOfDelivery" to Schema.string(description = "Terms of delivery"),
            "taxType" to Schema.enumeration(listOf("IGST", "CGST_SGST", "EXEMPT"), description = "GST tax type"),
            "items" to Schema.array(items = invoiceItemSchema, description = "All goods line items on the bill"),
        ),
        optionalProperties = listOf(
            "paymentMode", "ewayBillNumber", "deliveryNote", "vehicleNumber",
            "buyerAddress", "buyerCityPin", "buyerGstin", "buyerState", "buyerMobile",
            "consigneeName", "consigneeAddress", "consigneeState",
            "buyerOrderNo", "buyerOrderDate", "dispatchDocNo", "deliveryNoteDate",
            "dispatchedThrough", "destination", "termsOfDelivery",
        ),
    )

    private val batchResponseSchema = Schema.obj(
        properties = mapOf(
            "invoices" to Schema.array(
                items = invoiceObjectSchema,
                description = "Extracted invoices from the provided document, image, or text",
            ),
        ),
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = batchResponseSchema
            },
        )
    }

    suspend fun extractFromImageUri(
        context: Context,
        uri: Uri,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1600)
                ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image: $fileName"))

            val prompt = buildExtractionPrompt(sellerState, defaultBillType)
            val response = withTimeout(60_000L) {
                model.generateContent(
                    content {
                        image(bitmap)
                        text(prompt)
                    },
                )
            }
            bitmap.recycle()

            val jsonText = response.text ?: throw IllegalStateException("AI returned empty response for $fileName")
            val drafts = parseAiBatchJson(jsonText, fileName, "IMAGE_AI", sellerState, defaultBillType)
            if (drafts.isEmpty()) {
                Result.failure(IllegalStateException("No invoice fields detected in $fileName"))
            } else {
                Result.success(drafts)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image extraction timed out for $fileName", e)
            Result.failure(Exception("Scanning $fileName timed out after 60s. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image extraction failed for $fileName", e)
            Result.failure(e)
        }
    }

    suspend fun extractFromPdfUri(
        context: Context,
        uri: Uri,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        try {
            val bitmaps = renderPdfPagesToBitmaps(context, uri, maxPages = 5)
            if (bitmaps.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Could not render PDF pages for $fileName"))
            }

            val allDrafts = mutableListOf<BulkBillDraft>()
            val prompt = buildExtractionPrompt(sellerState, defaultBillType)

            try {
                // Send up to 5 PDF pages in one multimodal call to handle multi-page or multi-bill PDFs
                val response = withTimeout(60_000L) {
                    model.generateContent(
                        content {
                            bitmaps.forEach { pageBmp -> image(pageBmp) }
                            text(prompt)
                        },
                    )
                }
                val jsonText = response.text ?: throw IllegalStateException("AI returned empty response for $fileName")
                allDrafts.addAll(parseAiBatchJson(jsonText, fileName, "PDF_AI", sellerState, defaultBillType))
            } finally {
                bitmaps.forEach { it.recycle() }
            }

            if (allDrafts.isEmpty()) {
                Result.failure(IllegalStateException("No invoices detected in PDF $fileName"))
            } else {
                Result.success(allDrafts)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "PDF extraction timed out for $fileName", e)
            Result.failure(Exception("PDF scan for $fileName timed out after 60s. Try fewer pages."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PDF extraction failed for $fileName", e)
            Result.failure(e)
        }
    }

    suspend fun extractFromArbitraryText(
        rawText: String,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        try {
            val trimmed = rawText.trim().take(24_000)
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No bill text provided."))
            }
            val prompt = buildExtractionPrompt(sellerState, defaultBillType) + "\n\nRAW BILL DATA:\n$trimmed"
            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            val jsonText = response.text ?: throw IllegalStateException("AI returned empty response.")
            val drafts = parseAiBatchJson(jsonText, fileName, "TEXT_AI", sellerState, defaultBillType)
            if (drafts.isEmpty()) {
                Result.failure(IllegalStateException("Could not find any invoices in the supplied text."))
            } else {
                Result.success(drafts)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Text AI extraction timed out", e)
            Result.failure(Exception("AI bill parsing timed out after 60s. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Text AI extraction failed", e)
            Result.failure(e)
        }
    }

    private fun buildExtractionPrompt(sellerState: String, defaultBillType: BillType): String = """
        Extract every Indian GST Tax Invoice or commercial bill found in the input into structured JSON.
        Seller home state is "$sellerState". Default billType is "${defaultBillType.name}" unless clearly marked as a Purchase Bill or Sale Invoice.
        Capture EVERY visible field accurately:
        - invoiceNumber, invoiceDate (dd/MM/yyyy), ewayBillNumber, paymentMode, deliveryNote, vehicleNumber
        - Buyer (Bill To): buyerName, buyerAddress, buyerCityPin, buyerGstin, buyerState, buyerMobile
        - Consignee (Ship To): consigneeName, consigneeAddress, consigneeState
        - Dispatch details: buyerOrderNo, buyerOrderDate, dispatchDocNo, deliveryNoteDate, dispatchedThrough, destination, termsOfDelivery
        - Line items: description (goods name without row numbering), hsnSac, quantity (keep exact decimals like 43.995), unit (TON, KG, PCS, etc.), rate (unit rate before tax), gstRate (total GST percentage like 5 for IGST 5% or 2.5+2.5 CGST/SGST).
        - taxType: IGST if IGST is charged or inter-state; CGST_SGST if CGST+SGST is charged or intra-state; EXEMPT if 0% tax.
        Return empty strings for fields not present.
    """.trimIndent()

    private fun parseAiBatchJson(
        jsonString: String,
        fileName: String,
        sourceFormat: String,
        sellerState: String,
        defaultBillType: BillType,
    ): List<BulkBillDraft> {
        val root = JSONObject(jsonString)
        val arr = root.optJSONArray("invoices") ?: return emptyList()
        val results = mutableListOf<BulkBillDraft>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val itemsArr = obj.optJSONArray("items")
            val parsedItems = mutableListOf<InvoiceLineItem>()
            if (itemsArr != null) {
                for (j in 0 until itemsArr.length().coerceAtMost(50)) {
                    val itemObj = itemsArr.optJSONObject(j) ?: continue
                    val desc = itemObj.optString("description").trim()
                    if (desc.isEmpty()) continue
                    parsedItems.add(
                        InvoiceLineItem(
                            description = desc.take(150),
                            hsnSac = itemObj.optString("hsnSac").trim().take(20),
                            quantity = itemObj.optDouble("quantity", 1.0).let { if (it.isNaN() || it <= 0.0) 1.0 else it },
                            unit = itemObj.optString("unit", "PCS").trim().uppercase(Locale.US).ifBlank { "PCS" }.take(20),
                            rate = itemObj.optDouble("rate", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                            gstRate = itemObj.optDouble("gstRate", 0.0).let { if (it.isNaN()) 0.0 else it.coerceIn(0.0, 100.0) },
                        ),
                    )
                }
            }
            if (parsedItems.isEmpty()) {
                parsedItems.add(
                    InvoiceLineItem(description = "Goods / Material", quantity = 1.0, rate = 0.0, unit = "PCS", gstRate = 0.0),
                )
            }

            val buyerState = obj.optString("buyerState").trim().ifBlank { sellerState }
            val taxTypeStr = obj.optString("taxType").trim()
            val resolvedTaxType = if (taxTypeStr.isNotBlank()) {
                TaxType.fromRaw(taxTypeStr)
            } else {
                IndianGstCalculator.detectTaxType(sellerState, buyerState)
            }
            val rawBillType = obj.optString("billType").trim()
            val resolvedBillType = if (rawBillType.isNotBlank()) BillType.fromRaw(rawBillType) else defaultBillType

            val invoice = IndianGstCalculator.recalculateInvoice(
                Invoice(
                    invoiceNumber = obj.optString("invoiceNumber").trim().ifBlank { "SCAN-${i + 1}" }.take(50),
                    invoiceDate = obj.optString("invoiceDate").trim().ifBlank { IndianGstCalculator.todayFormatted() }.take(30),
                    billType = resolvedBillType.name,
                    paymentStatus = PaymentStatus.fromRaw(obj.optString("paymentStatus")).name,
                    paymentMode = obj.optString("paymentMode").trim().take(80),
                    source = InvoiceSource.BULK_AI.name,
                    ewayBillNumber = obj.optString("ewayBillNumber").trim().take(50),
                    deliveryNote = obj.optString("deliveryNote").trim().take(100),
                    vehicleNumber = obj.optString("vehicleNumber").trim().uppercase(Locale.US).take(40),
                    buyerName = obj.optString("buyerName").trim().ifBlank { "Scanned Party" }.take(150),
                    buyerAddress = obj.optString("buyerAddress").trim().take(400),
                    buyerCityPin = obj.optString("buyerCityPin").trim().take(150),
                    buyerGstin = obj.optString("buyerGstin").trim().uppercase(Locale.US).take(25),
                    buyerState = buyerState.take(100),
                    buyerMobile = obj.optString("buyerMobile").trim().take(30),
                    consigneeName = obj.optString("consigneeName").trim().take(150),
                    consigneeAddress = obj.optString("consigneeAddress").trim().take(400),
                    consigneeState = obj.optString("consigneeState").trim().take(100),
                    buyerOrderNo = obj.optString("buyerOrderNo").trim().take(60),
                    buyerOrderDate = obj.optString("buyerOrderDate").trim().take(30),
                    dispatchDocNo = obj.optString("dispatchDocNo").trim().take(60),
                    deliveryNoteDate = obj.optString("deliveryNoteDate").trim().take(30),
                    dispatchedThrough = obj.optString("dispatchedThrough").trim().take(100),
                    destination = obj.optString("destination").trim().take(150),
                    termsOfDelivery = obj.optString("termsOfDelivery").trim().take(200),
                    taxType = resolvedTaxType.name,
                    items = parsedItems,
                ),
            )
            results.add(
                BulkBillDraft(
                    localId = UUID.randomUUID().toString(),
                    fileName = fileName,
                    sourceFormat = sourceFormat,
                    invoice = invoice,
                ),
            )
        }
        return results
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSide <= 0) return null

        var sampleSize = 1
        while (maxSide / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    private fun renderPdfPagesToBitmaps(context: Context, uri: Uri, maxPages: Int): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return bitmaps
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(maxPages)
                for (index in 0 until count) {
                    renderer.openPage(index).use { page ->
                        val scale = 2
                        val width = (page.width * scale).coerceAtMost(1400)
                        val height = (page.height * scale).coerceAtMost(2000)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps.add(bitmap)
                    }
                }
            }
        }
        return bitmaps
    }
}
