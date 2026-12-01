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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.InventoryItem
import com.example.model.StockMovement
import com.example.model.UiState
import com.example.ui.theme.MonoAmountStyle
import com.example.ui.theme.MonoCodeStyle
import com.example.util.IndianGstCalculator
import java.text.SimpleDateFormat
import java.util.Locale

private enum class StockFilter(val label: String) {
    ALL("All"),
    LOW("Low Stock"),
    OUT("Out / Negative"),
}

@Composable
fun InventoryScreen(
    inventoryState: UiState<List<InventoryItem>>,
    movementsState: UiState<List<StockMovement>>,
    onSaveItem: (InventoryItem) -> Unit,
    onAdjustStock: (InventoryItem, Double, String) -> Unit,
    onDeleteItem: (String) -> Unit,
) {
    var selectedTab by remember { mutableStateOf(0) } // 0 = Stock Items, 1 = Auto Ledger
    var searchQuery by remember { mutableStateOf("") }
    var stockFilter by remember { mutableStateOf(StockFilter.ALL) }

    var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
    var showItemDialog by remember { mutableStateOf(false) }
    var adjustingItem by remember { mutableStateOf<InventoryItem?>(null) }

    val allItems = (inventoryState as? UiState.Success)?.data ?: emptyList()
    val allMovements = (movementsState as? UiState.Success)?.data ?: emptyList()

    val filteredItems = remember(allItems, searchQuery, stockFilter) {
        allItems.filter { item ->
            val matchesFilter = when (stockFilter) {
                StockFilter.ALL -> true
                StockFilter.LOW -> item.currentStock > 0.0 && item.currentStock <= item.minStockAlert
                StockFilter.OUT -> item.currentStock <= 0.0
            }
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.name.contains(q, ignoreCase = true) ||
                item.hsnSac.contains(q, ignoreCase = true) ||
                item.category.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val totalValue = remember(allItems) {
        allItems.sumOf { it.currentStock.coerceAtLeast(0.0) * (if (it.purchaseRate > 0) it.purchaseRate else it.saleRate) }
    }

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
                    Text("Inventory & Auto Stock", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${allItems.size} items • Value ${IndianGstCalculator.formatIndianCurrency(totalValue)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(
                    onClick = {
                        editingItem = null
                        showItemDialog = true
                    },
                    modifier = Modifier.testTag("add_inventory_item_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Item")
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Filled.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("inventory_tab_items"),
                ) {
                    Text("Stock (${allItems.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("inventory_tab_ledger"),
                ) {
                    Text("Auto Ledger (${allMovements.size})")
                }
            }

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search item name, HSN/SAC, category...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search inventory") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("inventory_search_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StockFilter.entries.forEach { f ->
                        FilterChip(
                            selected = stockFilter == f,
                            onClick = { stockFilter = f },
                            label = { Text(f.label) },
                        )
                    }
                }
            }
        }

        if (selectedTab == 0) {
            when (inventoryState) {
                is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(inventoryState.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    if (filteredItems.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                Text("No Inventory Items Found", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Add items manually or bulk-upload old bills — KhataBill automatically creates & updates stock.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filteredItems, key = { it.id }) { item ->
                                InventoryItemCard(
                                    item = item,
                                    onAdjust = { adjustingItem = item },
                                    onEdit = {
                                        editingItem = item
                                        showItemDialog = true
                                    },
                                    onDelete = { onDeleteItem(item.id) },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            when (movementsState) {
                is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(movementsState.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    if (allMovements.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Stock movement history will appear automatically whenever you save a Sale, Purchase, Bulk Import, or Adjustment.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(allMovements, key = { it.id }) { mov ->
                                StockMovementCard(mov)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showItemDialog) {
        InventoryItemEditorDialog(
            initial = editingItem,
            onDismiss = { showItemDialog = false },
            onSave = { item ->
                showItemDialog = false
                onSaveItem(item)
            },
        )
    }

    adjustingItem?.let { item ->
        StockAdjustDialog(
            item = item,
            onDismiss = { adjustingItem = null },
            onConfirm = { delta, note ->
                adjustingItem = null
                onAdjustStock(item, delta, note)
            },
        )
    }
}

@Composable
private fun InventoryItemCard(
    item: InventoryItem,
    onAdjust: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val isOut = item.currentStock <= 0.0
    val isLow = !isOut && item.currentStock <= item.minStockAlert
    val statusText = when {
        isOut -> "OUT OF STOCK"
        isLow -> "LOW STOCK"
        else -> "IN STOCK"
    }
    val statusContainer = when {
        isOut -> MaterialTheme.colorScheme.errorContainer
        isLow -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val statusContent = when {
        isOut -> MaterialTheme.colorScheme.onErrorContainer
        isLow -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onTertiaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("inventory_card_${item.name}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "HSN: ${item.hsnSac.ifBlank { "-" }} • GST ${item.gstRate.toInt()}% • Sale ₹${IndianGstCalculator.formatIndianCurrency(item.saleRate, false)}/${item.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${IndianGstCalculator.formatQty(item.currentStock)} ${item.unit}",
                        style = MonoAmountStyle,
                        color = if (isOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    StatusChip(statusText, statusContainer, statusContent)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onAdjust,
                    modifier = Modifier.height(40.dp).testTag("adjust_stock_button_${item.name}"),
                ) {
                    Text("Adjust Stock (+/-)")
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit item", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StockMovementCard(mov: StockMovement) {
    val isPositive = mov.quantityDelta >= 0
    val dateStr = remember(mov.createdAt) {
        mov.createdAt?.toDate()?.let {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(it)
        } ?: "Just now"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(
                        text = mov.movementType.replace("_", " "),
                        container = if (isPositive) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer,
                        content = if (isPositive) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                    )
                    if (mov.referenceInvoiceNo.isNotBlank()) {
                        Text("#${mov.referenceInvoiceNo}", style = MonoCodeStyle)
                    }
                }
                Text(mov.itemName, style = MaterialTheme.typography.titleSmall)
                if (mov.partyName.isNotBlank() || mov.note.isNotBlank()) {
                    Text(
                        text = listOf(mov.partyName, mov.note).filter { it.isNotBlank() }.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(dateStr, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                val sign = if (isPositive) "+" else ""
                Text(
                    text = "$sign${IndianGstCalculator.formatQty(mov.quantityDelta)} ${mov.unit}",
                    style = MonoAmountStyle,
                    color = if (isPositive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "Bal: ${IndianGstCalculator.formatQty(mov.balanceAfter)}",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StockAdjustDialog(
    item: InventoryItem,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit,
) {
    var addMode by remember { mutableStateOf(true) }
    var qtyText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust Stock: ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current Balance: ${IndianGstCalculator.formatQty(item.currentStock)} ${item.unit}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = addMode,
                        onClick = { addMode = true },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Stock In (+)") },
                    )
                    FilterChip(
                        selected = !addMode,
                        onClick = { addMode = false },
                        leadingIcon = { Icon(Icons.Filled.Remove, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Stock Out (-)") },
                    )
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity (${item.unit}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("stock_adjust_qty_input"),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Reason / Note") },
                    placeholder = { Text("e.g., Crusher yard unloading") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = qtyText.toDoubleOrNull() ?: 0.0
                    if (q > 0.0) {
                        onConfirm(if (addMode) q else -q, note)
                    }
                },
                modifier = Modifier.testTag("confirm_stock_adjust_button"),
            ) {
                Text("Update Stock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun InventoryItemEditorDialog(
    initial: InventoryItem?,
    onDismiss: () -> Unit,
    onSave: (InventoryItem) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var hsnSac by remember { mutableStateOf(initial?.hsnSac ?: "") }
    var unit by remember { mutableStateOf(initial?.unit ?: "TON") }
    var stockText by remember { mutableStateOf(initial?.currentStock?.let { IndianGstCalculator.formatQty(it) } ?: "0") }
    var minAlertText by remember { mutableStateOf(initial?.minStockAlert?.let { IndianGstCalculator.formatQty(it) } ?: "10") }
    var saleRateText by remember { mutableStateOf(initial?.saleRate?.takeIf { it > 0 }?.toString() ?: "") }
    var purchaseRateText by remember { mutableStateOf(initial?.purchaseRate?.takeIf { it > 0 }?.toString() ?: "") }
    var gstText by remember { mutableStateOf((initial?.gstRate ?: 5.0).toInt().toString()) }
    var category by remember { mutableStateOf(initial?.category ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Inventory Item" else "Edit Inventory Item") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item Name *") },
                    placeholder = { Text("e.g., 20mm Grit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("inv_item_name_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(hsnSac, { hsnSac = it }, label = { Text("HSN/SAC") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(unit, { unit = it.uppercase() }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { stockText = it },
                        label = { Text("Opening / Stock") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = minAlertText,
                        onValueChange = { minAlertText = it },
                        label = { Text("Min Alert") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = saleRateText,
                        onValueChange = { saleRateText = it },
                        label = { Text("Sale Rate (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = purchaseRateText,
                        onValueChange = { purchaseRateText = it },
                        label = { Text("Purchase Rate") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gstText,
                        onValueChange = { gstText = it },
                        label = { Text("GST %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f),
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            (initial ?: InventoryItem()).copy(
                                name = name.trim(),
                                hsnSac = hsnSac.trim(),
                                unit = unit.trim().uppercase().ifBlank { "PCS" },
                                currentStock = stockText.toDoubleOrNull() ?: 0.0,
                                minStockAlert = minAlertText.toDoubleOrNull() ?: 10.0,
                                saleRate = saleRateText.toDoubleOrNull() ?: 0.0,
                                purchaseRate = purchaseRateText.toDoubleOrNull() ?: 0.0,
                                gstRate = gstText.toDoubleOrNull() ?: 0.0,
                                category = category.trim(),
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("save_inv_item_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
