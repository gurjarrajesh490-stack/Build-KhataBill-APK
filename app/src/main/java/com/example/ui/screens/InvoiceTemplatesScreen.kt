package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceTemplate
import com.example.model.PaymentStatus
import com.example.model.TaxType
import com.example.ui.components.TaxInvoiceSheet
import com.example.util.IndianGstCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceTemplatesScreen(
    profile: BusinessProfile,
    sampleSourceInvoice: Invoice?,
    busy: Boolean,
    onBack: () -> Unit,
    onApplyTemplate: (InvoiceTemplate) -> Unit,
) {
    BackHandler(onBack = onBack)

    val savedTemplate = remember(profile.invoiceTemplate) {
        InvoiceTemplate.fromRaw(profile.invoiceTemplate)
    }
    var selectedTemplate by remember(savedTemplate) { mutableStateOf(savedTemplate) }

    val previewProfile = remember(profile) {
        if (profile.companyName.isNotBlank()) {
            profile
        } else {
            BusinessProfile(
                companyName = "SHREE BALAJI TRANSPORT COMPANY",
                address = "Near The Raghuvanshi School, Amai Road, Saimala-Amai",
                city = "Kotputli",
                state = "Rajasthan",
                email = "billing@yourcompany.com",
                gstin = "08CEIPG4831F1ZM",
                mobile = "9772123800",
                bankName = "ICICI BANK, KOTPUTLI",
                accountNo = "065205500614",
                ifscCode = "ICIC0000652",
                panNo = "CEIPG4831F",
            )
        }
    }

    val previewInvoice = remember(sampleSourceInvoice) {
        sampleSourceInvoice ?: buildDemoSampleInvoice()
    }

    val logoBitmap = remember(previewProfile.logoBase64) {
        if (previewProfile.logoBase64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(previewProfile.logoBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val signatureBitmap = remember(previewProfile.signatureBase64) {
        if (previewProfile.signatureBase64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(previewProfile.signatureBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.templates_screen_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.templates_screen_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("templates_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedTemplate.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (selectedTemplate == savedTemplate) {
                                "Currently active for bills & PDFs"
                            } else {
                                "Applies to all bills & exported PDFs"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = { onApplyTemplate(selectedTemplate) },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("apply_template_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (selectedTemplate == savedTemplate) {
                                "Keep Active"
                            } else {
                                stringResource(R.string.templates_apply_button)
                            },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("invoice_templates_screen"),
        ) {
            val isWide = maxWidth >= 720.dp

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.42f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Choose Style",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        InvoiceTemplate.entries.forEach { tmpl ->
                            TemplateChoiceCard(
                                template = tmpl,
                                isSelected = selectedTemplate == tmpl,
                                isActive = savedTemplate == tmpl,
                                onClick = { selectedTemplate = tmpl },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LivePreviewHeader(
                            template = selectedTemplate,
                            isRealBill = sampleSourceInvoice != null,
                        )
                        TaxInvoiceSheet(
                            invoice = previewInvoice,
                            profile = previewProfile,
                            template = selectedTemplate,
                            logoBitmap = logoBitmap,
                            signatureBitmap = signatureBitmap,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(InvoiceTemplate.entries, key = { it.name }) { tmpl ->
                            TemplateChoiceCard(
                                template = tmpl,
                                isSelected = selectedTemplate == tmpl,
                                isActive = savedTemplate == tmpl,
                                onClick = { selectedTemplate = tmpl },
                                modifier = Modifier.width(172.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LivePreviewHeader(
                            template = selectedTemplate,
                            isRealBill = sampleSourceInvoice != null,
                        )
                        TaxInvoiceSheet(
                            invoice = previewInvoice,
                            profile = previewProfile,
                            template = selectedTemplate,
                            logoBitmap = logoBitmap,
                            signatureBitmap = signatureBitmap,
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun LivePreviewHeader(
    template: InvoiceTemplate,
    isRealBill: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "${stringResource(R.string.templates_live_preview_title)}: ${template.displayName}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        StatusChip(
            text = if (isRealBill) "Your Latest Bill" else "Sample GST Bill",
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun TemplateChoiceCard(
    template: InvoiceTemplate,
    isSelected: Boolean,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "template_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "template_bg",
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("template_card_${template.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Miniature visual wireframe thumbnail
            Box(modifier = Modifier.fillMaxWidth()) {
                TemplateThumbnailPreview(
                    template = template,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                )
                if (isSelected) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Selected template",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = template.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isActive) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.templates_active_badge),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Text(
                text = template.tagline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp,
            )
        }
    }
}

@Composable
private fun TemplateThumbnailPreview(
    template: InvoiceTemplate,
    modifier: Modifier = Modifier,
) {
    val lineDark = Color(0xFF334155)
    val lineLight = Color(0xFFCBD5E1)
    val navy = Color(0xFF0F2D52)
    val amber = Color(0xFFD97706)
    val teal = Color(0xFF0F766E)

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, lineLight),
        modifier = modifier,
    ) {
        when (template) {
            InvoiceTemplate.CLASSIC_GST -> {
                // Boxed Tally/Vyapar GST grid thumbnail
                Column(
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(34.dp)
                            .height(4.dp)
                            .background(lineDark, RoundedCornerShape(2.dp)),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(1.dp, lineDark),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().weight(0.32f)) {
                            Box(modifier = Modifier.weight(1.2f).fillMaxHeight().padding(3.dp)) {
                                Box(Modifier.size(10.dp).background(lineLight, CircleShape))
                                Box(Modifier.align(Alignment.CenterEnd).width(28.dp).height(3.dp).background(lineDark))
                            }
                            Box(Modifier.width(1.dp).fillMaxHeight().background(lineDark))
                            Box(modifier = Modifier.weight(1f).fillMaxHeight().padding(3.dp)) {
                                Box(Modifier.fillMaxWidth(0.7f).height(3.dp).background(lineLight))
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(lineDark))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.14f)
                                .background(Color(0xFFE2E8F0)),
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(lineDark))
                        Row(modifier = Modifier.fillMaxWidth().weight(0.34f)) {
                            Box(Modifier.weight(1.6f).fillMaxHeight())
                            Box(Modifier.width(1.dp).fillMaxHeight().background(lineDark))
                            Box(Modifier.weight(0.8f).fillMaxHeight())
                            Box(Modifier.width(1.dp).fillMaxHeight().background(lineDark))
                            Box(Modifier.weight(0.9f).fillMaxHeight())
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(lineDark))
                        Box(modifier = Modifier.fillMaxWidth().weight(0.2f).padding(3.dp)) {
                            Box(Modifier.align(Alignment.CenterEnd).width(24.dp).height(4.dp).background(lineDark))
                        }
                    }
                }
            }

            InvoiceTemplate.SIMPLE -> {
                // Clean minimalist dividers thumbnail
                Column(
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.width(42.dp).height(5.dp).background(lineDark, RoundedCornerShape(2.dp)))
                        Box(Modifier.width(24.dp).height(5.dp).background(lineLight, RoundedCornerShape(2.dp)))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineLight))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).height(12.dp).background(Color(0xFFF8FAFC), RoundedCornerShape(3.dp)))
                        Box(Modifier.weight(1f).height(12.dp).background(Color(0xFFF8FAFC), RoundedCornerShape(3.dp)))
                    }
                    Box(Modifier.fillMaxWidth().height(7.dp).background(Color(0xFFF1F5F9), RoundedCornerShape(2.dp)))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineLight))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(lineLight))
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .width(44.dp)
                            .height(6.dp)
                            .background(lineDark, RoundedCornerShape(2.dp)),
                    )
                }
            }

            InvoiceTemplate.PROFESSIONAL -> {
                // Navy Executive header banner thumbnail
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(24.dp).background(navy).padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(40.dp).height(5.dp).background(Color.White, RoundedCornerShape(2.dp)))
                        Box(Modifier.width(22.dp).height(5.dp).background(Color(0xFFFDE68A), RoundedCornerShape(2.dp)))
                    }
                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(amber))
                    Column(
                        modifier = Modifier.fillMaxSize().padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().height(14.dp).background(Color(0xFFEEF3F9), RoundedCornerShape(2.dp)))
                        Box(Modifier.fillMaxWidth().height(8.dp).background(navy))
                        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFFF8FAFC)))
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .align(Alignment.End)
                                .width(46.dp)
                                .height(10.dp)
                                .background(navy, RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }

            InvoiceTemplate.MODERN -> {
                // Emerald + Amber top accent & rounded cards thumbnail
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxWidth().height(5.dp)) {
                        Box(Modifier.weight(0.72f).fillMaxHeight().background(teal))
                        Box(Modifier.weight(0.28f).fillMaxHeight().background(amber))
                    }
                    Column(
                        modifier = Modifier.fillMaxSize().padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Box(Modifier.width(38.dp).height(6.dp).background(lineDark, RoundedCornerShape(3.dp)))
                            Box(Modifier.width(30.dp).height(12.dp).background(Color(0xFFF0FDFA), RoundedCornerShape(4.dp)).border(0.8.dp, teal, RoundedCornerShape(4.dp)))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.weight(1f).height(14.dp).background(Color(0xFFF0FDFA), RoundedCornerShape(4.dp)))
                            Box(Modifier.weight(1f).height(14.dp).background(Color(0xFFF8FAFC), RoundedCornerShape(4.dp)))
                        }
                        Box(Modifier.fillMaxWidth().height(8.dp).background(teal, RoundedCornerShape(4.dp)))
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .align(Alignment.End)
                                .width(48.dp)
                                .height(11.dp)
                                .background(teal, RoundedCornerShape(5.dp)),
                        )
                    }
                }
            }
        }
    }
}

private fun buildDemoSampleInvoice(): Invoice {
    val raw = Invoice(
        id = "demo_preview",
        invoiceNumber = "1534",
        invoiceDate = "01/10/2026",
        billType = BillType.SALE.name,
        paymentStatus = PaymentStatus.PAID.name,
        paymentMode = "NEFT / Bank Transfer",
        vehicleNumber = "RJ32GD0192",
        buyerName = "Rajeev Prakash Singh",
        buyerAddress = "00, HISAMPUR, LINE BAZAR JAUNPUR",
        buyerCityPin = "JAUNPUR, UTTAR PRADESH - 222002",
        buyerGstin = "09CKOPS7953J1Z3",
        buyerState = "Uttar Pradesh",
        buyerMobile = "9198326800",
        consigneeName = "Technocraft Ventures Limited, Kotputli",
        consigneeState = "Rajasthan",
        taxType = TaxType.IGST.name,
        items = listOf(
            InvoiceLineItem(
                description = "20mm Grit",
                hsnSac = "251710",
                quantity = 43.995,
                rate = 730.00,
                unit = "TON",
                gstRate = 5.0,
            ),
        ),
    )
    return IndianGstCalculator.recalculateInvoice(raw, enableRoundOff = true)
}
