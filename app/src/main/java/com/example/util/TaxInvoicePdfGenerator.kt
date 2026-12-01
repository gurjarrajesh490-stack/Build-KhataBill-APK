package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.model.BusinessProfile
import com.example.model.Invoice
import com.example.model.InvoiceTemplate
import com.example.model.PaymentStatus
import com.example.model.TaxType
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates A4 GST Tax Invoice PDFs styled according to the user's selected [InvoiceTemplate]:
 * - CLASSIC_GST: Authentic full-bordered Tally/Vyapar GST Tax Invoice grid
 * - SIMPLE: Minimalist ink-saving layout with thin dividers
 * - PROFESSIONAL: Executive Navy banner header with corporate table styling
 * - MODERN: Contemporary emerald & amber accent cards with bold total callouts
 */
object TaxInvoicePdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 28f

    fun generateAndSharePdf(
        context: Context,
        invoice: Invoice,
        profile: BusinessProfile,
        template: InvoiceTemplate = InvoiceTemplate.fromRaw(profile.invoiceTemplate),
    ): Result<File> = runCatching {
        val normalized = IndianGstCalculator.normalizeInvoice(invoice, sellerState = profile.state)
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeInvNo = normalized.invoiceNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "bill" }
        val pdfFile = File(exportDir, "Tax_Invoice_$safeInvNo.pdf")

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = doc.startPage(pageInfo)
        when (template) {
            InvoiceTemplate.CLASSIC_GST -> drawClassicGstInvoice(page.canvas, normalized, profile)
            InvoiceTemplate.SIMPLE -> drawStyledInvoice(page.canvas, normalized, profile, template)
            InvoiceTemplate.PROFESSIONAL -> drawStyledInvoice(page.canvas, normalized, profile, template)
            InvoiceTemplate.MODERN -> drawStyledInvoice(page.canvas, normalized, profile, template)
        }
        doc.finishPage(page)

        FileOutputStream(pdfFile).use { out ->
            doc.writeTo(out)
        }
        doc.close()

        shareFile(context, pdfFile, "application/pdf", "Share Tax Invoice #${normalized.invoiceNumber}")
        pdfFile
    }

    fun defaultBulkPdfFileName(partyLabel: String, billCount: Int): String {
        val safeParty = partyLabel
            .replace(Regex("[^a-zA-Z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "All_Parties" }
        val dateStamp = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        return "${safeParty}_Invoices_${dateStamp}.pdf"
    }

    fun generateAndShareBulkPdf(
        context: Context,
        invoices: List<Invoice>,
        profile: BusinessProfile,
        partyLabel: String = "All Parties",
        dateRangeLabel: String = "",
        template: InvoiceTemplate = InvoiceTemplate.fromRaw(profile.invoiceTemplate),
    ): Result<File> = runCatching {
        require(invoices.isNotEmpty()) { "Select at least one invoice to export." }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = defaultBulkPdfFileName(partyLabel, invoices.size)
        val pdfFile = File(exportDir, fileName)

        val doc = buildCombinedBulkPdf(
            invoices = invoices,
            profile = profile,
            partyLabel = partyLabel,
            dateRangeLabel = dateRangeLabel,
            template = template,
        )
        try {
            FileOutputStream(pdfFile).use { out ->
                doc.writeTo(out)
            }
        } finally {
            doc.close()
        }

        val title = if (invoices.size == 1) {
            "Share Tax Invoice #${invoices.first().invoiceNumber}"
        } else {
            "Share ${invoices.size} Bills — $partyLabel"
        }
        shareFile(context, pdfFile, "application/pdf", title)
        pdfFile
    }

    fun saveBulkPdfToUri(
        context: Context,
        uri: Uri,
        invoices: List<Invoice>,
        profile: BusinessProfile,
        partyLabel: String = "All Parties",
        dateRangeLabel: String = "",
        template: InvoiceTemplate = InvoiceTemplate.fromRaw(profile.invoiceTemplate),
    ): Result<Int> = runCatching {
        require(invoices.isNotEmpty()) { "Select at least one invoice to export." }
        val doc = buildCombinedBulkPdf(
            invoices = invoices,
            profile = profile,
            partyLabel = partyLabel,
            dateRangeLabel = dateRangeLabel,
            template = template,
        )
        try {
            val out = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Could not open selected destination file.")
            out.use { stream ->
                doc.writeTo(stream)
            }
        } finally {
            doc.close()
        }
        invoices.size
    }

    private fun buildCombinedBulkPdf(
        invoices: List<Invoice>,
        profile: BusinessProfile,
        partyLabel: String,
        dateRangeLabel: String,
        template: InvoiceTemplate,
    ): PdfDocument {
        val doc = PdfDocument()
        var pageNumber = 1

        // For 2+ selected bills, prepend a clean Party-Wise Bill Statement summary page (paginated if > 24 rows)
        if (invoices.size >= 2) {
            pageNumber = drawPartyStatementCoverPages(
                doc = doc,
                startPageNumber = pageNumber,
                invoices = invoices,
                profile = profile,
                partyLabel = partyLabel,
                dateRangeLabel = dateRangeLabel,
            )
        }

        // Draw every selected invoice on its own crisp A4 page using the active template
        for (rawInvoice in invoices) {
            val normalized = IndianGstCalculator.normalizeInvoice(rawInvoice, sellerState = profile.state)
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber++).create()
            val page = doc.startPage(pageInfo)
            when (template) {
                InvoiceTemplate.CLASSIC_GST -> drawClassicGstInvoice(page.canvas, normalized, profile)
                InvoiceTemplate.SIMPLE -> drawStyledInvoice(page.canvas, normalized, profile, template)
                InvoiceTemplate.PROFESSIONAL -> drawStyledInvoice(page.canvas, normalized, profile, template)
                InvoiceTemplate.MODERN -> drawStyledInvoice(page.canvas, normalized, profile, template)
            }
            doc.finishPage(page)
        }

        return doc
    }

    private fun drawPartyStatementCoverPages(
        doc: PdfDocument,
        startPageNumber: Int,
        invoices: List<Invoice>,
        profile: BusinessProfile,
        partyLabel: String,
        dateRangeLabel: String,
    ): Int {
        val rowsPerPage = 24
        val chunks = invoices.chunked(rowsPerPage)
        var pageNum = startPageNumber

        val left = MARGIN
        val right = PAGE_WIDTH - MARGIN
        val navyBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#16324F")
            style = Paint.Style.FILL
        }
        val lightStripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F7FA")
            style = Paint.Style.FILL
        }
        val totalFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8F0FE")
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val whiteTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D6E4F0")
            textSize = 8.5f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerPaint).apply { textAlign = Paint.Align.RIGHT }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldRightPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 8.0f
        }
        val bodyRightPaint = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 7.6f
        }

        val totalTaxable = invoices.sumOf { it.taxableValue }
        val totalGst = invoices.sumOf { it.totalTax }
        val totalGrand = invoices.sumOf { it.grandTotal }
        val paidTotal = invoices.filter { it.paymentStatus == PaymentStatus.PAID.name }.sumOf { it.grandTotal }
        val unpaidTotal = (totalGrand - paidTotal).coerceAtLeast(0.0)

        var runningSerial = 1
        chunks.forEachIndexed { chunkIndex, chunk ->
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum++).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            // Top Banner
            var y = MARGIN
            val bannerHeight = 68f
            canvas.drawRect(left, y, right, y + bannerHeight, navyBg)
            val company = profile.companyName.ifBlank { "KHATABILL" }.uppercase(Locale.US)
            canvas.drawText(company, left + 12f, y + 22f, whiteTitlePaint)
            val subtitle = buildString {
                append("PARTY BILL STATEMENT")
                if (profile.gstin.isNotBlank()) append("  •  GSTIN: ${profile.gstin}")
            }
            canvas.drawText(subtitle, left + 12f, y + 38f, whiteSubPaint)
            val filterLine = buildString {
                append("Party: $partyLabel")
                if (dateRangeLabel.isNotBlank()) append("  •  Period: $dateRangeLabel")
                append("  •  Total Bills: ${invoices.size}")
                if (chunks.size > 1) append("  (Summary ${chunkIndex + 1}/${chunks.size})")
            }
            canvas.drawText(filterLine, left + 12f, y + 54f, whiteSubPaint)

            y += bannerHeight + 12f

            // Summary KPI Strip on first cover page
            if (chunkIndex == 0) {
                val stripHeight = 40f
                val cardGap = 8f
                val cardW = (right - left - cardGap * 2) / 3f
                val kpis = listOf(
                    Triple("TOTAL AMOUNT", IndianGstCalculator.formatIndianCurrency(totalGrand), "${invoices.size} Selected Bills"),
                    Triple("TOTAL GST", IndianGstCalculator.formatIndianCurrency(totalGst), "Taxable: ${IndianGstCalculator.formatIndianCurrency(totalTaxable)}"),
                    Triple("BALANCE DUE", IndianGstCalculator.formatIndianCurrency(unpaidTotal), "Paid: ${IndianGstCalculator.formatIndianCurrency(paidTotal)}"),
                )
                kpis.forEachIndexed { idx, (label, value, sub) ->
                    val cx = left + idx * (cardW + cardGap)
                    canvas.drawRect(cx, y, cx + cardW, y + stripHeight, lightStripe)
                    canvas.drawRect(cx, y, cx + cardW, y + stripHeight, borderPaint)
                    canvas.drawText(label, cx + 8f, y + 12f, mutedPaint)
                    canvas.drawText(value, cx + 8f, y + 25f, boldPaint)
                    canvas.drawText(sub, cx + 8f, y + 35f, mutedPaint)
                }
                y += stripHeight + 12f
            }

            // Table Header
            val colSn = left + 6f
            val colInv = left + 30f
            val colDate = left + 106f
            val colParty = left + 168f
            val colTaxable = right - 178f
            val colGst = right - 114f
            val colTotal = right - 44f
            val colStatus = right - 6f

            val headerH = 22f
            canvas.drawRect(left, y, right, y + headerH, navyBg)
            canvas.drawText("#", colSn, y + 14f, headerPaint)
            canvas.drawText("Invoice No", colInv, y + 14f, headerPaint)
            canvas.drawText("Date", colDate, y + 14f, headerPaint)
            canvas.drawText("Buyer / Party", colParty, y + 14f, headerPaint)
            canvas.drawText("Taxable", colTaxable, y + 14f, headerRightPaint)
            canvas.drawText("GST", colGst, y + 14f, headerRightPaint)
            canvas.drawText("Total", colTotal, y + 14f, headerRightPaint)
            canvas.drawText("Status", colStatus, y + 14f, headerRightPaint)
            y += headerH

            // Table Rows
            val rowH = 22f
            chunk.forEachIndexed { idx, inv ->
                if (idx % 2 == 1) {
                    canvas.drawRect(left, y, right, y + rowH, lightStripe)
                }
                canvas.drawRect(left, y, right, y + rowH, borderPaint)

                val invNoText = inv.invoiceNumber.take(14)
                val partyText = inv.buyerName.take(26)
                canvas.drawText("${runningSerial++}", colSn, y + 14f, bodyPaint)
                canvas.drawText(invNoText, colInv, y + 14f, boldPaint)
                canvas.drawText(inv.invoiceDate.take(10), colDate, y + 14f, bodyPaint)
                canvas.drawText(partyText, colParty, y + 14f, bodyPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", inv.taxableValue), colTaxable, y + 14f, bodyRightPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", inv.totalTax), colGst, y + 14f, bodyRightPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", inv.grandTotal), colTotal, y + 14f, boldRightPaint)
                canvas.drawText(inv.paymentStatus.take(7), colStatus, y + 14f, bodyRightPaint)
                y += rowH
            }

            // Grand Total Row on last cover page
            if (chunkIndex == chunks.lastIndex) {
                val totalH = 25f
                canvas.drawRect(left, y, right, y + totalH, totalFill)
                canvas.drawRect(left, y, right, y + totalH, borderPaint)
                canvas.drawText("GRAND TOTAL (${invoices.size} Bills)", colInv, y + 16f, boldPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", totalTaxable), colTaxable, y + 16f, boldRightPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", totalGst), colGst, y + 16f, boldRightPaint)
                canvas.drawText(String.format(Locale.US, "%.2f", totalGrand), colTotal, y + 16f, boldRightPaint)
                y += totalH + 10f
                canvas.drawText(
                    "Individual Tax Invoices follow on subsequent pages. Generated on ${IndianGstCalculator.todayFormatted()}.",
                    left,
                    y + 10f,
                    mutedPaint,
                )
            }

            doc.finishPage(page)
        }

        return pageNum
    }

    fun exportAndShareCsvTemplate(context: Context): Result<File> = runCatching {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val csvFile = File(exportDir, "KhataBill_Bulk_Upload_Template.csv")
        csvFile.writeText(BulkBillParser.sampleCsvTemplate())
        shareFile(context, csvFile, "text/csv", "Share Bulk Bill CSV Template")
        csvFile
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun decodeBase64Bitmap(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    // -------------------------------------------------------------------------
    // TEMPLATE 1: CLASSIC GST (Exact Tally / Boxed Indian Tax Invoice Grid)
    // -------------------------------------------------------------------------
    private fun drawClassicGstInvoice(canvas: Canvas, invoice: Invoice, profile: BusinessProfile) {
        val left = MARGIN
        val right = PAGE_WIDTH - MARGIN
        val contentWidth = right - left
        val midX = left + contentWidth * 0.56f
        val rightSplitX = midX + (right - midX) * 0.52f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldCenterPaint = Paint(boldPaint).apply { textAlign = Paint.Align.CENTER }
        val boldRightPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111111")
            textSize = 8.4f
        }
        val regularCenterPaint = Paint(regularPaint).apply { textAlign = Paint.Align.CENTER }
        val regularRightPaint = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#333333")
            textSize = 7.6f
        }

        canvas.drawColor(Color.WHITE)

        val heading = if (invoice.billType == "PURCHASE") "Purchase Bill" else "Tax Invoice"
        canvas.drawText(heading, PAGE_WIDTH / 2f, 38f, titlePaint)

        var y = 46f
        val headerHeight = 114f

        // --- SECTION 1: SELLER HEADER + INVOICE META ---
        canvas.drawRect(left, y, right, y + headerHeight, borderPaint)
        canvas.drawLine(midX, y, midX, y + headerHeight, borderPaint)
        canvas.drawLine(rightSplitX, y, rightSplitX, y + headerHeight, borderPaint)
        canvas.drawLine(midX, y + 32f, right, y + 32f, borderPaint)

        val logoBitmap = decodeBase64Bitmap(profile.logoBase64)
        val sellerTextCenterX = if (logoBitmap != null) {
            canvas.drawBitmap(logoBitmap, null, RectF(left + 6f, y + 12f, left + 78f, y + 84f), null)
            left + 84f + (midX - (left + 84f)) / 2f
        } else {
            left + (midX - left) / 2f
        }

        var sy = y + 16f
        val companyName = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase()
        canvas.drawText(companyName.take(36), sellerTextCenterX, sy, boldCenterPaint)
        sy += 12f
        if (profile.address.isNotBlank()) {
            val wrapped = wrapText(profile.address, regularPaint, (midX - left) - if (logoBitmap != null) 92f else 18f)
            wrapped.take(3).forEach { line ->
                canvas.drawText(line, sellerTextCenterX, sy, regularCenterPaint)
                sy += 10f
            }
        }
        if (profile.city.isNotBlank()) {
            canvas.drawText("City: ${profile.city}", sellerTextCenterX, sy, regularCenterPaint)
            sy += 10f
        }
        if (profile.state.isNotBlank()) {
            val sellerStateCode = IndianGstCalculator.formatStateWithCode(profile.state, profile.gstin)
            canvas.drawText("State : $sellerStateCode", sellerTextCenterX, sy, regularCenterPaint)
            sy += 10f
        }
        if (profile.email.isNotBlank()) {
            smallPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Email: ${profile.email}", sellerTextCenterX, sy, smallPaint)
            smallPaint.textAlign = Paint.Align.LEFT
            sy += 10f
        }
        if (profile.gstin.isNotBlank()) {
            canvas.drawText("GSTIN: ${profile.gstin}", sellerTextCenterX, sy, boldCenterPaint)
            sy += 10f
        }
        if (profile.mobile.isNotBlank()) {
            canvas.drawText("Mobile : ${profile.mobile}", sellerTextCenterX, sy, boldCenterPaint)
        }

        canvas.drawText("Invoice No:", midX + 6f, y + 13f, regularPaint)
        canvas.drawText(invoice.invoiceNumber, midX + 6f, y + 26f, boldPaint)
        canvas.drawText("Dated", rightSplitX + 6f, y + 13f, regularPaint)
        canvas.drawText(invoice.invoiceDate, rightSplitX + 6f, y + 26f, boldPaint)

        canvas.drawText("Eway Bill Number", midX + 6f, y + 46f, regularPaint)
        canvas.drawText(invoice.ewayBillNumber, rightSplitX + 6f, y + 46f, regularPaint)

        canvas.drawText("Mode/Terms of Payment", midX + 6f, y + 66f, regularPaint)
        canvas.drawText(invoice.paymentMode, rightSplitX + 6f, y + 66f, regularPaint)

        canvas.drawText("Delivery Note", midX + 6f, y + 86f, regularPaint)
        canvas.drawText(invoice.deliveryNote, rightSplitX + 6f, y + 86f, regularPaint)

        canvas.drawText("Vehicle Number: ${invoice.vehicleNumber}", midX + 6f, y + 104f, boldPaint)

        y += headerHeight

        // --- SECTION 2: BUYER / CONSIGNEE & DISPATCH DETAILS ---
        val partyHeight = 148f
        canvas.drawRect(left, y, right, y + partyHeight, borderPaint)
        canvas.drawLine(midX, y, midX, y + partyHeight, borderPaint)

        val buyerStateFormatted = IndianGstCalculator.formatStateWithCode(invoice.buyerState, invoice.buyerGstin)
        val shipName = IndianGstCalculator.resolveShippingName(invoice)
        val shipAddr = IndianGstCalculator.resolveShippingAddress(invoice)
        val placeOfSupply = IndianGstCalculator.resolvePlaceOfSupply(invoice, profile.state)

        var py = y + 13f
        canvas.drawText("Buyer (Bill To)", left + 6f, py, smallPaint)
        py += 11f
        canvas.drawText(invoice.buyerName.take(40), left + 6f, py, boldPaint)
        py += 10f
        if (invoice.buyerAddress.isNotBlank()) {
            wrapText(invoice.buyerAddress, regularPaint, midX - left - 14f).take(2).forEach {
                canvas.drawText(it, left + 6f, py, regularPaint)
                py += 9.5f
            }
        }
        if (invoice.buyerCityPin.isNotBlank()) {
            canvas.drawText(invoice.buyerCityPin, left + 6f, py, regularPaint)
            py += 9.5f
        }
        if (invoice.buyerGstin.isNotBlank()) {
            canvas.drawText("GSTIN: ${invoice.buyerGstin}", left + 6f, py, boldPaint)
            py += 9.5f
        }
        if (buyerStateFormatted.isNotBlank()) {
            canvas.drawText("State: $buyerStateFormatted", left + 6f, py, regularPaint)
            py += 9.5f
        }
        if (invoice.buyerMobile.isNotBlank()) {
            canvas.drawText("Mobile: ${invoice.buyerMobile}", left + 6f, py, regularPaint)
            py += 10.5f
        }
        canvas.drawText("Shipped To / Consignee", left + 6f, py, smallPaint)
        py += 10.5f
        canvas.drawText(shipName.take(40), left + 6f, py, boldPaint)
        py += 9.5f
        if (shipAddr.isNotBlank()) {
            wrapText(shipAddr, regularPaint, midX - left - 14f).take(2).forEach {
                canvas.drawText(it, left + 6f, py, regularPaint)
                py += 9.5f
            }
        }
        if (placeOfSupply.isNotBlank() && py <= y + partyHeight - 4f) {
            canvas.drawText("Place of Supply: $placeOfSupply", left + 6f, py, regularPaint)
        }

        val col2X = midX + (right - midX) * 0.50f
        canvas.drawText("Place of Supply", midX + 6f, y + 16f, smallPaint)
        canvas.drawText(placeOfSupply.ifBlank { "-" }, midX + 6f, y + 27f, boldPaint)
        canvas.drawText("Buyer's Order No.", col2X, y + 16f, smallPaint)
        canvas.drawText(invoice.buyerOrderNo, col2X, y + 27f, regularPaint)

        canvas.drawText("Dispatched Document No.", midX + 6f, y + 46f, smallPaint)
        canvas.drawText(invoice.dispatchDocNo, midX + 6f, y + 57f, regularPaint)
        canvas.drawText("Delivery Note Date", col2X, y + 46f, smallPaint)
        canvas.drawText(invoice.deliveryNoteDate, col2X, y + 57f, regularPaint)

        canvas.drawText("Dispatched through", midX + 6f, y + 76f, smallPaint)
        canvas.drawText(invoice.dispatchedThrough, midX + 6f, y + 87f, regularPaint)
        canvas.drawText("Destination", col2X, y + 76f, smallPaint)
        canvas.drawText(invoice.destination, col2X, y + 87f, regularPaint)

        canvas.drawText("Terms of Delivery", midX + 6f, y + 106f, smallPaint)
        canvas.drawText(invoice.termsOfDelivery, midX + 6f, y + 117f, regularPaint)

        y += partyHeight

        // --- SECTION 3: GOODS LINE ITEMS TABLE ---
        val colSr = left + 28f
        val colDesc = left + 230f
        val colHsn = left + 305f
        val colQty = left + 370f
        val colRate = left + 432f
        val colPer = left + 468f

        val tableHeaderH = 22f
        val tableBodyH = 175f
        val tableTotalH = 22f
        val tableTotalHeight = tableHeaderH + tableBodyH + tableTotalH

        canvas.drawRect(left, y, right, y + tableTotalHeight, borderPaint)
        canvas.drawLine(left, y + tableHeaderH, right, y + tableHeaderH, borderPaint)
        canvas.drawLine(left, y + tableHeaderH + tableBodyH, right, y + tableHeaderH + tableBodyH, borderPaint)

        listOf(colSr, colDesc, colHsn, colQty, colRate, colPer).forEach { cx ->
            val endY = if (cx == colSr || cx == colDesc || cx == colPer) {
                y + tableHeaderH + tableBodyH
            } else {
                y + tableTotalHeight
            }
            canvas.drawLine(cx, y, cx, endY, borderPaint)
        }

        val hy = y + 15f
        canvas.drawText("Sr.", left + 14f, hy, boldCenterPaint)
        canvas.drawText("Description of Goods", (colSr + colDesc) / 2f, hy, boldCenterPaint)
        canvas.drawText("HSN/SAC", (colDesc + colHsn) / 2f, hy, boldCenterPaint)
        canvas.drawText("Qty", (colHsn + colQty) / 2f, hy, boldCenterPaint)
        canvas.drawText("Rate", (colQty + colRate) / 2f, hy, boldCenterPaint)
        canvas.drawText("per", (colRate + colPer) / 2f, hy, boldCenterPaint)
        canvas.drawText("Amount", (colPer + right) / 2f, hy, boldCenterPaint)

        var rowY = y + tableHeaderH + 16f
        invoice.items.take(8).forEachIndexed { idx, item ->
            canvas.drawText("${idx + 1}.", left + 8f, rowY, regularPaint)
            canvas.drawText(item.description.take(36), colSr + 6f, rowY, regularPaint)
            canvas.drawText(item.hsnSac, (colDesc + colHsn) / 2f, rowY, regularCenterPaint)
            canvas.drawText(IndianGstCalculator.formatQtyFixed3(item.quantity), colQty - 5f, rowY, regularRightPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(item.rate, false), colRate - 5f, rowY, regularRightPaint)
            canvas.drawText(item.unit, (colRate + colPer) / 2f, rowY, regularCenterPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(item.taxableAmount, false), right - 5f, rowY, regularRightPaint)
            rowY += 15f
        }

        val taxSummaryStartY = y + tableHeaderH + tableBodyH - 54f
        canvas.drawText("Taxable Value", colRate - 5f, taxSummaryStartY, regularRightPaint)
        canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.taxableValue, false), right - 5f, taxSummaryStartY, regularRightPaint)

        val taxType = TaxType.fromRaw(invoice.taxType)
        var ty = taxSummaryStartY + 14f
        when (taxType) {
            TaxType.IGST -> {
                val pct = invoice.items.firstOrNull()?.gstRate?.toInt() ?: 0
                canvas.drawText("IGST @ $pct%", colRate - 5f, ty, regularRightPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.igstAmount, false), right - 5f, ty, regularRightPaint)
                ty += 14f
            }
            TaxType.CGST_SGST -> {
                val halfPct = (invoice.items.firstOrNull()?.gstRate ?: 0.0) / 2.0
                canvas.drawText("CGST @ $halfPct%", colRate - 5f, ty, regularRightPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.cgstAmount, false), right - 5f, ty, regularRightPaint)
                ty += 12f
                canvas.drawText("SGST @ $halfPct%", colRate - 5f, ty, regularRightPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.sgstAmount, false), right - 5f, ty, regularRightPaint)
                ty += 12f
            }
            TaxType.EXEMPT -> {
                canvas.drawText("GST Exempt", colRate - 5f, ty, regularRightPaint)
                canvas.drawText("0.00", right - 5f, ty, regularRightPaint)
                ty += 14f
            }
        }
        canvas.drawText("Round Off", colRate - 5f, ty, regularRightPaint)
        canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.roundOff, false), right - 5f, ty, regularRightPaint)

        val totalRowY = y + tableHeaderH + tableBodyH + 15f
        canvas.drawText("Total", colHsn - 8f, totalRowY, boldRightPaint)
        canvas.drawText(IndianGstCalculator.formatQtyFixed3(invoice.totalQty), colQty - 5f, totalRowY, boldRightPaint)
        canvas.drawText(IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, false), right - 5f, totalRowY, boldRightPaint)

        y += tableTotalHeight

        // --- SECTION 4: AMOUNT IN WORDS + HSN SUMMARY ---
        val hsnSummaries = IndianGstCalculator.buildHsnSummaries(invoice)
        val wordsAndHsnH = 98f
        canvas.drawRect(left, y, right, y + wordsAndHsnH, borderPaint)

        canvas.drawText("Amount Chargeable (in words)", left + 6f, y + 14f, smallPaint)
        canvas.drawText(
            invoice.amountInWords.ifBlank { IndianGstCalculator.amountToIndianRupeesWords(invoice.grandTotal) },
            left + 6f,
            y + 28f,
            boldPaint,
        )

        val hsnHeaderY = y + 52f
        canvas.drawText("HSN/SAC", left + 6f, hsnHeaderY, boldPaint)
        canvas.drawText("Taxable Value", left + 82f, hsnHeaderY, boldPaint)
        canvas.drawText("Tax Rate", left + 175f, hsnHeaderY, boldPaint)
        canvas.drawText("Tax Amount", left + 260f, hsnHeaderY, boldPaint)
        canvas.drawText("Total Tax", left + 350f, hsnHeaderY, boldPaint)

        var hsnRowY = hsnHeaderY + 14f
        hsnSummaries.take(3).forEach { row ->
            val rateLabel = when (row.taxType) {
                TaxType.IGST -> "IGST ${row.gstRate.toInt()}%"
                TaxType.CGST_SGST -> "CGST+SGST ${row.gstRate.toInt()}%"
                TaxType.EXEMPT -> "0%"
            }
            canvas.drawText(row.hsnSac, left + 6f, hsnRowY, regularPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.taxableValue, false), left + 82f, hsnRowY, regularPaint)
            canvas.drawText(rateLabel, left + 175f, hsnRowY, regularPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), left + 260f, hsnRowY, regularPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), left + 350f, hsnRowY, regularPaint)
            hsnRowY += 12f
        }

        y += wordsAndHsnH

        // --- SECTION 5: BANK DETAILS ---
        val bankHeight = 62f
        canvas.drawRect(left, y, right, y + bankHeight, borderPaint)
        canvas.drawText("Our Bank: ${profile.bankName}", left + 8f, y + 15f, boldPaint)
        canvas.drawText("Account No.: ${profile.accountNo}", left + 8f, y + 28f, regularPaint)
        canvas.drawText("IFSC Code: ${profile.ifscCode}", left + 8f, y + 41f, regularPaint)
        canvas.drawText("PAN Card No.: ${profile.panNo}", left + 8f, y + 54f, regularPaint)

        y += bankHeight

        // --- SECTION 6: DECLARATION + SIGNATORY ---
        val footerHeight = 76f
        val sigSplitX = left + contentWidth * 0.66f
        canvas.drawRect(left, y, right, y + footerHeight, borderPaint)
        canvas.drawLine(sigSplitX, y, sigSplitX, y + footerHeight, borderPaint)

        canvas.drawText("Declaration", left + 8f, y + 15f, boldPaint)
        val decl = profile.declaration.ifBlank { BusinessProfile.DEFAULT_DECLARATION }
        var dy = y + 28f
        wrapText(decl, smallPaint, sigSplitX - left - 16f).take(3).forEach {
            canvas.drawText(it, left + 8f, dy, smallPaint)
            dy += 10f
        }

        val sigCenterX = (sigSplitX + right) / 2f
        canvas.drawText("For ${companyName.take(28)}", sigCenterX, y + 15f, boldCenterPaint)

        val sigBitmap = decodeBase64Bitmap(profile.signatureBase64)
        if (sigBitmap != null) {
            canvas.drawBitmap(sigBitmap, null, RectF(sigSplitX + 26f, y + 20f, right - 26f, y + 54f), null)
        }
        canvas.drawText(
            profile.signatoryName.ifBlank { "Authorised Signatory" },
            sigCenterX,
            y + footerHeight - 10f,
            regularCenterPaint,
        )

        smallPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("This is computer generated Invoice", PAGE_WIDTH / 2f, y + footerHeight + 16f, smallPaint)
    }

    // -------------------------------------------------------------------------
    // TEMPLATES 2, 3, 4: SIMPLE, PROFESSIONAL, MODERN
    // -------------------------------------------------------------------------
    private fun drawStyledInvoice(
        canvas: Canvas,
        invoice: Invoice,
        profile: BusinessProfile,
        template: InvoiceTemplate,
    ) {
        val left = MARGIN
        val right = PAGE_WIDTH - MARGIN
        val contentWidth = right - left

        val primaryHex = when (template) {
            InvoiceTemplate.SIMPLE -> "#1E293B"
            InvoiceTemplate.PROFESSIONAL -> "#0F2D52"
            InvoiceTemplate.MODERN -> "#0F766E"
            InvoiceTemplate.CLASSIC_GST -> "#1E293B"
        }
        val accentHex = when (template) {
            InvoiceTemplate.SIMPLE -> "#64748B"
            InvoiceTemplate.PROFESSIONAL -> "#C27803"
            InvoiceTemplate.MODERN -> "#D97706"
            InvoiceTemplate.CLASSIC_GST -> "#334155"
        }
        val tintHex = when (template) {
            InvoiceTemplate.SIMPLE -> "#F8FAFC"
            InvoiceTemplate.PROFESSIONAL -> "#EEF3F9"
            InvoiceTemplate.MODERN -> "#F0FDFA"
            InvoiceTemplate.CLASSIC_GST -> "#F1F5F9"
        }

        val primaryColor = Color.parseColor(primaryHex)
        val accentColor = Color.parseColor(accentHex)
        val tintColor = Color.parseColor(tintHex)
        val inkColor = Color.parseColor("#0F172A")
        val mutedColor = Color.parseColor("#475569")
        val lineColor = Color.parseColor("#CBD5E1")

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = lineColor
            strokeWidth = 0.9f
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (template == InvoiceTemplate.PROFESSIONAL) Color.WHITE else primaryColor
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val companyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (template == InvoiceTemplate.PROFESSIONAL) Color.WHITE else inkColor
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (template == InvoiceTemplate.PROFESSIONAL) Color.parseColor("#E2E8F0") else mutedColor
            textSize = 8.4f
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldRightPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val accentLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 8.6f
        }
        val regularRightPaint = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val regularCenterPaint = Paint(regularPaint).apply { textAlign = Paint.Align.CENTER }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 7.8f
        }

        canvas.drawColor(Color.WHITE)

        val heading = if (invoice.billType == "PURCHASE") "PURCHASE BILL" else "TAX INVOICE"
        val companyName = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase()
        val logoBitmap = decodeBase64Bitmap(profile.logoBase64)

        var y = MARGIN

        // --- HEADER BLOCK ---
        when (template) {
            InvoiceTemplate.PROFESSIONAL -> {
                // Full-width Navy Executive Header Banner
                fillPaint.color = primaryColor
                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 118f, fillPaint)
                fillPaint.color = accentColor
                canvas.drawRect(0f, 118f, PAGE_WIDTH.toFloat(), 122f, fillPaint)

                val textStartX = if (logoBitmap != null) {
                    canvas.drawBitmap(logoBitmap, null, RectF(left, 20f, left + 62f, 82f), null)
                    left + 74f
                } else {
                    left
                }
                canvas.drawText(companyName.take(36), textStartX, 34f, companyPaint)
                var hy = 48f
                if (profile.address.isNotBlank()) {
                    wrapText(profile.address, subHeaderPaint, 260f).take(2).forEach {
                        canvas.drawText(it, textStartX, hy, subHeaderPaint)
                        hy += 11f
                    }
                }
                val locLine = listOf(profile.city, profile.state).filter { it.isNotBlank() }.joinToString(", ")
                if (locLine.isNotBlank()) {
                    canvas.drawText(locLine, textStartX, hy, subHeaderPaint)
                    hy += 11f
                }
                val gstMob = listOf(
                    profile.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
                    profile.mobile.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
                ).filterNotNull().joinToString("  •  ")
                if (gstMob.isNotBlank()) {
                    canvas.drawText(gstMob, textStartX, hy, subHeaderPaint)
                }

                headingPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(heading, right, 38f, headingPaint)
                val metaWhite = Paint(subHeaderPaint).apply { textAlign = Paint.Align.RIGHT; textSize = 9f }
                val metaBoldWhite = Paint(companyPaint).apply { textAlign = Paint.Align.RIGHT; textSize = 10.5f }
                canvas.drawText("Invoice #${invoice.invoiceNumber}", right, 58f, metaBoldWhite)
                canvas.drawText("Date: ${invoice.invoiceDate}", right, 74f, metaWhite)
                if (invoice.vehicleNumber.isNotBlank()) {
                    canvas.drawText("Vehicle: ${invoice.vehicleNumber}", right, 89f, metaWhite)
                }
                if (invoice.ewayBillNumber.isNotBlank()) {
                    canvas.drawText("E-Way: ${invoice.ewayBillNumber}", right, 103f, metaWhite)
                }
                y = 138f
            }

            InvoiceTemplate.MODERN -> {
                // Top Emerald + Amber Accent Strip
                fillPaint.color = primaryColor
                canvas.drawRect(0f, 0f, PAGE_WIDTH * 0.72f, 10f, fillPaint)
                fillPaint.color = accentColor
                canvas.drawRect(PAGE_WIDTH * 0.72f, 0f, PAGE_WIDTH.toFloat(), 10f, fillPaint)

                y = 28f
                val textStartX = if (logoBitmap != null) {
                    canvas.drawBitmap(logoBitmap, null, RectF(left, y, left + 56f, y + 56f), null)
                    left + 68f
                } else {
                    left
                }
                canvas.drawText(companyName.take(36), textStartX, y + 15f, companyPaint)
                var hy = y + 29f
                if (profile.address.isNotBlank()) {
                    canvas.drawText(profile.address.take(54), textStartX, hy, subHeaderPaint)
                    hy += 11f
                }
                val loc = listOf(profile.city, profile.state).filter { it.isNotBlank() }.joinToString(", ")
                if (loc.isNotBlank()) {
                    canvas.drawText(loc, textStartX, hy, subHeaderPaint)
                    hy += 11f
                }
                val gstMob = listOf(
                    profile.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
                    profile.mobile.takeIf { it.isNotBlank() }?.let { "Mob: $it" },
                ).filterNotNull().joinToString(" • ")
                if (gstMob.isNotBlank()) {
                    canvas.drawText(gstMob, textStartX, hy, accentLabelPaint)
                }

                // Modern Right Pill Badge for Invoice # & Date
                fillPaint.color = tintColor
                val badgeRect = RectF(right - 175f, y - 4f, right, y + 66f)
                canvas.drawRoundRect(badgeRect, 10f, 10f, fillPaint)
                strokePaint.color = primaryColor
                canvas.drawRoundRect(badgeRect, 10f, 10f, strokePaint)
                strokePaint.color = lineColor

                headingPaint.textAlign = Paint.Align.RIGHT
                headingPaint.textSize = 14f
                canvas.drawText(heading, right - 10f, y + 16f, headingPaint)
                canvas.drawText("#${invoice.invoiceNumber}", right - 10f, y + 34f, boldRightPaint)
                canvas.drawText("Dated: ${invoice.invoiceDate}", right - 10f, y + 48f, regularRightPaint)
                if (invoice.vehicleNumber.isNotBlank()) {
                    canvas.drawText("Veh: ${invoice.vehicleNumber}", right - 10f, y + 60f, regularRightPaint)
                }
                y = 112f
            }

            else -> {
                // SIMPLE: Clean minimal header with thin horizontal rule
                val textStartX = if (logoBitmap != null) {
                    canvas.drawBitmap(logoBitmap, null, RectF(left, y, left + 52f, y + 52f), null)
                    left + 64f
                } else {
                    left
                }
                canvas.drawText(companyName.take(38), textStartX, y + 14f, companyPaint)
                var hy = y + 27f
                if (profile.address.isNotBlank()) {
                    canvas.drawText(profile.address.take(56), textStartX, hy, subHeaderPaint)
                    hy += 11f
                }
                val loc = listOf(profile.city, profile.state, profile.mobile.takeIf { it.isNotBlank() }?.let { "Ph: $it" })
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(" • ")
                if (loc.isNotBlank()) {
                    canvas.drawText(loc, textStartX, hy, subHeaderPaint)
                    hy += 11f
                }
                if (profile.gstin.isNotBlank()) {
                    canvas.drawText("GSTIN: ${profile.gstin}", textStartX, hy, boldPaint)
                }

                headingPaint.textAlign = Paint.Align.RIGHT
                headingPaint.textSize = 15f
                canvas.drawText(heading, right, y + 15f, headingPaint)
                canvas.drawText("Invoice No: ${invoice.invoiceNumber}", right, y + 32f, boldRightPaint)
                canvas.drawText("Date: ${invoice.invoiceDate}", right, y + 45f, regularRightPaint)
                if (invoice.vehicleNumber.isNotBlank()) {
                    canvas.drawText("Vehicle: ${invoice.vehicleNumber}", right, y + 57f, regularRightPaint)
                }

                y += 72f
                canvas.drawLine(left, y, right, y, strokePaint)
                y += 14f
            }
        }

        // --- BUYER / SHIP TO / DISPATCH BLOCK ---
        val partyCardTop = y
        val partyCardH = 104f
        if (template == InvoiceTemplate.MODERN) {
            fillPaint.color = Color.parseColor("#F8FAFC")
            canvas.drawRoundRect(RectF(left, partyCardTop, left + contentWidth * 0.49f, partyCardTop + partyCardH), 8f, 8f, fillPaint)
            canvas.drawRoundRect(RectF(left + contentWidth * 0.51f, partyCardTop, right, partyCardTop + partyCardH), 8f, 8f, fillPaint)
        } else if (template == InvoiceTemplate.PROFESSIONAL) {
            fillPaint.color = tintColor
            canvas.drawRect(left, partyCardTop, right, partyCardTop + partyCardH, fillPaint)
            canvas.drawRect(left, partyCardTop, right, partyCardTop + partyCardH, strokePaint)
        }

        val styledBuyerState = IndianGstCalculator.formatStateWithCode(invoice.buyerState, invoice.buyerGstin)
        val styledShipName = IndianGstCalculator.resolveShippingName(invoice)
        val styledShipAddr = IndianGstCalculator.resolveShippingAddress(invoice)
        val styledPlaceOfSupply = IndianGstCalculator.resolvePlaceOfSupply(invoice, profile.state)

        var by = partyCardTop + 14f
        canvas.drawText("BILL TO (BUYER)", left + 8f, by, accentLabelPaint)
        by += 13f
        canvas.drawText(invoice.buyerName.take(40), left + 8f, by, boldPaint)
        by += 11f
        if (invoice.buyerAddress.isNotBlank()) {
            wrapText(invoice.buyerAddress, regularPaint, contentWidth * 0.45f).take(2).forEach {
                canvas.drawText(it, left + 8f, by, regularPaint)
                by += 10f
            }
        }
        val buyerLoc = listOf(invoice.buyerCityPin, styledBuyerState).filter { it.isNotBlank() }.joinToString(", ")
        if (buyerLoc.isNotBlank()) {
            canvas.drawText(buyerLoc.take(46), left + 8f, by, regularPaint)
            by += 10f
        }
        val buyerContact = listOf(
            invoice.buyerGstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
            invoice.buyerMobile.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
        ).filterNotNull().joinToString(" • ")
        if (buyerContact.isNotBlank()) {
            canvas.drawText(buyerContact, left + 8f, by, smallPaint)
        }

        // Right column: Shipped To / Consignee & Place of Supply
        val rx = left + contentWidth * 0.53f
        var sy = partyCardTop + 14f
        canvas.drawText("SHIPPED TO / CONSIGNEE", rx, sy, accentLabelPaint)
        sy += 13f
        canvas.drawText(styledShipName.take(38), rx, sy, boldPaint)
        sy += 11f
        if (styledShipAddr.isNotBlank()) {
            wrapText(styledShipAddr, regularPaint, contentWidth * 0.44f).take(2).forEach {
                canvas.drawText(it, rx, sy, regularPaint)
                sy += 10f
            }
        }
        val metaLines = listOfNotNull(
            styledPlaceOfSupply.takeIf { it.isNotBlank() }?.let { "Place of Supply: $it" },
            invoice.paymentMode.takeIf { it.isNotBlank() }?.let { "Payment Terms: $it" },
            invoice.ewayBillNumber.takeIf { it.isNotBlank() }?.let { "E-Way Bill: $it" },
            invoice.destination.takeIf { it.isNotBlank() }?.let { "Destination: $it" },
        )
        metaLines.take(3).forEach {
            canvas.drawText(it.take(44), rx, sy, smallPaint)
            sy += 10f
        }

        y = partyCardTop + partyCardH + 14f

        // --- ITEMS TABLE ---
        val colDesc = left + 24f
        val colHsn = left + 232f
        val colQty = left + 305f
        val colRate = left + 372f
        val colUnit = left + 432f
        val tableHeaderH = 24f

        when (template) {
            InvoiceTemplate.PROFESSIONAL, InvoiceTemplate.MODERN -> {
                fillPaint.color = primaryColor
                if (template == InvoiceTemplate.MODERN) {
                    canvas.drawRoundRect(RectF(left, y, right, y + tableHeaderH), 6f, 6f, fillPaint)
                } else {
                    canvas.drawRect(left, y, right, y + tableHeaderH, fillPaint)
                }
            }
            else -> {
                fillPaint.color = tintColor
                canvas.drawRect(left, y, right, y + tableHeaderH, fillPaint)
                canvas.drawLine(left, y, right, y, strokePaint)
                canvas.drawLine(left, y + tableHeaderH, right, y + tableHeaderH, strokePaint)
            }
        }

        val thPaint = Paint(boldPaint).apply {
            color = if (template == InvoiceTemplate.SIMPLE) inkColor else Color.WHITE
            textSize = 8.4f
        }
        val thRight = Paint(thPaint).apply { textAlign = Paint.Align.RIGHT }
        val thCenter = Paint(thPaint).apply { textAlign = Paint.Align.CENTER }

        val hy = y + 15f
        canvas.drawText("#", left + 8f, hy, thPaint)
        canvas.drawText("Description of Goods", colDesc, hy, thPaint)
        canvas.drawText("HSN/SAC", (colHsn + colQty) / 2f, hy, thCenter)
        canvas.drawText("Qty", colRate - 12f, hy, thRight)
        canvas.drawText("Rate", colUnit - 8f, hy, thRight)
        canvas.drawText("Unit", (colUnit + left + 468f) / 2f, hy, thCenter)
        canvas.drawText("Amount", right - 8f, hy, thRight)

        y += tableHeaderH + 4f

        val rowHeight = 20f
        invoice.items.take(8).forEachIndexed { idx, item ->
            if (idx % 2 == 1 && template != InvoiceTemplate.SIMPLE) {
                fillPaint.color = Color.parseColor("#F8FAFC")
                canvas.drawRect(left, y - 3f, right, y + rowHeight - 3f, fillPaint)
            }
            val textY = y + 11f
            canvas.drawText("${idx + 1}", left + 8f, textY, regularPaint)
            canvas.drawText(item.description.take(36), colDesc, textY, regularPaint)
            canvas.drawText(item.hsnSac, (colHsn + colQty) / 2f, textY, regularCenterPaint)
            canvas.drawText(IndianGstCalculator.formatQtyFixed3(item.quantity), colRate - 12f, textY, regularRightPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(item.rate, false), colUnit - 8f, textY, regularRightPaint)
            canvas.drawText(item.unit, (colUnit + left + 468f) / 2f, textY, regularCenterPaint)
            canvas.drawText(IndianGstCalculator.formatIndianCurrency(item.taxableAmount, false), right - 8f, textY, regularRightPaint)
            canvas.drawLine(left, y + rowHeight - 3f, right, y + rowHeight - 3f, strokePaint)
            y += rowHeight
        }

        y += 10f

        // --- TOTALS & AMOUNT IN WORDS ---
        val summaryLeft = left + contentWidth * 0.54f
        var ty = y

        // Left side: Amount in words
        canvas.drawText("AMOUNT CHARGEABLE (IN WORDS)", left, ty + 10f, accentLabelPaint)
        val words = invoice.amountInWords.ifBlank { IndianGstCalculator.amountToIndianRupeesWords(invoice.grandTotal) }
        var wy = ty + 24f
        wrapText(words, boldPaint, contentWidth * 0.48f).take(3).forEach {
            canvas.drawText(it, left, wy, boldPaint)
            wy += 12f
        }

        // Right side: Tax breakdown + Grand Total box
        fun drawTotalLine(label: String, value: String) {
            canvas.drawText(label, summaryLeft, ty + 10f, regularPaint)
            canvas.drawText(value, right - 6f, ty + 10f, regularRightPaint)
            ty += 15f
        }

        drawTotalLine("Taxable Value", IndianGstCalculator.formatIndianCurrency(invoice.taxableValue, false))
        when (TaxType.fromRaw(invoice.taxType)) {
            TaxType.IGST -> {
                val pct = invoice.items.firstOrNull()?.gstRate?.toInt() ?: 0
                drawTotalLine("IGST @ $pct%", IndianGstCalculator.formatIndianCurrency(invoice.igstAmount, false))
            }
            TaxType.CGST_SGST -> {
                val half = (invoice.items.firstOrNull()?.gstRate ?: 0.0) / 2.0
                drawTotalLine("CGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.cgstAmount, false))
                drawTotalLine("SGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.sgstAmount, false))
            }
            TaxType.EXEMPT -> drawTotalLine("GST Exempt", "0.00")
        }
        drawTotalLine("Round Off", IndianGstCalculator.formatIndianCurrency(invoice.roundOff, false))

        ty += 4f
        val grandRect = RectF(summaryLeft - 8f, ty, right, ty + 28f)
        if (template == InvoiceTemplate.SIMPLE) {
            canvas.drawLine(summaryLeft - 8f, ty, right, ty, strokePaint)
            canvas.drawLine(summaryLeft - 8f, ty + 28f, right, ty + 28f, strokePaint)
            canvas.drawText("Grand Total", summaryLeft, ty + 18f, boldPaint.apply { textSize = 11f })
            canvas.drawText(
                IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, true),
                right - 6f,
                ty + 18f,
                boldRightPaint.apply { textSize = 11f },
            )
            boldPaint.textSize = 9.2f
            boldRightPaint.textSize = 9.2f
        } else {
            fillPaint.color = primaryColor
            if (template == InvoiceTemplate.MODERN) {
                canvas.drawRoundRect(grandRect, 8f, 8f, fillPaint)
            } else {
                canvas.drawRect(grandRect, fillPaint)
            }
            val grandWhite = Paint(boldPaint).apply { color = Color.WHITE; textSize = 10.5f }
            val grandWhiteRight = Paint(grandWhite).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText("GRAND TOTAL", summaryLeft, ty + 18f, grandWhite)
            canvas.drawText(
                IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, true),
                right - 8f,
                ty + 18f,
                grandWhiteRight,
            )
        }

        y = maxOf(ty + 42f, wy + 18f)

        // --- HSN TAX SUMMARY TABLE ---
        val hsnSummaries = IndianGstCalculator.buildHsnSummaries(invoice)
        if (hsnSummaries.isNotEmpty()) {
            canvas.drawText("HSN / SAC TAX SUMMARY", left, y, accentLabelPaint)
            y += 8f
            fillPaint.color = tintColor
            canvas.drawRect(left, y, right, y + 18f, fillPaint)
            val hhY = y + 12f
            canvas.drawText("HSN/SAC", left + 6f, hhY, boldPaint)
            canvas.drawText("Taxable Value", left + 100f, hhY, boldPaint)
            canvas.drawText("Tax Rate", left + 210f, hhY, boldPaint)
            canvas.drawText("Tax Amount", left + 330f, hhY, boldPaint)
            canvas.drawText("Total Tax", right - 6f, hhY, boldRightPaint)
            y += 22f
            hsnSummaries.take(3).forEach { row ->
                val rateLabel = when (row.taxType) {
                    TaxType.IGST -> "IGST ${row.gstRate.toInt()}%"
                    TaxType.CGST_SGST -> "CGST+SGST ${row.gstRate.toInt()}%"
                    TaxType.EXEMPT -> "0%"
                }
                canvas.drawText(row.hsnSac, left + 6f, y + 8f, regularPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.taxableValue, false), left + 100f, y + 8f, regularPaint)
                canvas.drawText(rateLabel, left + 210f, y + 8f, regularPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), left + 330f, y + 8f, regularPaint)
                canvas.drawText(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), right - 6f, y + 8f, regularRightPaint)
                y += 14f
            }
            y += 10f
        }

        // --- BANK + DECLARATION + SIGNATURE FOOTER ---
        val footerTop = maxOf(y + 8f, PAGE_HEIGHT - 165f)
        canvas.drawLine(left, footerTop, right, footerTop, strokePaint)

        var fy = footerTop + 16f
        canvas.drawText("BANK DETAILS", left, fy, accentLabelPaint)
        fy += 13f
        canvas.drawText("Bank: ${profile.bankName.ifBlank { "-" }}", left, fy, boldPaint)
        fy += 11f
        canvas.drawText("A/c No: ${profile.accountNo.ifBlank { "-" }}   •   IFSC: ${profile.ifscCode.ifBlank { "-" }}", left, fy, regularPaint)
        fy += 11f
        if (profile.panNo.isNotBlank()) {
            canvas.drawText("PAN: ${profile.panNo}", left, fy, regularPaint)
            fy += 13f
        }
        val decl = profile.declaration.ifBlank { BusinessProfile.DEFAULT_DECLARATION }
        wrapText(decl, smallPaint, contentWidth * 0.60f).take(3).forEach {
            canvas.drawText(it, left, fy, smallPaint)
            fy += 10f
        }

        // Authorised Signatory on right
        val sigCenterX = left + contentWidth * 0.82f
        val boldCenter = Paint(boldPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("For ${companyName.take(26)}", sigCenterX, footerTop + 18f, boldCenter)
        val sigBitmap = decodeBase64Bitmap(profile.signatureBase64)
        if (sigBitmap != null) {
            canvas.drawBitmap(sigBitmap, null, RectF(sigCenterX - 55f, footerTop + 26f, sigCenterX + 55f, footerTop + 62f), null)
        }
        canvas.drawText(
            profile.signatoryName.ifBlank { "Authorised Signatory" },
            sigCenterX,
            footerTop + 78f,
            regularCenterPaint,
        )

        smallPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("This is computer generated Invoice", PAGE_WIDTH / 2f, PAGE_HEIGHT - 22f, smallPaint)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
