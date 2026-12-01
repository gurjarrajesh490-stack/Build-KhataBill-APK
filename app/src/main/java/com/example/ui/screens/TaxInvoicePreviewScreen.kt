package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.Invoice
import com.example.model.InvoiceTemplate
import com.example.model.PaymentStatus
import com.example.ui.components.TaxInvoiceSheet
import com.example.util.TaxInvoicePdfGenerator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxInvoicePreviewScreen(
    invoice: Invoice,
    profile: BusinessProfile,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenTemplates: () -> Unit,
    onTogglePaid: () -> Unit,
    onDelete: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var showDeleteDialog by remember { mutableStateOf(false) }

    val activeTemplate = remember(profile.invoiceTemplate) {
        InvoiceTemplate.fromRaw(profile.invoiceTemplate)
    }

    val logoBitmap = remember(profile.logoBase64) {
        if (profile.logoBase64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(profile.logoBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val signatureBitmap = remember(profile.signatureBase64) {
        if (profile.signatureBase64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(profile.signatureBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    val isPaid = invoice.paymentStatus == PaymentStatus.PAID.name

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (invoice.billType == BillType.PURCHASE.name) {
                                "Purchase #${invoice.invoiceNumber}"
                            } else {
                                "Invoice #${invoice.invoiceNumber}"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "${invoice.invoiceDate} • ${invoice.paymentStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("preview_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenTemplates,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("preview_change_template_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "Choose invoice template",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.testTag("preview_edit_button")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit invoice")
                    }
                    IconButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.testTag("preview_delete_button"),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete invoice")
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onTogglePaid,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("preview_toggle_paid_button"),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPaid) "Mark Unpaid" else "Mark Paid")
                    }
                    Button(
                        onClick = {
                            TaxInvoicePdfGenerator.generateAndSharePdf(context, invoice, profile, activeTemplate)
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Failed to export PDF")
                                }
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("preview_share_pdf_button"),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF")
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Active Template Strip with 1-tap Change Template
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Template: ${activeTemplate.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = onOpenTemplates,
                        modifier = Modifier.testTag("preview_banner_change_template"),
                    ) {
                        Text("Change")
                    }
                }
            }

            if (invoice.stockUpdated) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (invoice.billType == BillType.SALE.name) {
                            "Inventory stock automatically deducted for this Sale Invoice."
                        } else {
                            "Inventory stock automatically added for this Purchase Bill."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            TaxInvoiceSheet(
                invoice = invoice,
                profile = profile,
                template = activeTemplate,
                logoBitmap = logoBitmap,
                signatureBitmap = signatureBitmap,
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Invoice #${invoice.invoiceNumber}?") },
            text = {
                Text(
                    if (invoice.stockUpdated) {
                        "This will delete the invoice and automatically reverse its stock impact in your Inventory."
                    } else {
                        "This invoice will be permanently removed."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("confirm_delete_invoice_button"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }
}
