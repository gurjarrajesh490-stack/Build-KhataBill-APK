package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.BillType
import com.example.model.Invoice
import com.example.model.InvoiceSource
import com.example.model.PaymentStatus
import com.example.model.UiState
import com.example.ui.theme.MonoAmountStyle
import com.example.util.IndianGstCalculator

private enum class BillFilter(val label: String) {
    ALL("All"),
    SALES("Sales"),
    PURCHASES("Purchases"),
    UNPAID("Unpaid"),
    IMPORTED("Bulk Imported"),
}

@Composable
fun BillsScreen(
    invoicesState: UiState<List<Invoice>>,
    onOpenInvoice: (Invoice) -> Unit,
    onCreateSale: () -> Unit,
    onCreatePurchase: () -> Unit,
    onOpenBulkUpload: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(BillFilter.ALL) }

    val allInvoices = (invoicesState as? UiState.Success)?.data ?: emptyList()

    val filtered = remember(allInvoices, searchQuery, selectedFilter) {
        allInvoices.filter { inv ->
            val matchesFilter = when (selectedFilter) {
                BillFilter.ALL -> true
                BillFilter.SALES -> inv.billType == BillType.SALE.name
                BillFilter.PURCHASES -> inv.billType == BillType.PURCHASE.name
                BillFilter.UNPAID -> inv.paymentStatus != PaymentStatus.PAID.name
                BillFilter.IMPORTED -> inv.source != InvoiceSource.MANUAL.name
            }
            val q = searchQuery.trim()
            val matchesSearch = q.isEmpty() ||
                inv.invoiceNumber.contains(q, ignoreCase = true) ||
                inv.buyerName.contains(q, ignoreCase = true) ||
                inv.consigneeName.contains(q, ignoreCase = true) ||
                inv.vehicleNumber.contains(q, ignoreCase = true) ||
                inv.items.any { it.description.contains(q, ignoreCase = true) }
            matchesFilter && matchesSearch
        }
    }

    val filteredTotal = remember(filtered) { filtered.sumOf { it.grandTotal } }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Tax Invoices & Bills",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "${filtered.size} bills • ${IndianGstCalculator.formatIndianCurrency(filteredTotal)}",
                        style = MonoAmountStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(
                    onClick = onOpenBulkUpload,
                    modifier = Modifier.testTag("bills_bulk_upload_button"),
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = "Bulk upload", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Bulk")
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search invoice #, buyer, consignee, vehicle #...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search bills") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("bills_search_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BillFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("bill_filter_${filter.name.lowercase()}"),
                    )
                }
            }
        }

        when (invoicesState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = invoicesState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            is UiState.Success -> {
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ReceiptLong,
                                    contentDescription = "Empty bills",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Text(
                                    text = if (allInvoices.isEmpty()) "No Bills Recorded Yet" else "No Matching Bills",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = onCreateSale) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Sale Bill")
                                    }
                                    OutlinedButton(onClick = onCreatePurchase) {
                                        Text("Purchase Bill")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { invoice ->
                            InvoiceSummaryCard(
                                invoice = invoice,
                                onClick = { onOpenInvoice(invoice) },
                            )
                        }
                    }
                }
            }
        }
    }
}
