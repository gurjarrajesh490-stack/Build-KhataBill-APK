package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.PaymentStatus
import com.example.model.Party
import com.example.model.TaxType
import com.example.ui.components.AiSmartScanDialog
import com.example.ui.theme.MonoAmountStyle
import com.example.util.IndianGstCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceEditorScreen(
    initialInvoice: Invoice?,
    defaultBillType: BillType,
    profile: BusinessProfile,
    inventory: List<InventoryItem>,
    parties: List<Party>,
    busy: Boolean,
    onBack: () -> Unit,
    onSave: (Invoice, Boolean) -> Unit,
    initialCustomer: Party? = null,
    onQuickAddCustomer: (Party) -> Unit = {},
    existingInvoices: List<Invoice> = emptyList(),
    aiSmartScanEnabled: Boolean = true,
    openAiScanOnStart: Boolean = false,
    onScanOrderImage: suspend (Uri, BillType) -> Result<Invoice> = { _, _ -> Result.failure(UnsupportedOperationException()) },
    onScanOrderText: suspend (String, BillType) -> Result<Invoice> = { _, _ -> Result.failure(UnsupportedOperationException()) },
) {
    BackHandler(onBack = onBack)

    val isEdit = initialInvoice != null && initialInvoice.id.isNotBlank()
    var billType by remember {
        mutableStateOf(
            if (initialInvoice != null) BillType.fromRaw(initialInvoice.billType) else defaultBillType,
        )
    }
    val initialSuggestedInvNo = remember(initialInvoice, existingInvoices, profile, defaultBillType) {
        initialInvoice?.invoiceNumber?.takeIf { it.isNotBlank() }
            ?: IndianGstCalculator.suggestNextInvoiceNumber(
                existingInvoices = existingInvoices,
                billType = defaultBillType,
                profile = profile,
            )
    }

    var invoiceNumber by remember { mutableStateOf(initialSuggestedInvNo) }
    var hasManuallyEditedInvoiceNo by remember { mutableStateOf(isEdit) }
    var invoiceDate by remember { mutableStateOf(initialInvoice?.invoiceDate?.ifBlank { IndianGstCalculator.todayFormatted() } ?: IndianGstCalculator.todayFormatted()) }
    var paymentStatus by remember { mutableStateOf(PaymentStatus.fromRaw(initialInvoice?.paymentStatus)) }
    var paymentMode by remember { mutableStateOf(initialInvoice?.paymentMode ?: "Credit") }
    var ewayBillNumber by remember { mutableStateOf(initialInvoice?.ewayBillNumber ?: "") }
    var deliveryNote by remember { mutableStateOf(initialInvoice?.deliveryNote ?: "") }
    var vehicleNumber by remember { mutableStateOf(initialInvoice?.vehicleNumber ?: "") }

    // Buyer (Bill To) — prefilled from initialInvoice or selected initialCustomer
    var buyerName by remember { mutableStateOf(initialInvoice?.buyerName ?: initialCustomer?.name ?: "") }
    var buyerAddress by remember { mutableStateOf(initialInvoice?.buyerAddress ?: initialCustomer?.address ?: "") }
    var buyerCityPin by remember { mutableStateOf(initialInvoice?.buyerCityPin ?: initialCustomer?.cityPin ?: "") }
    var buyerGstin by remember { mutableStateOf(initialInvoice?.buyerGstin ?: initialCustomer?.gstin ?: "") }
    var buyerState by remember { mutableStateOf(initialInvoice?.buyerState ?: initialCustomer?.state ?: "") }
    var buyerMobile by remember { mutableStateOf(initialInvoice?.buyerMobile ?: initialCustomer?.mobile ?: "") }

    // Consignee (Ship To) — "Same as Billing Address" checked by default unless separate shipping address exists
    val initBillingCombined = listOf(buyerAddress, buyerCityPin).filter { it.isNotBlank() }.joinToString(", ")
    val initShipAddrRaw = initialInvoice?.consigneeAddress ?: initialCustomer?.consigneeAddress ?: ""
    val initShipNameRaw = initialInvoice?.consigneeName ?: initialCustomer?.consigneeName ?: ""
    val hasDistinctInitialShipping = initShipAddrRaw.isNotBlank() &&
        !initShipAddrRaw.trim().equals(initBillingCombined.trim(), ignoreCase = true) &&
        !initShipAddrRaw.trim().equals(buyerAddress.trim(), ignoreCase = true)

    var sameAsBillingAddress by remember { mutableStateOf(!hasDistinctInitialShipping) }
    var consigneeName by remember { mutableStateOf(initShipNameRaw) }
    var consigneeAddress by remember { mutableStateOf(initShipAddrRaw) }
    var consigneeState by remember { mutableStateOf(initialInvoice?.consigneeState ?: initialCustomer?.consigneeState ?: "") }

    // Dispatch Details
    var showDispatchFields by remember { mutableStateOf(false) }
    var buyerOrderNo by remember { mutableStateOf(initialInvoice?.buyerOrderNo ?: "") }
    var buyerOrderDate by remember { mutableStateOf(initialInvoice?.buyerOrderDate ?: "") }
    var dispatchDocNo by remember { mutableStateOf(initialInvoice?.dispatchDocNo ?: "") }
    var deliveryNoteDate by remember { mutableStateOf(initialInvoice?.deliveryNoteDate ?: "") }
    var dispatchedThrough by remember { mutableStateOf(initialInvoice?.dispatchedThrough ?: "") }
    var destination by remember { mutableStateOf(initialInvoice?.destination ?: "") }
    var termsOfDelivery by remember { mutableStateOf(initialInvoice?.termsOfDelivery ?: "") }
    var notes by remember { mutableStateOf(initialInvoice?.notes ?: "") }

    var taxType by remember {
        mutableStateOf(
            if (initialInvoice != null) TaxType.fromRaw(initialInvoice.taxType)
            else IndianGstCalculator.detectTaxType(profile.state, buyerState),
        )
    }
    var autoUpdateStock by remember { mutableStateOf(initialInvoice?.stockUpdated ?: true) }
    var items by remember { mutableStateOf(initialInvoice?.items ?: emptyList()) }

    var showPartyPicker by remember { mutableStateOf(false) }
    var showQuickAddCustomerDialog by remember { mutableStateOf(false) }
    var showAddItemDialog by remember { mutableStateOf(false) }
    var showAiSmartScanDialog by remember { mutableStateOf(openAiScanOnStart) }
    var aiScanBannerMessage by remember { mutableStateOf<String?>(null) }
    var editingItemIndex by remember { mutableStateOf<Int?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val isDuplicateInvoiceNo = remember(invoiceNumber, existingInvoices, initialInvoice?.id) {
        IndianGstCalculator.isDuplicateInvoiceNumber(
            candidate = invoiceNumber,
            existingInvoices = existingInvoices,
            excludeInvoiceId = initialInvoice?.id.orEmpty(),
        )
    }

    val effectiveBillingAddress = remember(buyerAddress, buyerCityPin) {
        listOf(buyerAddress.trim(), buyerCityPin.trim()).filter { it.isNotBlank() }.distinct().joinToString(", ")
    }
    val effectiveConsigneeName = if (sameAsBillingAddress) buyerName.trim() else consigneeName.trim().ifBlank { buyerName.trim() }
    val effectiveConsigneeAddress = if (sameAsBillingAddress) effectiveBillingAddress else consigneeAddress.trim().ifBlank { effectiveBillingAddress }
    val effectiveConsigneeState = if (sameAsBillingAddress) {
        buyerState.trim().ifBlank { IndianGstCalculator.stateNameFromGstin(buyerGstin) }
    } else {
        consigneeState.trim().ifBlank { buyerState.trim() }
    }

    val liveCalculated = remember(
        invoiceNumber, invoiceDate, billType, paymentStatus, paymentMode, ewayBillNumber,
        deliveryNote, vehicleNumber, buyerName, buyerAddress, buyerCityPin, buyerGstin,
        buyerState, buyerMobile, effectiveConsigneeName, effectiveConsigneeAddress, effectiveConsigneeState,
        buyerOrderNo, buyerOrderDate, dispatchDocNo, deliveryNoteDate, dispatchedThrough,
        destination, termsOfDelivery, taxType, items, notes,
    ) {
        IndianGstCalculator.recalculateInvoice(
            Invoice(
                id = initialInvoice?.id ?: "",
                userId = initialInvoice?.userId ?: "",
                invoiceNumber = invoiceNumber.trim(),
                invoiceDate = invoiceDate.trim().ifBlank { IndianGstCalculator.todayFormatted() },
                billType = billType.name,
                paymentStatus = paymentStatus.name,
                paymentMode = paymentMode.trim(),
                source = initialInvoice?.source ?: "MANUAL",
                ewayBillNumber = ewayBillNumber.trim(),
                deliveryNote = deliveryNote.trim(),
                vehicleNumber = vehicleNumber.trim().uppercase(),
                buyerName = buyerName.trim(),
                buyerAddress = buyerAddress.trim(),
                buyerCityPin = buyerCityPin.trim(),
                buyerGstin = buyerGstin.trim().uppercase(),
                buyerState = buyerState.trim().ifBlank { IndianGstCalculator.stateNameFromGstin(buyerGstin) },
                buyerMobile = buyerMobile.trim(),
                consigneeName = effectiveConsigneeName,
                consigneeAddress = effectiveConsigneeAddress,
                consigneeState = effectiveConsigneeState,
                buyerOrderNo = buyerOrderNo.trim(),
                buyerOrderDate = buyerOrderDate.trim(),
                dispatchDocNo = dispatchDocNo.trim(),
                deliveryNoteDate = deliveryNoteDate.trim(),
                dispatchedThrough = dispatchedThrough.trim(),
                destination = destination.trim(),
                termsOfDelivery = termsOfDelivery.trim(),
                taxType = taxType.name,
                items = items,
                notes = notes.trim(),
            ),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isEdit) "Edit Bill #${initialInvoice?.invoiceNumber}"
                        else if (billType == BillType.SALE) "New GST Tax Invoice" else "New Purchase Bill",
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp, shadowElevation = 6.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Grand Total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = IndianGstCalculator.formatIndianCurrency(liveCalculated.grandTotal),
                            style = MonoAmountStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Button(
                        onClick = {
                            when {
                                invoiceNumber.isBlank() -> validationError = "Enter an Invoice Number."
                                isDuplicateInvoiceNo -> validationError = "Invoice #${invoiceNumber.trim()} already exists. Enter a unique invoice number."
                                buyerName.isBlank() -> validationError = "Enter Buyer / Party Name."
                                items.isEmpty() -> validationError = "Add at least one goods line item."
                                else -> {
                                    validationError = null
                                    onSave(liveCalculated, autoUpdateStock)
                                }
                            }
                        },
                        enabled = !busy && !isDuplicateInvoiceNo,
                        modifier = Modifier.height(48.dp).testTag("save_invoice_button"),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (busy) "Saving..." else "Save & Update Stock")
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (validationError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (aiSmartScanEnabled) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { showAiSmartScanDialog = true },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("editor_ai_autofill_button"),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.ai_scan_button_label))
                        }
                        Text(
                            text = aiScanBannerMessage
                                ?: "Scan a weighbridge/dharamkanta slip, old bill photo, or paste WhatsApp order text (English/Hindi/Hinglish).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Bill Type & Invoice Meta Card
            EditorSectionCard(title = "Invoice & Transport Details") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillType.entries.forEach { type ->
                        FilterChip(
                            selected = billType == type,
                            onClick = {
                                billType = type
                                if (!isEdit && !hasManuallyEditedInvoiceNo) {
                                    invoiceNumber = IndianGstCalculator.suggestNextInvoiceNumber(
                                        existingInvoices = existingInvoices,
                                        billType = type,
                                        profile = profile,
                                    )
                                }
                            },
                            label = { Text(if (type == BillType.SALE) "Sale Invoice (Stock Out)" else "Purchase Bill (Stock In)") },
                            modifier = Modifier.testTag("editor_type_${type.name.lowercase()}"),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = invoiceNumber,
                        onValueChange = {
                            invoiceNumber = it
                            hasManuallyEditedInvoiceNo = true
                            if (validationError?.contains("Invoice #", ignoreCase = true) == true) {
                                validationError = null
                            }
                        },
                        label = { Text("Invoice No *") },
                        isError = isDuplicateInvoiceNo,
                        supportingText = {
                            if (isDuplicateInvoiceNo) {
                                Text("Duplicate invoice # — must be unique")
                            } else if (!isEdit) {
                                Text("Auto-next • Editable")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("editor_invoice_no"),
                    )
                    OutlinedTextField(
                        value = invoiceDate,
                        onValueChange = { invoiceDate = it },
                        label = { Text("Dated (dd/MM/yyyy)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = vehicleNumber,
                        onValueChange = { vehicleNumber = it.uppercase() },
                        label = { Text("Vehicle Number") },
                        placeholder = { Text("RJ32GD0192") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("editor_vehicle_no"),
                    )
                    OutlinedTextField(
                        value = ewayBillNumber,
                        onValueChange = { ewayBillNumber = it },
                        label = { Text("E-Way Bill No.") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = paymentMode,
                        onValueChange = { paymentMode = it },
                        label = { Text("Mode/Terms of Payment") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = deliveryNote,
                        onValueChange = { deliveryNote = it },
                        label = { Text("Delivery Note") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Payment:", style = MaterialTheme.typography.labelMedium)
                    PaymentStatus.entries.forEach { st ->
                        FilterChip(
                            selected = paymentStatus == st,
                            onClick = { paymentStatus = st },
                            label = { Text(st.name) },
                        )
                    }
                }
            }

            // Buyer (Bill To) Card
            EditorSectionCard(
                title = if (billType == BillType.SALE) "Buyer / Customer (Bill To)" else "Supplier (Bill From)",
                trailingAction = {
                    TextButton(
                        onClick = { showPartyPicker = true },
                        modifier = Modifier.testTag("select_customer_button"),
                    ) {
                        Icon(Icons.Filled.People, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Select Customer")
                    }
                },
            ) {
                OutlinedTextField(
                    value = buyerName,
                    onValueChange = { buyerName = it },
                    label = { Text("Party / Buyer Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editor_buyer_name"),
                )
                OutlinedTextField(
                    value = buyerAddress,
                    onValueChange = { buyerAddress = it },
                    label = { Text("Street Address") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = buyerCityPin,
                    onValueChange = { buyerCityPin = it },
                    label = { Text("City, State & PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = buyerGstin,
                        onValueChange = { buyerGstin = it.uppercase() },
                        label = { Text("Buyer GSTIN") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = buyerMobile,
                        onValueChange = { buyerMobile = it },
                        label = { Text("Mobile") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = buyerState,
                    onValueChange = {
                        buyerState = it
                        taxType = IndianGstCalculator.detectTaxType(profile.state, it)
                    },
                    label = { Text("Buyer State (auto-selects IGST / CGST+SGST)") },
                    placeholder = { Text("e.g., Uttar Pradesh or Rajasthan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editor_buyer_state"),
                )
            }

            // Consignee (Ship To) Card with "Same as Billing Address" Toggle (Checked by Default)
            EditorSectionCard(
                title = "Shipped To / Consignee Address",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            sameAsBillingAddress = !sameAsBillingAddress
                            if (!sameAsBillingAddress && consigneeName.isBlank()) {
                                consigneeName = buyerName
                                consigneeAddress = effectiveBillingAddress
                                consigneeState = buyerState
                            }
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Checkbox(
                            checked = sameAsBillingAddress,
                            onCheckedChange = { checked ->
                                sameAsBillingAddress = checked
                                if (!checked && consigneeName.isBlank()) {
                                    consigneeName = buyerName
                                    consigneeAddress = effectiveBillingAddress
                                    consigneeState = buyerState
                                }
                            },
                            modifier = Modifier.testTag("editor_same_as_billing_checkbox"),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.shipping_same_as_billing),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (sameAsBillingAddress) {
                                    "Auto-filled from Billing Address • Place of Supply: ${IndianGstCalculator.formatStateWithCode(effectiveConsigneeState, buyerGstin).ifBlank { "Auto" }}"
                                } else {
                                    "Enter separate Shipped To / Consignee address below"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = !sameAsBillingAddress) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = consigneeName,
                            onValueChange = { consigneeName = it },
                            label = { Text("Consignee Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("editor_consignee_name"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = consigneeAddress,
                                onValueChange = { consigneeAddress = it },
                                label = { Text("Ship To Address / City") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("editor_consignee_address"),
                            )
                            OutlinedTextField(
                                value = consigneeState,
                                onValueChange = { consigneeState = it },
                                label = { Text("Ship State") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("editor_consignee_state"),
                            )
                        }
                    }
                }
            }

            // Optional Dispatch Details Accordion
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDispatchFields = !showDispatchFields },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Dispatch & Order Details (Optional)", style = MaterialTheme.typography.titleSmall)
                        Icon(
                            imageVector = if (showDispatchFields) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Toggle dispatch fields",
                        )
                    }
                    AnimatedVisibility(visible = showDispatchFields) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(buyerOrderNo, { buyerOrderNo = it }, label = { Text("Buyer's Order No.") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(buyerOrderDate, { buyerOrderDate = it }, label = { Text("Order Date") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(dispatchDocNo, { dispatchDocNo = it }, label = { Text("Dispatched Doc No.") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(deliveryNoteDate, { deliveryNoteDate = it }, label = { Text("Delivery Note Date") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(dispatchedThrough, { dispatchedThrough = it }, label = { Text("Dispatched Through") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(destination, { destination = it }, label = { Text("Destination") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(termsOfDelivery, { termsOfDelivery = it }, label = { Text("Terms of Delivery") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(notes, { notes = it }, label = { Text("Internal Notes") }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // Goods Line Items Card
            EditorSectionCard(
                title = "Description of Goods (${items.size})",
                trailingAction = {
                    Button(
                        onClick = {
                            editingItemIndex = null
                            showAddItemDialog = true
                        },
                        modifier = Modifier.testTag("add_line_item_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Item")
                    }
                },
            ) {
                if (items.isEmpty()) {
                    Text(
                        text = "Tap 'Add Item' to pick from Inventory (with live stock) or enter goods manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    items.forEachIndexed { idx, line ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingItemIndex = idx
                                    showAddItemDialog = true
                                },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${idx + 1}. ${line.description}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "HSN: ${line.hsnSac.ifBlank { "-" }} • ${IndianGstCalculator.formatQty(line.quantity)} ${line.unit} × ₹${IndianGstCalculator.formatIndianCurrency(line.rate, false)} • GST ${line.gstRate.toInt()}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = IndianGstCalculator.formatIndianCurrency(line.taxableAmount),
                                        style = MonoAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                    )
                                    IconButton(
                                        onClick = { items = items.filterIndexed { i, _ -> i != idx } },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "Remove item",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // GST Mode, Live Totals & Automatic Stock Sync Card
            EditorSectionCard(title = "GST Summary & Automatic Stock Update") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaxType.entries.forEach { t ->
                        FilterChip(
                            selected = taxType == t,
                            onClick = { taxType = t },
                            label = {
                                Text(
                                    when (t) {
                                        TaxType.IGST -> "IGST (Inter-State)"
                                        TaxType.CGST_SGST -> "CGST + SGST"
                                        TaxType.EXEMPT -> "Exempt (0%)"
                                    },
                                )
                            },
                        )
                    }
                }

                SummaryRow("Total Qty", IndianGstCalculator.formatQtyFixed3(liveCalculated.totalQty))
                SummaryRow("Taxable Value", IndianGstCalculator.formatIndianCurrency(liveCalculated.taxableValue))
                when (taxType) {
                    TaxType.IGST -> SummaryRow("IGST", IndianGstCalculator.formatIndianCurrency(liveCalculated.igstAmount))
                    TaxType.CGST_SGST -> {
                        SummaryRow("CGST", IndianGstCalculator.formatIndianCurrency(liveCalculated.cgstAmount))
                        SummaryRow("SGST", IndianGstCalculator.formatIndianCurrency(liveCalculated.sgstAmount))
                    }
                    TaxType.EXEMPT -> SummaryRow("GST", "₹0.00")
                }
                SummaryRow("Round Off", IndianGstCalculator.formatIndianCurrency(liveCalculated.roundOff))
                HorizontalDivider()
                SummaryRow(
                    label = "Grand Total",
                    value = IndianGstCalculator.formatIndianCurrency(liveCalculated.grandTotal),
                    bold = true,
                )
                Text(
                    text = liveCalculated.amountInWords,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Update Inventory Stock", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (billType == BillType.SALE) {
                                "Automatically deducts billed quantities from Inventory & records Stock Ledger."
                            } else {
                                "Automatically adds purchased quantities into Inventory & records Stock Ledger."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = autoUpdateStock,
                        onCheckedChange = { autoUpdateStock = it },
                        modifier = Modifier.testTag("editor_auto_stock_switch"),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showPartyPicker) {
        var pickerQuery by remember { mutableStateOf("") }
        val filteredParties = remember(parties, pickerQuery) {
            val q = pickerQuery.trim().lowercase()
            if (q.isEmpty()) parties
            else parties.filter { p ->
                p.name.lowercase().contains(q) ||
                    p.gstin.lowercase().contains(q) ||
                    p.mobile.lowercase().contains(q) ||
                    p.address.lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showPartyPicker = false },
            title = { Text("Select Customer") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = pickerQuery,
                        onValueChange = { pickerQuery = it },
                        placeholder = { Text("Search name, GSTIN, or phone...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customer_picker_search"),
                    )

                    if (filteredParties.isEmpty()) {
                        Text(
                            text = if (parties.isEmpty()) {
                                "No saved customers yet. Tap \"Add Customer\" below to create and select one."
                            } else {
                                "No matching customers found."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        filteredParties.forEach { party ->
                            val addrSummary = listOf(party.address, party.cityPin, party.state)
                                .filter { it.isNotBlank() }
                                .joinToString(", ")
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        buyerName = party.name
                                        buyerAddress = party.address
                                        buyerCityPin = party.cityPin
                                        buyerGstin = party.gstin
                                        buyerState = party.state
                                        buyerMobile = party.mobile
                                        if (party.consigneeName.isNotBlank()) {
                                            consigneeName = party.consigneeName
                                            consigneeAddress = party.consigneeAddress
                                            consigneeState = party.consigneeState
                                        }
                                        taxType = IndianGstCalculator.detectTaxType(profile.state, party.state)
                                        showPartyPicker = false
                                    }
                                    .testTag("pick_customer_item_${party.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = party.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    val meta = listOf(
                                        party.gstin.takeIf { it.isNotBlank() }?.let { "GSTIN: $it" },
                                        party.mobile.takeIf { it.isNotBlank() },
                                    ).filterNotNull().joinToString(" • ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (addrSummary.isNotBlank()) {
                                        Text(
                                            text = addrSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPartyPicker = false
                        showQuickAddCustomerDialog = true
                    },
                    modifier = Modifier.testTag("picker_add_new_customer_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Customer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPartyPicker = false }) { Text("Close") }
            },
        )
    }

    if (showQuickAddCustomerDialog) {
        CustomerEditorDialog(
            initial = null,
            onDismiss = { showQuickAddCustomerDialog = false },
            onSave = { newCustomer ->
                showQuickAddCustomerDialog = false
                onQuickAddCustomer(newCustomer)
                buyerName = newCustomer.name
                buyerAddress = newCustomer.address
                buyerCityPin = newCustomer.cityPin
                buyerGstin = newCustomer.gstin
                buyerState = newCustomer.state
                buyerMobile = newCustomer.mobile
                if (newCustomer.consigneeName.isNotBlank()) {
                    consigneeName = newCustomer.consigneeName
                    consigneeAddress = newCustomer.consigneeAddress
                    consigneeState = newCustomer.consigneeState
                }
                taxType = IndianGstCalculator.detectTaxType(profile.state, newCustomer.state)
            },
        )
    }

    if (showAddItemDialog) {
        LineItemDialog(
            initial = editingItemIndex?.let { items.getOrNull(it) },
            inventory = inventory,
            billType = billType,
            taxType = taxType,
            onDismiss = { showAddItemDialog = false },
            onSave = { line ->
                val computed = IndianGstCalculator.computeLineItem(line, taxType)
                items = if (editingItemIndex != null) {
                    items.mapIndexed { idx, old -> if (idx == editingItemIndex) computed else old }
                } else {
                    items + computed
                }
                showAddItemDialog = false
            },
        )
    }

    if (showAiSmartScanDialog) {
        AiSmartScanDialog(
            onDismiss = { showAiSmartScanDialog = false },
            onScanImage = { uri -> onScanOrderImage(uri, billType) },
            onScanText = { text -> onScanOrderText(text, billType) },
            onExtracted = { scanned ->
                if (scanned.invoiceDate.isNotBlank()) invoiceDate = scanned.invoiceDate
                if (scanned.vehicleNumber.isNotBlank()) vehicleNumber = scanned.vehicleNumber
                if (scanned.ewayBillNumber.isNotBlank()) ewayBillNumber = scanned.ewayBillNumber
                if (scanned.deliveryNote.isNotBlank()) deliveryNote = scanned.deliveryNote
                if (scanned.paymentMode.isNotBlank()) paymentMode = scanned.paymentMode
                if (scanned.buyerName.isNotBlank() && !scanned.buyerName.equals("Scanned Party", ignoreCase = true)) {
                    buyerName = scanned.buyerName
                }
                if (scanned.buyerAddress.isNotBlank()) buyerAddress = scanned.buyerAddress
                if (scanned.buyerCityPin.isNotBlank()) buyerCityPin = scanned.buyerCityPin
                if (scanned.buyerGstin.isNotBlank()) buyerGstin = scanned.buyerGstin
                if (scanned.buyerMobile.isNotBlank()) buyerMobile = scanned.buyerMobile
                val resolvedState = scanned.buyerState.ifBlank { IndianGstCalculator.stateNameFromGstin(scanned.buyerGstin) }
                if (resolvedState.isNotBlank()) {
                    buyerState = resolvedState
                    taxType = IndianGstCalculator.detectTaxType(profile.state, resolvedState)
                } else if (scanned.taxType.isNotBlank()) {
                    taxType = TaxType.fromRaw(scanned.taxType)
                }

                // Only unlock separate Shipping Address if scanned consignee explicitly differs from billing
                val scannedBilling = listOf(scanned.buyerAddress, scanned.buyerCityPin).filter { it.isNotBlank() }.joinToString(", ")
                val hasDistinctShip = scanned.consigneeAddress.isNotBlank() &&
                    !scanned.consigneeAddress.equals(scannedBilling, ignoreCase = true) &&
                    !scanned.consigneeAddress.equals(scanned.buyerAddress, ignoreCase = true)
                if (hasDistinctShip) {
                    sameAsBillingAddress = false
                    consigneeName = scanned.consigneeName.ifBlank { scanned.buyerName }
                    consigneeAddress = scanned.consigneeAddress
                    consigneeState = scanned.consigneeState.ifBlank { resolvedState }
                } else {
                    sameAsBillingAddress = true
                }

                if (scanned.items.isNotEmpty()) {
                    val recomputed = scanned.items.map { IndianGstCalculator.computeLineItem(it, taxType) }
                    items = recomputed
                }
                aiScanBannerMessage = "✨ Auto-filled from AI scan! Review Party, Weight (Ton), Rate & GST before saving."
                validationError = null
                showAiSmartScanDialog = false
            },
        )
    }
}

@Composable
private fun LineItemDialog(
    initial: InvoiceLineItem?,
    inventory: List<InventoryItem>,
    billType: BillType,
    taxType: TaxType,
    onDismiss: () -> Unit,
    onSave: (InvoiceLineItem) -> Unit,
) {
    var selectedInvId by remember { mutableStateOf(initial?.inventoryItemId ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var hsnSac by remember { mutableStateOf(initial?.hsnSac ?: "") }
    var qtyText by remember { mutableStateOf(initial?.quantity?.takeIf { it > 0 }?.let { IndianGstCalculator.formatQty(it) } ?: "") }
    var unit by remember { mutableStateOf(initial?.unit?.ifBlank { "TON" } ?: "TON") }
    var rateText by remember { mutableStateOf(initial?.rate?.takeIf { it > 0 }?.toString() ?: "") }
    var gstText by remember { mutableStateOf((initial?.gstRate ?: 5.0).toInt().toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Goods / Item" else "Edit Line Item") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (inventory.isNotEmpty()) {
                    Text(
                        text = "Quick pick from Inventory:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        inventory.forEach { inv ->
                            FilterChip(
                                selected = selectedInvId == inv.id,
                                onClick = {
                                    selectedInvId = inv.id
                                    description = inv.name
                                    hsnSac = inv.hsnSac
                                    unit = inv.unit
                                    val defaultRate = if (billType == BillType.PURCHASE && inv.purchaseRate > 0) inv.purchaseRate else inv.saleRate
                                    rateText = if (defaultRate > 0) defaultRate.toString() else ""
                                    gstText = inv.gstRate.toInt().toString()
                                },
                                leadingIcon = { Icon(Icons.Filled.Inventory2, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("${inv.name} (${IndianGstCalculator.formatQty(inv.currentStock)} ${inv.unit})") },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description of Goods *") },
                    placeholder = { Text("e.g., 20mm Grit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("line_item_desc"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hsnSac,
                        onValueChange = { hsnSac = it },
                        label = { Text("HSN/SAC") },
                        placeholder = { Text("251710") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it.uppercase() },
                        label = { Text("Unit (per)") },
                        placeholder = { Text("TON") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Qty *") },
                        placeholder = { Text("43.995") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("line_item_qty"),
                    )
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { rateText = it },
                        label = { Text("Rate *") },
                        placeholder = { Text("730.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("line_item_rate"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("GST %:", style = MaterialTheme.typography.labelMedium)
                    IndianGstCalculator.COMMON_GST_RATES.forEach { r ->
                        FilterChip(
                            selected = (gstText.toDoubleOrNull() ?: 0.0) == r,
                            onClick = { gstText = r.toInt().toString() },
                            label = { Text("${r.toInt()}%") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = IndianGstCalculator.parseDecimalNumber(qtyText)
                    val rate = IndianGstCalculator.parseDecimalNumber(rateText)
                    val gst = if (taxType == TaxType.EXEMPT) 0.0 else IndianGstCalculator.parseDecimalNumber(gstText)
                    if (description.isNotBlank() && qty > 0.0) {
                        onSave(
                            InvoiceLineItem(
                                inventoryItemId = selectedInvId,
                                description = description.trim(),
                                hsnSac = hsnSac.trim(),
                                quantity = qty,
                                rate = rate,
                                unit = unit.trim().uppercase().ifBlank { "TON" },
                                gstRate = gst,
                            ),
                        )
                    }
                },
                modifier = Modifier.testTag("confirm_line_item_button"),
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EditorSectionCard(
    title: String,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                trailingAction?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
        Text(
            text = value,
            style = if (bold) MonoAmountStyle else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
