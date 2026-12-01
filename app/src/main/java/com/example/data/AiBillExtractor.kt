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
import com.example.util.OfflineInvoiceTextParser
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private const val TAG = "AiBillExtractor"

/**
 * Extracts Indian GST Tax Invoices from any uploaded format:
 * - Bill Photos / Scans (JPEG, PNG, WebP)
 * - Single & Multi-page PDF Invoices (up to 60 pages via Android PdfRenderer)
 * - Tally XML / RedBill / WhatsApp / Excel / raw text files
 *
 * Uses Firebase AI Logic (gemini-3.8-flash) when Firebase is configured, and seamlessly falls back
 * to 100% on-device ML Kit OCR + OfflineInvoiceTextParser when running offline or in standalone APKs.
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

    private fun isFirebaseInitialized(): Boolean =
        runCatching { FirebaseApp.getInstance() }.isSuccess

    suspend fun extractFromImageUri(
        context: Context,
        uri: Uri,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        val bitmap = decodeScaledBitmap(context, uri, maxDimension = 1600)
            ?: return@withContext Result.failure(IllegalArgumentException("Could not decode image: $fileName"))

        try {
            if (isFirebaseInitialized()) {
                val aiAttempt = runCatching {
                    val prompt = buildExtractionPrompt(sellerState, defaultBillType)
                    val response = withTimeout(60_000L) {
                        model.generateContent(
                            content {
                                image(bitmap)
                                text(prompt)
                            },
                        )
                    }
                    val jsonText = response.text ?: throw IllegalStateException("AI returned empty response for $fileName")
                    parseAiBatchJson(jsonText, fileName, "IMAGE_AI", sellerState, defaultBillType)
                }
                val aiDrafts = aiAttempt.getOrNull()
                if (!aiDrafts.isNullOrEmpty()) {
                    return@withContext Result.success(aiDrafts)
                }
                aiAttempt.exceptionOrNull()?.let { err ->
                    if (err is CancellationException && err !is TimeoutCancellationException) throw err
                    Log.w(TAG, "Cloud AI image scan unavailable, falling back to on-device OCR: ${err.message}")
                }
            }

            // On-device offline ML Kit OCR + GST Invoice parser
            val ocrText = recognizeTextOnDevice(bitmap)
            val offlineDrafts = OfflineInvoiceTextParser.parseUnstructuredText(
                rawText = ocrText,
                fileName = fileName,
                sourceFormat = "IMAGE_OCR",
                sellerState = sellerState,
                defaultBillType = defaultBillType,
            )
            if (offlineDrafts.isEmpty()) {
                Result.failure(IllegalStateException("Could not detect clear bill fields in $fileName. Try a sharper bill photo."))
            } else {
                Result.success(offlineDrafts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image extraction failed for $fileName", e)
            Result.failure(Exception("Could not read $fileName: ${e.localizedMessage ?: "Unsupported image"}"))
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun extractFromPdfUri(
        context: Context,
        uri: Uri,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
        onProgress: (String) -> Unit = {},
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        try {
            val totalPages = countPdfPages(context, uri)
            if (totalPages <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Could not open PDF: $fileName"))
            }

            // Use Firebase AI Logic for short PDFs (<= 5 pages) when Firebase is configured
            if (isFirebaseInitialized() && totalPages <= 5) {
                val bitmaps = renderPdfPagesToBitmaps(context, uri, maxPages = 5)
                val aiAttempt = try {
                    runCatching {
                        val prompt = buildExtractionPrompt(sellerState, defaultBillType)
                        val response = withTimeout(60_000L) {
                            model.generateContent(
                                content {
                                    bitmaps.forEach { pageBmp -> image(pageBmp) }
                                    text(prompt)
                                },
                            )
                        }
                        val jsonText = response.text ?: throw IllegalStateException("AI returned empty response for $fileName")
                        parseAiBatchJson(jsonText, fileName, "PDF_AI", sellerState, defaultBillType)
                    }
                } finally {
                    bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                }

                val aiDrafts = aiAttempt.getOrNull()
                if (!aiDrafts.isNullOrEmpty()) {
                    return@withContext Result.success(aiDrafts)
                }
                aiAttempt.exceptionOrNull()?.let { err ->
                    if (err is CancellationException && err !is TimeoutCancellationException) throw err
                    Log.w(TAG, "Cloud AI PDF scan unavailable, falling back to on-device OCR: ${err.message}")
                }
            }

            // 100% On-device page-by-page ML Kit OCR (supports large multi-bill PDFs like 34-bill exports!)
            val maxPagesToScan = totalPages.coerceAtMost(60)
            val allDrafts = mutableListOf<BulkBillDraft>()
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@withContext Result.failure(IllegalArgumentException("Could not read PDF file: $fileName"))

            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    for (pageIdx in 0 until maxPagesToScan) {
                        onProgress("Reading page ${pageIdx + 1}/$maxPagesToScan of $fileName...")
                        val pageBitmap = renderSinglePdfPage(renderer, pageIdx)
                        val ocrText = try {
                            recognizeTextOnDevice(pageBitmap)
                        } finally {
                            if (!pageBitmap.isRecycled) pageBitmap.recycle()
                        }
                        if (ocrText.isNotBlank()) {
                            val pageDrafts = OfflineInvoiceTextParser.parseUnstructuredText(
                                rawText = ocrText,
                                fileName = fileName,
                                sourceFormat = "PDF_OCR",
                                sellerState = sellerState,
                                defaultBillType = defaultBillType,
                                pageIndex = pageIdx + 1,
                            )
                            allDrafts.addAll(pageDrafts)
                        }
                    }
                }
            }

            if (allDrafts.isEmpty()) {
                Result.failure(IllegalStateException("No readable invoice fields detected in $fileName"))
            } else {
                Result.success(allDrafts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PDF extraction failed for $fileName", e)
            Result.failure(Exception("Could not scan PDF $fileName: ${e.localizedMessage ?: "Unknown error"}"))
        }
    }

    suspend fun extractFromArbitraryText(
        rawText: String,
        fileName: String,
        sellerState: String,
        defaultBillType: BillType,
    ): Result<List<BulkBillDraft>> = withContext(Dispatchers.IO) {
        try {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No bill text provided."))
            }

            // Try Tally XML offline parser first (handles large tallybackup.txt files completely without 24k truncation!)
            if (OfflineInvoiceTextParser.looksLikeTallyXml(trimmed)) {
                val tallyDrafts = OfflineInvoiceTextParser.parseTallyXml(trimmed, fileName, sellerState, defaultBillType)
                if (tallyDrafts.isNotEmpty()) {
                    return@withContext Result.success(tallyDrafts)
                }
            }

            if (isFirebaseInitialized()) {
                val aiAttempt = runCatching {
                    val prompt = buildExtractionPrompt(sellerState, defaultBillType) + "\n\nRAW BILL DATA:\n${trimmed.take(24_000)}"
                    val response = withTimeout(60_000L) {
                        model.generateContent(prompt)
                    }
                    val jsonText = response.text ?: throw IllegalStateException("AI returned empty response.")
                    parseAiBatchJson(jsonText, fileName, "TEXT_AI", sellerState, defaultBillType)
                }
                val aiDrafts = aiAttempt.getOrNull()
                if (!aiDrafts.isNullOrEmpty()) {
                    return@withContext Result.success(aiDrafts)
                }
                aiAttempt.exceptionOrNull()?.let { err ->
                    if (err is CancellationException && err !is TimeoutCancellationException) throw err
                    Log.w(TAG, "Cloud AI text parse unavailable, falling back to offline parser: ${err.message}")
                }
            }

            // 100% On-device offline multi-bill text parser
            val offlineDrafts = OfflineInvoiceTextParser.parseUnstructuredText(
                rawText = trimmed,
                fileName = fileName,
                sourceFormat = "TEXT_OFFLINE",
                sellerState = sellerState,
                defaultBillType = defaultBillType,
            )
            if (offlineDrafts.isEmpty()) {
                Result.failure(
                    IllegalStateException(
                        "Could not recognize bill format in $fileName. Try CSV, Tally XML, JSON, PDF, or bill photos.",
                    ),
                )
            } else {
                Result.success(offlineDrafts)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Text extraction failed for $fileName", e)
            Result.failure(Exception("Could not parse $fileName: ${e.localizedMessage ?: "Unsupported format"}"))
        }
    }

    private suspend fun recognizeTextOnDevice(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val result: Text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            reconstructVisualRows(result)
        } finally {
            recognizer.close()
        }
    }

    /**
     * Reconstructs OCR output in visual reading rows (top-to-bottom, left-to-right within each row),
     * preserving GST invoice table columns much better than raw block order.
     */
    private fun reconstructVisualRows(visionText: Text): String {
        val allLines = visionText.textBlocks.flatMap { it.lines }
        if (allLines.isEmpty()) return visionText.text

        val sorted = allLines.sortedWith(
            compareBy<Text.Line> { it.boundingBox?.top ?: Int.MAX_VALUE }
                .thenBy { it.boundingBox?.left ?: Int.MAX_VALUE },
        )

        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in sorted) {
            val top = line.boundingBox?.top ?: 0
            val height = line.boundingBox?.height()?.coerceAtLeast(12) ?: 18
            val tolerance = (height * 0.6f).toInt().coerceIn(10, 28)

            val matchingRow = rows.lastOrNull { row ->
                val refTop = row.first().boundingBox?.top ?: 0
                kotlin.math.abs(top - refTop) <= tolerance
            }
            if (matchingRow != null) {
                matchingRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        return rows.joinToString("\n") { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .joinToString("  ") { it.text.trim() }
        }
    }

    private fun countPdfPages(context: Context, uri: Uri): Int {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return 0
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
        }
    }

    private fun renderSinglePdfPage(renderer: PdfRenderer, pageIndex: Int): Bitmap {
        return renderer.openPage(pageIndex).use { page ->
            val scale = 2
            val width = (page.width * scale).coerceIn(600, 1600)
            val height = (page.height * scale).coerceIn(800, 2200)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    /**
     * Quick single-invoice AI Auto-Fill from either a weighbridge/dharamkanta slip / bill photo
     * OR pasted WhatsApp order text (English / Hindi / Hinglish).
     * Uses Firebase AI Logic (gemini-3.8-flash) when available, with 100% on-device OCR/parser fallback.
     */
    suspend fun extractSingleOrderForAutoFill(
        context: Context,
        imageUri: Uri? = null,
        pastedText: String = "",
        sellerState: String,
        defaultBillType: BillType,
    ): Result<Invoice> = withContext(Dispatchers.IO) {
        val result = when {
            imageUri != null -> extractFromImageUri(
                context = context,
                uri = imageUri,
                fileName = "smart_scan_photo.jpg",
                sellerState = sellerState,
                defaultBillType = defaultBillType,
            )
            pastedText.isNotBlank() -> extractFromArbitraryText(
                rawText = pastedText,
                fileName = "whatsapp_order.txt",
                sellerState = sellerState,
                defaultBillType = defaultBillType,
            )
            else -> Result.failure(IllegalArgumentException("Please pick a photo or paste order text first."))
        }
        result.mapCatching { drafts ->
            val first = drafts.firstOrNull()?.invoice
                ?: throw IllegalStateException("No bill or order details could be extracted.")
            IndianGstCalculator.normalizeInvoice(first, sellerState = sellerState)
        }
    }

    private fun buildExtractionPrompt(sellerState: String, defaultBillType: BillType): String = """
        Extract every Indian GST Tax Invoice, weighbridge / dharamkanta weight slip, commercial bill, or WhatsApp order message (in English, Hindi, or Hinglish) found in the input into structured JSON.
        Seller home state is "$sellerState". Default billType is "${defaultBillType.name}" unless clearly marked as a Purchase Bill or Sale Invoice.
        Capture EVERY visible or mentioned field accurately:
        - invoiceNumber (leave empty if this is a weighbridge slip or WhatsApp order with no bill number), invoiceDate (dd/MM/yyyy), ewayBillNumber, paymentMode, deliveryNote, vehicleNumber (e.g. RJ32GD0192, UP16AB1234)
        - Buyer (Bill To): buyerName, buyerAddress, buyerCityPin, buyerGstin (15-char GSTIN if present), buyerState (infer from GSTIN prefix or address), buyerMobile
        - Consignee (Ship To): consigneeName, consigneeAddress, consigneeState (if no separate shipping address is given, copy buyerName, buyerAddress, buyerState)
        - Dispatch details: buyerOrderNo, buyerOrderDate, dispatchDocNo, deliveryNoteDate, dispatchedThrough, destination, termsOfDelivery
        - Line items:
          * description (goods name without row numbering, e.g. "20mm Grit", "Dust", "Rodi", "Cement")
          * hsnSac (e.g. 251710 if present)
          * quantity: CRITICAL — preserve the EXACT decimal weight in Tons/unit as a floating point number (e.g. "3.10 Ton" -> 3.1, "43.995 MT" -> 43.995, "18.450 Ton" -> 18.45). NEVER multiply decimals by 100 (e.g. never turn 3.10 into 310). If a weighbridge slip lists Net Weight in KG (e.g. 3100 kg or 18450 kg) and rate is per TON/MT, convert Net Weight to exact Tons (3.10 or 18.45) with unit "TON".
          * unit (TON, KG, QTL, PCS, BAG, MTR, CFT, NOS)
          * rate (unit rate before tax)
          * gstRate (total GST percentage like 5 for IGST 5% or 2.5+2.5 CGST/SGST, 12, 18, 28, or 0).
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
