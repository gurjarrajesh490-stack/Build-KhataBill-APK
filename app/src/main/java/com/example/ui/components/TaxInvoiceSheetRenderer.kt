package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.HsnTaxSummary
import com.example.model.Invoice
import com.example.model.InvoiceTemplate
import com.example.model.TaxType
import com.example.ui.theme.MonoCodeStyle
import com.example.util.IndianGstCalculator

/**
 * Reusable high-fidelity GST Tax Invoice sheet composable supporting all 4 templates:
 * - [InvoiceTemplate.CLASSIC_GST]: Traditional full-bordered Tally/Vyapar GST Tax Invoice
 * - [InvoiceTemplate.SIMPLE]: Clean minimalist low-ink layout with crisp horizontal rules
 * - [InvoiceTemplate.PROFESSIONAL]: Executive Ledger Navy banner & structured corporate tables
 * - [InvoiceTemplate.MODERN]: Contemporary Emerald & Amber accent cards with bold total callouts
 */
@Composable
fun TaxInvoiceSheet(
    invoice: Invoice,
    profile: BusinessProfile,
    template: InvoiceTemplate,
    logoBitmap: ImageBitmap?,
    signatureBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val normalized = remember(invoice, profile.state) {
        IndianGstCalculator.normalizeInvoice(invoice, sellerState = profile.state)
    }
    val hsnSummaries = remember(normalized) { IndianGstCalculator.buildHsnSummaries(normalized) }
    val taxType = TaxType.fromRaw(normalized.taxType)

    when (template) {
        InvoiceTemplate.CLASSIC_GST -> ClassicGstInvoiceSheet(
            invoice = normalized,
            profile = profile,
            hsnSummaries = hsnSummaries,
            taxType = taxType,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap,
            modifier = modifier,
        )
        InvoiceTemplate.SIMPLE -> StyledInvoiceSheet(
            invoice = normalized,
            profile = profile,
            template = template,
            hsnSummaries = hsnSummaries,
            taxType = taxType,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap,
            modifier = modifier,
        )
        InvoiceTemplate.PROFESSIONAL -> StyledInvoiceSheet(
            invoice = normalized,
            profile = profile,
            template = template,
            hsnSummaries = hsnSummaries,
            taxType = taxType,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap,
            modifier = modifier,
        )
        InvoiceTemplate.MODERN -> StyledInvoiceSheet(
            invoice = normalized,
            profile = profile,
            template = template,
            hsnSummaries = hsnSummaries,
            taxType = taxType,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap,
            modifier = modifier,
        )
    }
}

@Composable
private fun ClassicGstInvoiceSheet(
    invoice: Invoice,
    profile: BusinessProfile,
    hsnSummaries: List<HsnTaxSummary>,
    taxType: TaxType,
    logoBitmap: ImageBitmap?,
    signatureBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val sheetBg = Color.White
    val inkColor = Color(0xFF111827)
    val borderColor = Color(0xFF334155)

    Surface(
        color = sheetBg,
        contentColor = inkColor,
        shadowElevation = 3.dp,
        shape = RoundedCornerShape(4.dp),
        modifier = modifier.fillMaxWidth().testTag("tax_invoice_sheet"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Text(
                text = if (invoice.billType == BillType.PURCHASE.name) "Purchase Bill" else "Tax Invoice",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = inkColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, borderColor),
            ) {
                // 1. HEADER: Seller Info + Invoice Meta
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Row(
                        modifier = Modifier.weight(1.25f).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (logoBitmap != null) {
                            Image(
                                bitmap = logoBitmap,
                                contentDescription = "Company Logo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(54.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                color = inkColor,
                            )
                            if (profile.address.isNotBlank()) {
                                Text(
                                    text = profile.address,
                                    fontSize = 8.5.sp,
                                    lineHeight = 11.sp,
                                    textAlign = TextAlign.Center,
                                    color = inkColor,
                                )
                            }
                            if (profile.city.isNotBlank()) {
                                Text("City: ${profile.city}", fontSize = 8.5.sp, color = inkColor)
                            }
                            if (profile.state.isNotBlank()) {
                                Text("State : ${profile.state}", fontSize = 8.5.sp, color = inkColor)
                            }
                            if (profile.email.isNotBlank()) {
                                Text("Email: ${profile.email}", fontSize = 8.sp, color = inkColor)
                            }
                            if (profile.gstin.isNotBlank()) {
                                Text(
                                    "GSTIN: ${profile.gstin}",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkColor,
                                )
                            }
                            if (profile.mobile.isNotBlank()) {
                                Text(
                                    "Mobile : ${profile.mobile}",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkColor,
                                )
                            }
                        }
                    }

                    VerticalDivider(color = borderColor, thickness = 1.dp, modifier = Modifier.fillMaxHeight())

                    Column(modifier = Modifier.weight(1f)) {
                        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            Column(modifier = Modifier.weight(1f).padding(5.dp)) {
                                Text("Invoice No:", fontSize = 8.sp, color = inkColor)
                                Text(invoice.invoiceNumber, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = inkColor)
                            }
                            VerticalDivider(color = borderColor, thickness = 1.dp, modifier = Modifier.fillMaxHeight())
                            Column(modifier = Modifier.weight(1f).padding(5.dp)) {
                                Text("Dated", fontSize = 8.sp, color = inkColor)
                                Text(invoice.invoiceDate, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = inkColor)
                            }
                        }
                        HorizontalDivider(color = borderColor, thickness = 1.dp)
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            SheetMetaPair("Eway Bill Number", invoice.ewayBillNumber, inkColor)
                            SheetMetaPair("Mode/Terms of Payment", invoice.paymentMode, inkColor)
                            SheetMetaPair("Delivery Note", invoice.deliveryNote, inkColor)
                            Text(
                                text = "Vehicle Number: ${invoice.vehicleNumber.ifBlank { "-" }}",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = inkColor,
                            )
                        }
                    }
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // 2. BUYER (BILL TO) + CONSIGNEE (SHIP TO) | DISPATCH DETAILS
                val sellerStateLabel = IndianGstCalculator.formatStateWithCode(profile.state, profile.gstin)
                val buyerStateLabel = IndianGstCalculator.formatStateWithCode(invoice.buyerState, invoice.buyerGstin)
                val shipName = IndianGstCalculator.resolveShippingName(invoice)
                val shipAddr = IndianGstCalculator.resolveShippingAddress(invoice)
                val shipStateLabel = IndianGstCalculator.resolvePlaceOfSupply(invoice, profile.state)
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Column(
                        modifier = Modifier.weight(1.25f).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("Buyer (Bill To)", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = inkColor)
                        Text(invoice.buyerName, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = inkColor)
                        if (invoice.buyerAddress.isNotBlank()) {
                            Text(invoice.buyerAddress, fontSize = 8.5.sp, lineHeight = 11.sp, color = inkColor)
                        }
                        if (invoice.buyerCityPin.isNotBlank()) {
                            Text(invoice.buyerCityPin, fontSize = 8.5.sp, color = inkColor)
                        }
                        if (invoice.buyerGstin.isNotBlank()) {
                            Text("GSTIN: ${invoice.buyerGstin}", fontSize = 8.5.sp, style = MonoCodeStyle, color = inkColor)
                        }
                        if (buyerStateLabel.isNotBlank()) {
                            Text("State: $buyerStateLabel", fontSize = 8.5.sp, color = inkColor)
                        }
                        if (invoice.buyerMobile.isNotBlank()) {
                            Text("Mobile: ${invoice.buyerMobile}", fontSize = 8.5.sp, color = inkColor)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Shipped To / Consignee", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = inkColor)
                        Text(
                            text = shipName,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = inkColor,
                        )
                        if (shipAddr.isNotBlank()) {
                            Text(shipAddr, fontSize = 8.5.sp, lineHeight = 11.sp, color = inkColor)
                        }
                        if (shipStateLabel.isNotBlank()) {
                            Text("Place of Supply: $shipStateLabel", fontSize = 8.5.sp, fontWeight = FontWeight.Medium, color = inkColor)
                        }
                    }

                    VerticalDivider(color = borderColor, thickness = 1.dp, modifier = Modifier.fillMaxHeight())

                    Column(
                        modifier = Modifier.weight(1f).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (sellerStateLabel.isNotBlank()) {
                            SheetMetaPair("Seller State / Code", sellerStateLabel, inkColor)
                        }
                        if (shipStateLabel.isNotBlank()) {
                            SheetMetaPair("Place of Supply", shipStateLabel, inkColor)
                        }
                        Row(Modifier.fillMaxWidth()) {
                            SheetMetaPair("Buyer's Order No.", invoice.buyerOrderNo, inkColor, Modifier.weight(1f))
                            SheetMetaPair("Date", invoice.buyerOrderDate, inkColor, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            SheetMetaPair("Dispatched Doc No.", invoice.dispatchDocNo, inkColor, Modifier.weight(1f))
                            SheetMetaPair("Delivery Note Date", invoice.deliveryNoteDate, inkColor, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            SheetMetaPair("Dispatched through", invoice.dispatchedThrough, inkColor, Modifier.weight(1f))
                            SheetMetaPair("Destination", invoice.destination, inkColor, Modifier.weight(1f))
                        }
                        SheetMetaPair("Terms of Delivery", invoice.termsOfDelivery, inkColor)
                    }
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // 3. GOODS LINE ITEMS TABLE
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFFF1F5F9)).padding(vertical = 5.dp, horizontal = 4.dp),
                ) {
                    Text("Sr", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, modifier = Modifier.width(20.dp))
                    Text("Description of Goods", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, modifier = Modifier.weight(1.9f))
                    Text("HSN", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(0.9f))
                    Text("Qty", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                    Text("Rate", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                    Text("per", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(0.6f))
                    Text("Amount", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                }
                HorizontalDivider(color = borderColor, thickness = 1.dp)

                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    invoice.items.forEachIndexed { idx, item ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("${idx + 1}.", fontSize = 8.5.sp, color = inkColor, modifier = Modifier.width(20.dp))
                            Text(item.description, fontSize = 8.5.sp, color = inkColor, modifier = Modifier.weight(1.9f))
                            Text(item.hsnSac, fontSize = 8.sp, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(0.9f))
                            Text(IndianGstCalculator.formatQtyFixed3(item.quantity), fontSize = 8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                            Text(IndianGstCalculator.formatIndianCurrency(item.rate, false), fontSize = 8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                            Text(item.unit, fontSize = 8.sp, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(0.6f))
                            Text(IndianGstCalculator.formatIndianCurrency(item.taxableAmount, false), fontSize = 8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    SheetTaxSummaryLine("Taxable Value", IndianGstCalculator.formatIndianCurrency(invoice.taxableValue, false), inkColor)
                    when (taxType) {
                        TaxType.IGST -> {
                            val ratePct = invoice.items.firstOrNull()?.gstRate?.toInt() ?: 0
                            SheetTaxSummaryLine("IGST @ $ratePct%", IndianGstCalculator.formatIndianCurrency(invoice.igstAmount, false), inkColor)
                        }
                        TaxType.CGST_SGST -> {
                            val half = (invoice.items.firstOrNull()?.gstRate ?: 0.0) / 2.0
                            SheetTaxSummaryLine("CGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.cgstAmount, false), inkColor)
                            SheetTaxSummaryLine("SGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.sgstAmount, false), inkColor)
                        }
                        TaxType.EXEMPT -> {
                            SheetTaxSummaryLine("GST Exempt", "0.00", inkColor)
                        }
                    }
                    SheetTaxSummaryLine("Round Off", IndianGstCalculator.formatIndianCurrency(invoice.roundOff, false), inkColor)
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // TOTAL ROW
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Total", fontWeight = FontWeight.Bold, fontSize = 9.5.sp, color = inkColor, modifier = Modifier.weight(2.8f), textAlign = TextAlign.End)
                    Text(
                        text = IndianGstCalculator.formatQtyFixed3(invoice.totalQty),
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = inkColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.1f),
                    )
                    Text(
                        text = IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, false),
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = inkColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(2.4f),
                    )
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // 4. AMOUNT CHARGEABLE IN WORDS + HSN TAX SUMMARY
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Amount Chargeable (in words)", fontSize = 8.sp, color = inkColor)
                    Text(
                        text = invoice.amountInWords.ifBlank {
                            IndianGstCalculator.amountToIndianRupeesWords(invoice.grandTotal)
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = inkColor,
                    )
                    Spacer(Modifier.height(4.dp))
                    HsnSummaryBlock(hsnSummaries = hsnSummaries, inkColor = inkColor, headerBg = Color.Transparent)
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // 5. BANK DETAILS
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Our Bank: ${profile.bankName.ifBlank { "-" }}", fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = inkColor)
                    Text("Account No.: ${profile.accountNo.ifBlank { "-" }}", fontSize = 8.5.sp, color = inkColor)
                    Text("IFSC Code: ${profile.ifscCode.ifBlank { "-" }}", fontSize = 8.5.sp, color = inkColor)
                    Text("PAN Card No.: ${profile.panNo.ifBlank { "-" }}", fontSize = 8.5.sp, color = inkColor)
                }

                HorizontalDivider(color = borderColor, thickness = 1.dp)

                // 6. DECLARATION + AUTHORISED SIGNATORY
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Column(
                        modifier = Modifier.weight(1.5f).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text("Declaration", fontWeight = FontWeight.Bold, fontSize = 8.5.sp, color = inkColor)
                        Text(
                            text = profile.declaration.ifBlank { BusinessProfile.DEFAULT_DECLARATION },
                            fontSize = 8.sp,
                            lineHeight = 10.sp,
                            color = inkColor,
                        )
                    }
                    VerticalDivider(color = borderColor, thickness = 1.dp, modifier = Modifier.fillMaxHeight())
                    Column(
                        modifier = Modifier.weight(1f).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "For ${profile.companyName.ifBlank { "YOUR COMPANY" }.uppercase()}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.sp,
                            textAlign = TextAlign.Center,
                            color = inkColor,
                        )
                        if (signatureBitmap != null) {
                            Image(
                                bitmap = signatureBitmap,
                                contentDescription = "Authorised Signature",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(38.dp).fillMaxWidth().padding(vertical = 4.dp),
                            )
                        } else {
                            Spacer(Modifier.height(28.dp))
                        }
                        Text(
                            text = profile.signatoryName.ifBlank { "Authorised Signatory" },
                            fontSize = 8.5.sp,
                            color = inkColor,
                        )
                    }
                }
            }

            Text(
                text = "This is computer generated Invoice",
                fontSize = 8.sp,
                color = inkColor.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun StyledInvoiceSheet(
    invoice: Invoice,
    profile: BusinessProfile,
    template: InvoiceTemplate,
    hsnSummaries: List<HsnTaxSummary>,
    taxType: TaxType,
    logoBitmap: ImageBitmap?,
    signatureBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val primaryColor = when (template) {
        InvoiceTemplate.SIMPLE -> Color(0xFF1E293B)
        InvoiceTemplate.PROFESSIONAL -> Color(0xFF0F2D52)
        InvoiceTemplate.MODERN -> Color(0xFF0F766E)
        InvoiceTemplate.CLASSIC_GST -> Color(0xFF1E293B)
    }
    val accentColor = when (template) {
        InvoiceTemplate.SIMPLE -> Color(0xFF64748B)
        InvoiceTemplate.PROFESSIONAL -> Color(0xFFC27803)
        InvoiceTemplate.MODERN -> Color(0xFFD97706)
        InvoiceTemplate.CLASSIC_GST -> Color(0xFF334155)
    }
    val tintBg = when (template) {
        InvoiceTemplate.SIMPLE -> Color(0xFFF8FAFC)
        InvoiceTemplate.PROFESSIONAL -> Color(0xFFEEF3F9)
        InvoiceTemplate.MODERN -> Color(0xFFF0FDFA)
        InvoiceTemplate.CLASSIC_GST -> Color(0xFFF1F5F9)
    }
    val inkColor = Color(0xFF0F172A)
    val mutedColor = Color(0xFF475569)
    val dividerColor = Color(0xFFCBD5E1)
    val heading = if (invoice.billType == BillType.PURCHASE.name) "PURCHASE BILL" else "TAX INVOICE"

    Surface(
        color = Color.White,
        contentColor = inkColor,
        shadowElevation = 4.dp,
        shape = RoundedCornerShape(if (template == InvoiceTemplate.MODERN) 12.dp else 6.dp),
        modifier = modifier.fillMaxWidth().testTag("tax_invoice_sheet"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. TOP HEADER VARIATION
            when (template) {
                InvoiceTemplate.PROFESSIONAL -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(primaryColor)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Row(
                                modifier = Modifier.weight(1.25f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (logoBitmap != null) {
                                    Image(
                                        bitmap = logoBitmap,
                                        contentDescription = "Company Logo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).padding(2.dp),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase(),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                    )
                                    if (profile.address.isNotBlank()) {
                                        Text(profile.address, color = Color(0xFFE2E8F0), fontSize = 8.sp, lineHeight = 10.sp)
                                    }
                                    val loc = listOf(profile.city, profile.state).filter { it.isNotBlank() }.joinToString(", ")
                                    if (loc.isNotBlank()) {
                                        Text(loc, color = Color(0xFFE2E8F0), fontSize = 8.sp)
                                    }
                                    if (profile.gstin.isNotBlank()) {
                                        Text("GSTIN: ${profile.gstin}", color = Color(0xFFFDE68A), fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(0.9f),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(heading, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                Text("#${invoice.invoiceNumber}", color = Color(0xFFFDE68A), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                Text("Date: ${invoice.invoiceDate}", color = Color(0xFFE2E8F0), fontSize = 8.sp)
                                if (invoice.vehicleNumber.isNotBlank()) {
                                    Text("Veh: ${invoice.vehicleNumber}", color = Color(0xFFE2E8F0), fontSize = 8.sp)
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accentColor))
                }

                InvoiceTemplate.MODERN -> {
                    Row(modifier = Modifier.fillMaxWidth().height(6.dp)) {
                        Box(modifier = Modifier.weight(0.72f).fillMaxHeight().background(primaryColor))
                        Box(modifier = Modifier.weight(0.28f).fillMaxHeight().background(accentColor))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Row(
                            modifier = Modifier.weight(1.25f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (logoBitmap != null) {
                                Image(
                                    bitmap = logoBitmap,
                                    contentDescription = "Company Logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase(),
                                    color = inkColor,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.5.sp,
                                )
                                if (profile.address.isNotBlank()) {
                                    Text(profile.address, color = mutedColor, fontSize = 8.sp, lineHeight = 10.sp)
                                }
                                if (profile.gstin.isNotBlank()) {
                                    Text("GSTIN: ${profile.gstin}", color = primaryColor, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                }
                                if (profile.mobile.isNotBlank()) {
                                    Text("Mob: ${profile.mobile}", color = mutedColor, fontSize = 8.sp)
                                }
                            }
                        }
                        Surface(
                            color = tintBg,
                            border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(heading, color = primaryColor, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                                Text("#${invoice.invoiceNumber}", color = inkColor, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                Text(invoice.invoiceDate, color = mutedColor, fontSize = 8.sp)
                                if (invoice.vehicleNumber.isNotBlank()) {
                                    Text("Veh: ${invoice.vehicleNumber}", color = mutedColor, fontSize = 7.5.sp)
                                }
                            }
                        }
                    }
                }

                else -> {
                    // SIMPLE: Minimal clean header
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Row(
                                modifier = Modifier.weight(1.3f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (logoBitmap != null) {
                                    Image(
                                        bitmap = logoBitmap,
                                        contentDescription = "Company Logo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(40.dp),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = profile.companyName.ifBlank { "YOUR COMPANY NAME" }.uppercase(),
                                        color = inkColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                    )
                                    if (profile.address.isNotBlank()) {
                                        Text(profile.address, color = mutedColor, fontSize = 8.sp, lineHeight = 10.sp)
                                    }
                                    val contact = listOfNotNull(
                                        profile.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
                                        profile.mobile.takeIf { it.isNotBlank() }?.let { "Ph: $it" },
                                    ).joinToString(" • ")
                                    if (contact.isNotBlank()) {
                                        Text(contact, color = inkColor, fontSize = 8.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(0.85f),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(heading, color = primaryColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("No: ${invoice.invoiceNumber}", color = inkColor, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp)
                                Text("Date: ${invoice.invoiceDate}", color = mutedColor, fontSize = 8.sp)
                                if (invoice.vehicleNumber.isNotBlank()) {
                                    Text("Veh: ${invoice.vehicleNumber}", color = mutedColor, fontSize = 7.5.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = dividerColor, thickness = 1.dp)
                    }
                }
            }

            // 2. BODY CONTENT
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Buyer + Ship To / Dispatch Cards
                val cardShape = if (template == InvoiceTemplate.MODERN) RoundedCornerShape(10.dp) else RoundedCornerShape(4.dp)
                val styledBuyerState = IndianGstCalculator.formatStateWithCode(invoice.buyerState, invoice.buyerGstin)
                val styledShipName = IndianGstCalculator.resolveShippingName(invoice)
                val styledShipAddr = IndianGstCalculator.resolveShippingAddress(invoice)
                val styledPlaceOfSupply = IndianGstCalculator.resolvePlaceOfSupply(invoice, profile.state)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = if (template == InvoiceTemplate.SIMPLE) Color.Transparent else tintBg,
                        shape = cardShape,
                        border = if (template == InvoiceTemplate.PROFESSIONAL) BorderStroke(0.8.dp, dividerColor) else null,
                        modifier = Modifier.weight(1.1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(if (template == InvoiceTemplate.SIMPLE) 2.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("BILL TO", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            Text(invoice.buyerName, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = inkColor)
                            if (invoice.buyerAddress.isNotBlank()) {
                                Text(invoice.buyerAddress, fontSize = 8.sp, lineHeight = 10.sp, color = mutedColor)
                            }
                            val loc = listOf(invoice.buyerCityPin, styledBuyerState).filter { it.isNotBlank() }.joinToString(", ")
                            if (loc.isNotBlank()) {
                                Text(loc, fontSize = 8.sp, color = mutedColor)
                            }
                            if (invoice.buyerGstin.isNotBlank()) {
                                Text("GSTIN: ${invoice.buyerGstin}", fontSize = 8.sp, style = MonoCodeStyle, color = inkColor)
                            }
                            if (invoice.buyerMobile.isNotBlank()) {
                                Text("Ph: ${invoice.buyerMobile}", fontSize = 8.sp, color = mutedColor)
                            }
                        }
                    }

                    Surface(
                        color = if (template == InvoiceTemplate.SIMPLE) Color.Transparent else Color(0xFFF8FAFC),
                        shape = cardShape,
                        border = if (template == InvoiceTemplate.PROFESSIONAL) BorderStroke(0.8.dp, dividerColor) else null,
                        modifier = Modifier.weight(0.95f),
                    ) {
                        Column(
                            modifier = Modifier.padding(if (template == InvoiceTemplate.SIMPLE) 2.dp else 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("SHIPPED TO / CONSIGNEE", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            Text(styledShipName, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = inkColor)
                            if (styledShipAddr.isNotBlank()) {
                                Text(styledShipAddr, fontSize = 8.sp, lineHeight = 10.sp, color = mutedColor)
                            }
                            if (styledPlaceOfSupply.isNotBlank()) {
                                Text("Place of Supply: $styledPlaceOfSupply", fontSize = 7.8.sp, fontWeight = FontWeight.Medium, color = inkColor)
                            }
                            if (invoice.ewayBillNumber.isNotBlank()) {
                                Text("E-Way: ${invoice.ewayBillNumber}", fontSize = 7.8.sp, color = mutedColor)
                            }
                            if (invoice.paymentMode.isNotBlank()) {
                                Text("Terms: ${invoice.paymentMode}", fontSize = 7.8.sp, color = mutedColor)
                            }
                            if (invoice.destination.isNotBlank()) {
                                Text("Dest: ${invoice.destination}", fontSize = 7.8.sp, color = mutedColor)
                            }
                        }
                    }
                }

                // 3. ITEMS TABLE
                val tableHeaderBg = if (template == InvoiceTemplate.SIMPLE) tintBg else primaryColor
                val tableHeaderText = if (template == InvoiceTemplate.SIMPLE) inkColor else Color.White
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(if (template == InvoiceTemplate.MODERN) RoundedCornerShape(6.dp) else RoundedCornerShape(2.dp))
                            .background(tableHeaderBg)
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                    ) {
                        Text("#", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, modifier = Modifier.width(18.dp))
                        Text("Item", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, modifier = Modifier.weight(1.9f))
                        Text("HSN", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, textAlign = TextAlign.Center, modifier = Modifier.weight(0.9f))
                        Text("Qty", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                        Text("Rate", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                        Text("Amount", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = tableHeaderText, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                    }

                    invoice.items.forEachIndexed { idx, item ->
                        val rowBg = if (idx % 2 == 1 && template != InvoiceTemplate.SIMPLE) Color(0xFFF8FAFC) else Color.Transparent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .padding(vertical = 6.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${idx + 1}", fontSize = 8.sp, color = mutedColor, modifier = Modifier.width(18.dp))
                            Column(modifier = Modifier.weight(1.9f)) {
                                Text(item.description, fontSize = 8.5.sp, fontWeight = FontWeight.Medium, color = inkColor)
                                Text("Unit: ${item.unit} • GST ${item.gstRate.toInt()}%", fontSize = 7.sp, color = mutedColor)
                            }
                            Text(item.hsnSac, fontSize = 8.sp, color = mutedColor, textAlign = TextAlign.Center, modifier = Modifier.weight(0.9f))
                            Text(IndianGstCalculator.formatQtyFixed3(item.quantity), fontSize = 8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                            Text(IndianGstCalculator.formatIndianCurrency(item.rate, false), fontSize = 8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f))
                            Text(IndianGstCalculator.formatIndianCurrency(item.taxableAmount, false), fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                        }
                        HorizontalDivider(color = dividerColor.copy(alpha = 0.6f), thickness = 0.6.dp)
                    }
                }

                // 4. AMOUNT IN WORDS + TAX TOTALS CALLOUT
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text("AMOUNT IN WORDS", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                        Text(
                            text = invoice.amountInWords.ifBlank {
                                IndianGstCalculator.amountToIndianRupeesWords(invoice.grandTotal)
                            },
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 11.sp,
                            color = inkColor,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        KeyValueRow("Taxable Value", IndianGstCalculator.formatIndianCurrency(invoice.taxableValue, false), mutedColor, inkColor)
                        when (taxType) {
                            TaxType.IGST -> {
                                val pct = invoice.items.firstOrNull()?.gstRate?.toInt() ?: 0
                                KeyValueRow("IGST @ $pct%", IndianGstCalculator.formatIndianCurrency(invoice.igstAmount, false), mutedColor, inkColor)
                            }
                            TaxType.CGST_SGST -> {
                                val half = (invoice.items.firstOrNull()?.gstRate ?: 0.0) / 2.0
                                KeyValueRow("CGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.cgstAmount, false), mutedColor, inkColor)
                                KeyValueRow("SGST @ $half%", IndianGstCalculator.formatIndianCurrency(invoice.sgstAmount, false), mutedColor, inkColor)
                            }
                            TaxType.EXEMPT -> KeyValueRow("GST Exempt", "0.00", mutedColor, inkColor)
                        }
                        KeyValueRow("Round Off", IndianGstCalculator.formatIndianCurrency(invoice.roundOff, false), mutedColor, inkColor)

                        Spacer(Modifier.height(3.dp))
                        if (template == InvoiceTemplate.SIMPLE) {
                            HorizontalDivider(color = primaryColor, thickness = 1.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Grand Total", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = inkColor)
                                Text(
                                    IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, true),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = inkColor,
                                )
                            }
                            HorizontalDivider(color = primaryColor, thickness = 1.dp)
                        } else {
                            Surface(
                                color = primaryColor,
                                shape = RoundedCornerShape(if (template == InvoiceTemplate.MODERN) 8.dp else 4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("TOTAL", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(
                                        IndianGstCalculator.formatIndianCurrency(invoice.grandTotal, true),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. HSN TAX SUMMARY
                if (hsnSummaries.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("HSN / SAC TAX SUMMARY", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                        HsnSummaryBlock(hsnSummaries = hsnSummaries, inkColor = inkColor, headerBg = tintBg)
                    }
                }

                HorizontalDivider(color = dividerColor, thickness = 0.8.dp)

                // 6. BANK DETAILS + DECLARATION + SIGNATORY
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1.35f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("BANK DETAILS", fontSize = 7.5.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                        Text("Bank: ${profile.bankName.ifBlank { "-" }}", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = inkColor)
                        Text("A/c: ${profile.accountNo.ifBlank { "-" }} • IFSC: ${profile.ifscCode.ifBlank { "-" }}", fontSize = 7.8.sp, color = mutedColor)
                        if (profile.panNo.isNotBlank()) {
                            Text("PAN: ${profile.panNo}", fontSize = 7.8.sp, color = mutedColor)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = profile.declaration.ifBlank { BusinessProfile.DEFAULT_DECLARATION },
                            fontSize = 7.2.sp,
                            lineHeight = 9.5.sp,
                            color = mutedColor,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(0.9f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "For ${profile.companyName.ifBlank { "YOUR COMPANY" }.uppercase()}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 7.5.sp,
                            textAlign = TextAlign.Center,
                            color = inkColor,
                        )
                        if (signatureBitmap != null) {
                            Image(
                                bitmap = signatureBitmap,
                                contentDescription = "Authorised Signature",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(34.dp).fillMaxWidth(),
                            )
                        } else {
                            Spacer(Modifier.height(26.dp))
                        }
                        HorizontalDivider(color = dividerColor, thickness = 0.8.dp)
                        Text(
                            text = profile.signatoryName.ifBlank { "Authorised Signatory" },
                            fontSize = 7.8.sp,
                            color = mutedColor,
                        )
                    }
                }

                Text(
                    text = "This is computer generated Invoice",
                    fontSize = 7.5.sp,
                    color = mutedColor.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun HsnSummaryBlock(
    hsnSummaries: List<HsnTaxSummary>,
    inkColor: Color,
    headerBg: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(headerBg)
            .padding(vertical = 3.dp, horizontal = 4.dp),
    ) {
        Text("HSN/SAC", fontWeight = FontWeight.Bold, fontSize = 7.8.sp, color = inkColor, modifier = Modifier.weight(1f))
        Text("Taxable", fontWeight = FontWeight.Bold, fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text("Tax Rate", fontWeight = FontWeight.Bold, fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(1.2f))
        Text("Tax Amt", fontWeight = FontWeight.Bold, fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text("Total Tax", fontWeight = FontWeight.Bold, fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
    hsnSummaries.forEach { row ->
        val rateText = when (row.taxType) {
            TaxType.IGST -> "IGST ${row.gstRate.toInt()}%"
            TaxType.CGST_SGST -> "CGST+SGST ${row.gstRate.toInt()}%"
            TaxType.EXEMPT -> "0%"
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp)) {
            Text(row.hsnSac, fontSize = 7.8.sp, color = inkColor, modifier = Modifier.weight(1f))
            Text(IndianGstCalculator.formatIndianCurrency(row.taxableValue, false), fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(rateText, fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.Center, modifier = Modifier.weight(1.2f))
            Text(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(IndianGstCalculator.formatIndianCurrency(row.totalTax, false), fontSize = 7.8.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String, labelColor: Color, valueColor: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 8.sp, color = labelColor)
        Text(value, fontSize = 8.2.sp, fontWeight = FontWeight.Medium, color = valueColor)
    }
}

@Composable
private fun SheetMetaPair(
    label: String,
    value: String,
    inkColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 7.5.sp, color = inkColor.copy(alpha = 0.75f))
        if (value.isNotBlank()) {
            Text(value, fontSize = 8.5.sp, fontWeight = FontWeight.Medium, color = inkColor)
        }
    }
}

@Composable
private fun SheetTaxSummaryLine(label: String, value: String, inkColor: Color) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1.8f))
        Text(label, fontSize = 8.5.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
        Text(value, fontSize = 8.5.sp, color = inkColor, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
    }
}
