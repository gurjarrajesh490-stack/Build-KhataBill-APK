package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BillType
import com.example.model.BulkBillDraft
import com.example.ui.theme.MonoAmountStyle
import com.example.ui.theme.MonoCodeStyle
import com.example.util.IndianGstCalculator
import com.example.util.TaxInvoicePdfGenerator
import com.example.viewmodel.BulkUploadUiState

@Composable
fun BulkUploadScreen(
    bulkState: BulkUploadUiState,
    onSetDefaultBillType: (BillType) -> Unit,
    onSetAutoUpdateStock: (Boolean) -> Unit,
    onSetAutoCreateMissing: (Boolean) -> Unit,
    onScanImages: (List<android.net.Uri>) -> Unit,
    onImportFiles: (List<android.net.Uri>) -> Unit,
    onParsePastedText: (String, Boolean) -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleDraftType: (String) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onClearQueue: () -> Unit,
    onCommitImport: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var pastedText by remember { mutableStateOf("") }

    // Zero-permission Android Photo Picker (supports multi-select of old bill photos!)
    val multiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
        onResult = { uris -> if (uris.isNotEmpty()) onScanImages(uris) },
    )

    // Zero-permission Storage Access Framework multi-document picker (PDF, CSV, TSV, JSON, TXT, Excel-CSV)
    val multiFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) onImportFiles(uris) },
    )

    val selectedCount = remember(bulkState.queue) { bulkState.queue.count { it.selected } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Bulk Upload Old Bills", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Upload old bills in ANY format — multiple photos, multi-page PDFs (up to 60 pages), Tally XML/TXT, CSV, Excel, JSON, or pasted text. Works both offline (on-device OCR) and online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (bulkState.processing) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = bulkState.progressMessage.ifBlank { "Processing bills..." },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (!bulkState.errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = bulkState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // Upload Options Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("1. Choose Default Bill Type", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BillType.entries.forEach { t ->
                            FilterChip(
                                selected = bulkState.defaultBillType == t,
                                onClick = { onSetDefaultBillType(t) },
                                modifier = Modifier.weight(1f),
                                label = {
                                    Text(
                                        text = if (t == BillType.SALE) "Sale (Stock Out)" else "Purchase (In)",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }

                    HorizontalDivider()
                    Text("2. Pick Multiple Bills (Any Format)", style = MaterialTheme.typography.titleSmall)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                multiPhotoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !bulkState.processing,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("bulk_pick_photos_button"),
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Bill Photos",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                multiFileLauncher.launch(arrayOf("*/*"))
                            },
                            enabled = !bulkState.processing,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("bulk_pick_files_button"),
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "PDF / CSV / TXT",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            TaxInvoicePdfGenerator.exportAndShareCsvTemplate(context)
                                .onFailure { onShowMessage(it.localizedMessage ?: "Failed to export CSV template") }
                        },
                        modifier = Modifier.testTag("export_csv_template_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download / Share Sample Bulk CSV Template")
                    }
                }
            }
        }

        // Paste Any Format Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Or Paste Any Bill Format (CSV / Excel / Tally / WhatsApp)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = pastedText,
                        onValueChange = { pastedText = it },
                        placeholder = {
                            Text("Paste multiple bills from Excel, CSV, JSON, or raw bill text here...")
                        },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("bulk_paste_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onParsePastedText(pastedText, false) },
                            enabled = !bulkState.processing && pastedText.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("bulk_parse_text_button"),
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parse CSV/Text")
                        }
                        Button(
                            onClick = { onParsePastedText(pastedText, true) },
                            enabled = !bulkState.processing && pastedText.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("bulk_ai_parse_button"),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Smart Parse")
                        }
                    }
                }
            }
        }

        // Stock Sync Settings Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Update Inventory Stock", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Deduct stock for Sales & add stock for Purchases on import",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = bulkState.autoUpdateStock,
                            onCheckedChange = onSetAutoUpdateStock,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Create Missing Inventory Items", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Adds new items from old bills directly into your Inventory",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = bulkState.autoCreateMissingItems,
                            onCheckedChange = onSetAutoCreateMissing,
                        )
                    }
                }
            }
        }

        // Review Queue Section
        if (bulkState.queue.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Review Queue (${bulkState.queue.size} bills)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onClearQueue) {
                        Text("Clear All", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            items(bulkState.queue, key = { it.localId }) { draft ->
                BulkDraftCard(
                    draft = draft,
                    onToggleSelect = { onToggleSelect(draft.localId) },
                    onToggleType = { onToggleDraftType(draft.localId) },
                    onRemove = { onRemoveDraft(draft.localId) },
                )
            }

            item {
                Button(
                    onClick = onCommitImport,
                    enabled = !bulkState.processing && selectedCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("commit_bulk_import_button"),
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Import $selectedCount Bill(s) & Sync Stock",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun BulkDraftCard(
    draft: BulkBillDraft,
    onToggleSelect: () -> Unit,
    onToggleType: () -> Unit,
    onRemove: () -> Unit,
) {
    val inv = draft.invoice
    val isSale = inv.billType == BillType.SALE.name

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (draft.selected) 1.5.dp else 1.dp,
            color = if (draft.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.selected, onCheckedChange = { onToggleSelect() })
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("#${inv.invoiceNumber}", style = MonoCodeStyle, fontWeight = FontWeight.Bold)
                            Text("• ${inv.invoiceDate}", style = MaterialTheme.typography.bodySmall)
                            StatusChip(
                                text = draft.sourceFormat,
                                container = MaterialTheme.colorScheme.surfaceVariant,
                                content = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(inv.buyerName, style = MaterialTheme.typography.titleSmall)
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val desc = inv.items.joinToString(", ") {
                        "${it.description} (${IndianGstCalculator.formatQty(it.quantity)} ${it.unit})"
                    }
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (inv.vehicleNumber.isNotBlank()) {
                        Text("Vehicle: ${inv.vehicleNumber}", style = MonoCodeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = IndianGstCalculator.formatIndianCurrency(inv.grandTotal),
                        style = MonoAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                    )
                    TextButton(onClick = onToggleType) {
                        Text(
                            text = if (isSale) "SALE (Tap to switch)" else "PURCHASE (Tap to switch)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}
