package com.example.data

import android.content.Context
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.InvoiceSource
import com.example.model.InvoiceTemplate
import com.example.model.Party
import com.example.model.PartyType
import com.example.model.PaymentStatus
import com.example.model.StockMovement
import com.example.model.StockMovementType
import com.example.util.BackupRestoreManager
import com.example.util.BillingBackupBundle
import com.example.util.IndianGstCalculator
import com.example.util.RestoreSummary
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * 100% offline-friendly local persistent store saved in app-private storage (zero permissions).
 * Used whenever the user operates in Offline Mode without Google Sign-In.
 */
class LocalBillingStore(context: Context) : BillingDataStore {

    private val appContext = context.applicationContext
    private val storeFile = File(appContext.filesDir, STORE_FILE_NAME)
    private val mutex = Mutex()

    private val _profile = MutableStateFlow<BusinessProfile?>(null)
    private val _parties = MutableStateFlow<List<Party>>(emptyList())
    private val _inventory = MutableStateFlow<List<InventoryItem>>(emptyList())
    private val _invoices = MutableStateFlow<List<Invoice>>(emptyList())
    private val _movements = MutableStateFlow<List<StockMovement>>(emptyList())

    init {
        loadFromDiskSync()
    }

    override fun observeProfile(userId: String): Flow<BusinessProfile?> = _profile.asStateFlow()
    override fun observeInvoices(userId: String): Flow<List<Invoice>> = _invoices.asStateFlow()
    override fun observeInventory(userId: String): Flow<List<InventoryItem>> = _inventory.asStateFlow()
    override fun observeParties(userId: String): Flow<List<Party>> = _parties.asStateFlow()
    override fun observeStockMovements(userId: String): Flow<List<StockMovement>> = _movements.asStateFlow()

    override suspend fun saveProfile(userId: String, profile: BusinessProfile): Result<Unit> =
        mutex.withLock {
            runCatching {
                val now = Timestamp.now()
                val existing = _profile.value
                val saved = profile.copy(
                    id = userId,
                    userId = userId,
                    companyName = profile.companyName.trim().ifBlank { "My Business" }.take(150),
                    address = profile.address.trim().take(400),
                    city = profile.city.trim().take(100),
                    state = profile.state.trim().ifBlank { "Rajasthan" }.take(100),
                    email = profile.email.trim().take(150),
                    gstin = profile.gstin.trim().uppercase(Locale.US).take(20),
                    mobile = profile.mobile.trim().take(30),
                    bankName = profile.bankName.trim().take(150),
                    accountNo = profile.accountNo.trim().take(50),
                    ifscCode = profile.ifscCode.trim().uppercase(Locale.US).take(20),
                    panNo = profile.panNo.trim().uppercase(Locale.US).take(20),
                    declaration = profile.declaration.trim().ifBlank { BusinessProfile.DEFAULT_DECLARATION }.take(500),
                    signatoryName = profile.signatoryName.trim().ifBlank { "Authorised Signatory" }.take(100),
                    invoicePrefix = profile.invoicePrefix.trim().take(20),
                    nextInvoiceNumber = profile.nextInvoiceNumber.coerceIn(1L, 99999999L),
                    logoBase64 = profile.logoBase64.take(150000),
                    signatureBase64 = profile.signatureBase64.take(150000),
                    invoiceTemplate = InvoiceTemplate.fromRaw(profile.invoiceTemplate).name,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
                _profile.value = saved
                persistToDisk()
            }
        }

    override suspend fun saveParty(userId: String, party: Party): Result<Unit> =
        mutex.withLock {
            runCatching {
                val name = party.name.trim().take(150)
                require(name.isNotEmpty()) { "Party name is required." }
                val now = Timestamp.now()
                val list = _parties.value.toMutableList()
                val id = party.id.ifBlank { newId() }
                val existingIdx = list.indexOfFirst { it.id == id }
                val saved = party.copy(
                    id = id,
                    userId = userId,
                    name = name,
                    partyType = PartyType.fromRaw(party.partyType).name,
                    address = party.address.trim().take(400),
                    cityPin = party.cityPin.trim().take(150),
                    state = party.state.trim().take(100),
                    gstin = party.gstin.trim().uppercase(Locale.US).take(20),
                    mobile = party.mobile.trim().take(30),
                    email = party.email.trim().take(150),
                    consigneeName = party.consigneeName.trim().take(150),
                    consigneeAddress = party.consigneeAddress.trim().take(300),
                    consigneeState = party.consigneeState.trim().take(100),
                    createdAt = if (existingIdx >= 0) list[existingIdx].createdAt ?: now else now,
                    updatedAt = now,
                )
                if (existingIdx >= 0) list[existingIdx] = saved else list.add(saved)
                _parties.value = list.sortedBy { it.name.lowercase(Locale.US) }
                persistToDisk()
            }
        }

    override suspend fun deleteParty(userId: String, partyId: String): Result<Unit> =
        mutex.withLock {
            runCatching {
                _parties.value = _parties.value.filterNot { it.id == partyId }
                persistToDisk()
            }
        }

    override suspend fun saveInventoryItem(userId: String, item: InventoryItem): Result<String> =
        mutex.withLock {
            runCatching {
                val id = upsertInventoryInternal(userId, item, recordOpeningMovement = item.id.isBlank())
                persistToDisk()
                id
            }
        }

    override suspend fun adjustStockManually(
        userId: String,
        item: InventoryItem,
        deltaQty: Double,
        note: String,
    ): Result<Unit> =
        mutex.withLock {
            runCatching {
                val list = _inventory.value.toMutableList()
                val idx = list.indexOfFirst { it.id == item.id }
                require(idx >= 0) { "Inventory item not found." }
                val now = Timestamp.now()
                val current = list[idx]
                val newBalance = IndianGstCalculator.round3(current.currentStock + deltaQty)
                list[idx] = current.copy(currentStock = newBalance, updatedAt = now)
                _inventory.value = list.sortedBy { it.name.lowercase(Locale.US) }

                val moveType = if (deltaQty >= 0) StockMovementType.ADJUST_IN else StockMovementType.ADJUST_OUT
                appendMovementInternal(
                    userId = userId,
                    itemId = current.id,
                    itemName = current.name,
                    hsnSac = current.hsnSac,
                    unit = current.unit,
                    movementType = moveType,
                    quantityDelta = IndianGstCalculator.round3(deltaQty),
                    balanceAfter = newBalance,
                    note = note.trim().ifBlank { if (deltaQty >= 0) "Manual stock added" else "Manual stock reduced" },
                )
                persistToDisk()
            }
        }

    override suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit> =
        mutex.withLock {
            runCatching {
                _inventory.value = _inventory.value.filterNot { it.id == itemId }
                persistToDisk()
            }
        }

    override suspend fun saveInvoiceWithAutoStock(
        userId: String,
        rawInvoice: Invoice,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean,
        autoCreateMissingItems: Boolean,
        incrementProfileCounter: Boolean,
    ): Result<Invoice> =
        mutex.withLock {
            runCatching {
                val normalizedInput = IndianGstCalculator.normalizeInvoice(
                    invoice = rawInvoice,
                    sellerState = _profile.value?.state.orEmpty(),
                    parties = _parties.value,
                )
                val calculated = IndianGstCalculator.recalculateInvoice(normalizedInput, enableRoundOff = true)
                require(calculated.invoiceNumber.isNotBlank()) { "Invoice number is required." }
                require(calculated.buyerName.isNotBlank()) { "Buyer / Party name is required." }

                val isEdit = calculated.id.isNotBlank()
                val invoiceList = _invoices.value.toMutableList()
                val existingInvoice = if (isEdit) invoiceList.firstOrNull { it.id == calculated.id } else null

                if (existingInvoice != null && existingInvoice.stockUpdated) {
                    applyInvoiceStockDeltaInternal(
                        userId = userId,
                        invoiceId = existingInvoice.id,
                        invoiceNo = existingInvoice.invoiceNumber,
                        partyName = existingInvoice.buyerName,
                        items = existingInvoice.items,
                        billType = BillType.fromRaw(existingInvoice.billType),
                        reverse = true,
                        autoCreateMissing = false,
                        source = InvoiceSource.fromRaw(existingInvoice.source),
                    )
                }

                val docId = if (isEdit) calculated.id else newId()
                val resolvedItems = if (updateStock) {
                    applyInvoiceStockDeltaInternal(
                        userId = userId,
                        invoiceId = docId,
                        invoiceNo = calculated.invoiceNumber,
                        partyName = calculated.buyerName,
                        items = calculated.items,
                        billType = BillType.fromRaw(calculated.billType),
                        reverse = false,
                        autoCreateMissing = autoCreateMissingItems,
                        source = InvoiceSource.fromRaw(calculated.source),
                    )
                } else {
                    calculated.items
                }

                val now = Timestamp.now()
                val finalInvoice = calculated.copy(
                    id = docId,
                    userId = userId,
                    items = resolvedItems,
                    stockUpdated = updateStock,
                    createdAt = existingInvoice?.createdAt ?: now,
                    updatedAt = now,
                )

                val existingIdx = invoiceList.indexOfFirst { it.id == docId }
                if (existingIdx >= 0) {
                    invoiceList[existingIdx] = finalInvoice
                } else {
                    invoiceList.add(0, finalInvoice)
                }
                _invoices.value = invoiceList

                if (!isEdit && incrementProfileCounter) {
                    bumpInvoiceCounterInternal(userId, finalInvoice.invoiceNumber)
                }
                persistToDisk()
                finalInvoice
            }
        }

    override suspend fun bulkImportInvoices(
        userId: String,
        invoices: List<Invoice>,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean,
        autoCreateMissingItems: Boolean,
    ): Result<Int> =
        mutex.withLock {
            runCatching {
                val invoiceList = _invoices.value.toMutableList()
                var count = 0
                for (raw in invoices) {
                    val calculated = IndianGstCalculator.recalculateInvoice(raw, enableRoundOff = true)
                    if (calculated.buyerName.isBlank() || calculated.invoiceNumber.isBlank()) continue
                    val docId = newId()
                    val resolvedItems = if (updateStock) {
                        applyInvoiceStockDeltaInternal(
                            userId = userId,
                            invoiceId = docId,
                            invoiceNo = calculated.invoiceNumber,
                            partyName = calculated.buyerName,
                            items = calculated.items,
                            billType = BillType.fromRaw(calculated.billType),
                            reverse = false,
                            autoCreateMissing = autoCreateMissingItems,
                            source = InvoiceSource.fromRaw(calculated.source),
                        )
                    } else {
                        calculated.items
                    }
                    val now = Timestamp.now()
                    invoiceList.add(
                        0,
                        calculated.copy(
                            id = docId,
                            userId = userId,
                            items = resolvedItems,
                            stockUpdated = updateStock,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    count++
                }
                _invoices.value = invoiceList
                if (count > 0) {
                    val nextCounter = BackupRestoreManager.computeNextInvoiceCounter(
                        profileNextCounter = _profile.value?.nextInvoiceNumber,
                        invoices = invoiceList,
                    )
                    updateProfileCounterInternal(userId, nextCounter)
                }
                persistToDisk()
                count
            }
        }

    override suspend fun restoreFromBackup(
        userId: String,
        bundle: BillingBackupBundle,
        existingProfile: BusinessProfile?,
        existingParties: List<Party>,
        existingInventory: List<InventoryItem>,
        existingInvoices: List<Invoice>,
    ): Result<RestoreSummary> =
        mutex.withLock {
            runCatching {
                val now = Timestamp.now()

                // 1. Merge Parties
                val partyList = _parties.value.toMutableList()
                var restoredPartiesCount = 0
                for (party in bundle.parties) {
                    val key = "${party.name.trim().lowercase(Locale.US)}|${party.gstin.trim().uppercase(Locale.US)}"
                    val idx = partyList.indexOfFirst {
                        "${it.name.trim().lowercase(Locale.US)}|${it.gstin.trim().uppercase(Locale.US)}" == key
                    }
                    val id = if (idx >= 0) partyList[idx].id else newId()
                    val merged = party.copy(
                        id = id,
                        userId = userId,
                        createdAt = if (idx >= 0) partyList[idx].createdAt ?: now else now,
                        updatedAt = now,
                    )
                    if (idx >= 0) partyList[idx] = merged else partyList.add(merged)
                    restoredPartiesCount++
                }
                _parties.value = partyList.sortedBy { it.name.lowercase(Locale.US) }

                // 2. Merge Inventory
                var restoredInventoryCount = 0
                for (item in bundle.inventory) {
                    val existingMatch = _inventory.value.firstOrNull {
                        it.name.trim().equals(item.name.trim(), ignoreCase = true)
                    }
                    val toSave = if (existingMatch != null) item.copy(id = existingMatch.id) else item.copy(id = "")
                    upsertInventoryInternal(userId, toSave, recordOpeningMovement = false)
                    restoredInventoryCount++
                }

                // 3. Merge Invoices (with automatic shipping address fallback & complete GST normalization)
                val sellerStateForRestore = bundle.businessProfile?.state?.takeIf { it.isNotBlank() }
                    ?: _profile.value?.state
                    ?: "Rajasthan"
                val invoiceList = _invoices.value.map { existingInv ->
                    IndianGstCalculator.normalizeInvoice(
                        invoice = existingInv,
                        sellerState = sellerStateForRestore,
                        parties = _parties.value,
                    )
                }.toMutableList()
                var restoredInvoicesCount = 0
                for (rawInv in bundle.invoices) {
                    val inv = IndianGstCalculator.normalizeInvoice(
                        invoice = rawInv,
                        sellerState = sellerStateForRestore,
                        parties = _parties.value,
                    )
                    val key = "${inv.invoiceNumber.trim().lowercase(Locale.US)}|${inv.billType}|${inv.buyerName.trim().lowercase(Locale.US)}"
                    val idx = invoiceList.indexOfFirst {
                        "${it.invoiceNumber.trim().lowercase(Locale.US)}|${it.billType}|${it.buyerName.trim().lowercase(Locale.US)}" == key
                    }
                    val id = if (idx >= 0) invoiceList[idx].id else newId()
                    val merged = inv.copy(
                        id = id,
                        userId = userId,
                        createdAt = if (idx >= 0) invoiceList[idx].createdAt ?: now else now,
                        updatedAt = now,
                    )
                    if (idx >= 0) invoiceList[idx] = merged else invoiceList.add(0, merged)
                    restoredInvoicesCount++
                }
                _invoices.value = invoiceList

                // 4. Advance auto-increment invoice counter to highest restored/existing invoice number + 1
                val curProfile = _profile.value
                val nextCounter = BackupRestoreManager.computeNextInvoiceCounter(
                    profileNextCounter = maxOf(
                        curProfile?.nextInvoiceNumber ?: 1001L,
                        bundle.businessProfile?.nextInvoiceNumber ?: 1001L,
                    ),
                    invoices = invoiceList,
                    explicitCounter = bundle.latestInvoiceCounter,
                )

                // 5. Merge Business Profile
                val baseProfile = bundle.businessProfile ?: curProfile ?: BusinessProfile(companyName = "My Business")
                _profile.value = baseProfile.copy(
                    id = userId,
                    userId = userId,
                    companyName = baseProfile.companyName.ifBlank { curProfile?.companyName ?: "My Business" },
                    state = baseProfile.state.ifBlank { curProfile?.state ?: "Rajasthan" },
                    nextInvoiceNumber = nextCounter,
                    createdAt = curProfile?.createdAt ?: now,
                    updatedAt = now,
                )

                persistToDisk()
                RestoreSummary(
                    restoredInvoices = restoredInvoicesCount,
                    restoredParties = restoredPartiesCount,
                    restoredInventory = restoredInventoryCount,
                    nextInvoiceNumber = nextCounter,
                )
            }
        }

    override suspend fun updateInvoicePaymentStatus(
        userId: String,
        invoiceId: String,
        status: PaymentStatus,
        paymentMode: String,
    ): Result<Unit> =
        mutex.withLock {
            runCatching {
                val now = Timestamp.now()
                _invoices.value = _invoices.value.map { inv ->
                    if (inv.id == invoiceId) {
                        inv.copy(
                            paymentStatus = status.name,
                            paymentMode = paymentMode.trim().take(80),
                            updatedAt = now,
                        )
                    } else {
                        inv
                    }
                }
                persistToDisk()
            }
        }

    override suspend fun deleteInvoiceWithStockReversal(
        userId: String,
        invoice: Invoice,
        existingInventory: List<InventoryItem>,
    ): Result<Unit> =
        mutex.withLock {
            runCatching {
                if (invoice.stockUpdated) {
                    applyInvoiceStockDeltaInternal(
                        userId = userId,
                        invoiceId = invoice.id,
                        invoiceNo = invoice.invoiceNumber,
                        partyName = invoice.buyerName,
                        items = invoice.items,
                        billType = BillType.fromRaw(invoice.billType),
                        reverse = true,
                        autoCreateMissing = false,
                        source = InvoiceSource.fromRaw(invoice.source),
                    )
                }
                _invoices.value = _invoices.value.filterNot { it.id == invoice.id }
                persistToDisk()
            }
        }

    // --- INTERNAL HELPERS ---

    private fun upsertInventoryInternal(
        userId: String,
        item: InventoryItem,
        recordOpeningMovement: Boolean,
    ): String {
        val name = item.name.trim().take(150)
        require(name.isNotEmpty()) { "Item name is required." }
        val unit = item.unit.trim().uppercase(Locale.US).ifBlank { "PCS" }.take(20)
        val stock = IndianGstCalculator.round3(item.currentStock.coerceIn(-999999999.0, 999999999.0))
        val minAlert = IndianGstCalculator.round3(item.minStockAlert.coerceIn(0.0, 999999999.0))
        val saleRate = IndianGstCalculator.round2(item.saleRate.coerceIn(0.0, 999999999.0))
        val purchaseRate = IndianGstCalculator.round2(item.purchaseRate.coerceIn(0.0, 999999999.0))
        val gstRate = IndianGstCalculator.round2(item.gstRate.coerceIn(0.0, 100.0))

        val now = Timestamp.now()
        val list = _inventory.value.toMutableList()
        val id = item.id.ifBlank { newId() }
        val existingIdx = list.indexOfFirst { it.id == id }
        val saved = item.copy(
            id = id,
            userId = userId,
            name = name,
            hsnSac = item.hsnSac.trim().take(20),
            unit = unit,
            currentStock = stock,
            minStockAlert = minAlert,
            saleRate = saleRate,
            purchaseRate = purchaseRate,
            gstRate = gstRate,
            category = item.category.trim().take(80),
            description = item.description.trim().take(300),
            createdAt = if (existingIdx >= 0) list[existingIdx].createdAt ?: now else now,
            updatedAt = now,
        )
        if (existingIdx >= 0) list[existingIdx] = saved else list.add(saved)
        _inventory.value = list.sortedBy { it.name.lowercase(Locale.US) }

        if (recordOpeningMovement && stock != 0.0) {
            appendMovementInternal(
                userId = userId,
                itemId = id,
                itemName = name,
                hsnSac = saved.hsnSac,
                unit = unit,
                movementType = StockMovementType.ADJUST_IN,
                quantityDelta = stock,
                balanceAfter = stock,
                note = "Opening stock balance",
            )
        }
        return id
    }

    private fun applyInvoiceStockDeltaInternal(
        userId: String,
        invoiceId: String,
        invoiceNo: String,
        partyName: String,
        items: List<InvoiceLineItem>,
        billType: BillType,
        reverse: Boolean,
        autoCreateMissing: Boolean,
        source: InvoiceSource,
    ): List<InvoiceLineItem> {
        val invList = _inventory.value.toMutableList()
        val resolved = mutableListOf<InvoiceLineItem>()
        val now = Timestamp.now()

        for (line in items) {
            if (line.quantity <= 0.0 || line.description.isBlank()) {
                resolved.add(line)
                continue
            }

            val baseSign = if (billType == BillType.SALE) -1.0 else 1.0
            val delta = IndianGstCalculator.round3(line.quantity * baseSign * if (reverse) -1.0 else 1.0)

            val matchIdx = line.inventoryItemId.takeIf { it.isNotBlank() }
                ?.let { targetId -> invList.indexOfFirst { it.id == targetId } }
                ?.takeIf { it >= 0 }
                ?: invList.indexOfFirst {
                    it.name.trim().equals(line.description.trim(), ignoreCase = true)
                }

            if (matchIdx < 0 && autoCreateMissing && !reverse) {
                val newItemId = newId()
                val newItem = InventoryItem(
                    id = newItemId,
                    userId = userId,
                    name = line.description.trim().take(150),
                    hsnSac = line.hsnSac.trim().take(20),
                    unit = line.unit.trim().uppercase(Locale.US).ifBlank { "PCS" }.take(20),
                    currentStock = delta,
                    minStockAlert = 10.0,
                    saleRate = if (billType == BillType.SALE) line.rate else 0.0,
                    purchaseRate = if (billType == BillType.PURCHASE) line.rate else 0.0,
                    gstRate = line.gstRate.coerceIn(0.0, 100.0),
                    category = "Auto-Added",
                    description = "Auto-created from Invoice #$invoiceNo",
                    createdAt = now,
                    updatedAt = now,
                )
                invList.add(newItem)
                val moveType = when {
                    source != InvoiceSource.MANUAL -> StockMovementType.BULK_IMPORT
                    billType == BillType.SALE -> StockMovementType.SALE_OUT
                    else -> StockMovementType.PURCHASE_IN
                }
                appendMovementInternal(
                    userId = userId,
                    itemId = newItemId,
                    itemName = newItem.name,
                    hsnSac = newItem.hsnSac,
                    unit = newItem.unit,
                    movementType = moveType,
                    quantityDelta = delta,
                    balanceAfter = newItem.currentStock,
                    referenceInvoiceId = invoiceId,
                    referenceInvoiceNo = invoiceNo,
                    partyName = partyName,
                    note = "Auto-created & updated via ${billType.name} #$invoiceNo",
                )
                resolved.add(line.copy(inventoryItemId = newItemId))
            } else if (matchIdx >= 0) {
                val matched = invList[matchIdx]
                val newBalance = IndianGstCalculator.round3(matched.currentStock + delta)
                invList[matchIdx] = matched.copy(currentStock = newBalance, updatedAt = now)
                val moveType = when {
                    reverse -> StockMovementType.REVERSAL
                    source != InvoiceSource.MANUAL -> StockMovementType.BULK_IMPORT
                    billType == BillType.SALE -> StockMovementType.SALE_OUT
                    else -> StockMovementType.PURCHASE_IN
                }
                appendMovementInternal(
                    userId = userId,
                    itemId = matched.id,
                    itemName = matched.name,
                    hsnSac = matched.hsnSac,
                    unit = matched.unit,
                    movementType = moveType,
                    quantityDelta = delta,
                    balanceAfter = newBalance,
                    referenceInvoiceId = invoiceId,
                    referenceInvoiceNo = invoiceNo,
                    partyName = partyName,
                    note = if (reverse) {
                        "Reversed stock for deleted/edited #$invoiceNo"
                    } else {
                        "Auto stock update for ${billType.name} #$invoiceNo"
                    },
                )
                resolved.add(line.copy(inventoryItemId = matched.id))
            } else {
                resolved.add(line)
            }
        }
        _inventory.value = invList.sortedBy { it.name.lowercase(Locale.US) }
        return resolved
    }

    private fun appendMovementInternal(
        userId: String,
        itemId: String,
        itemName: String,
        hsnSac: String,
        unit: String,
        movementType: StockMovementType,
        quantityDelta: Double,
        balanceAfter: Double,
        referenceInvoiceId: String = "",
        referenceInvoiceNo: String = "",
        partyName: String = "",
        note: String = "",
    ) {
        val entry = StockMovement(
            id = newId(),
            userId = userId,
            itemId = itemId,
            itemName = itemName,
            hsnSac = hsnSac,
            unit = unit,
            movementType = movementType.name,
            quantityDelta = quantityDelta,
            balanceAfter = balanceAfter,
            referenceInvoiceId = referenceInvoiceId,
            referenceInvoiceNo = referenceInvoiceNo,
            partyName = partyName,
            note = note,
            createdAt = Timestamp.now(),
        )
        _movements.value = (listOf(entry) + _movements.value).take(200)
    }

    private fun bumpInvoiceCounterInternal(userId: String, usedInvoiceNo: String) {
        val numericTail = BackupRestoreManager.extractNumericInvoiceNumber(usedInvoiceNo) ?: return
        val currentNext = _profile.value?.nextInvoiceNumber ?: 1001L
        if (numericTail >= currentNext) {
            updateProfileCounterInternal(userId, (numericTail + 1L).coerceAtMost(99999999L))
        }
    }

    private fun updateProfileCounterInternal(userId: String, nextNumber: Long) {
        val now = Timestamp.now()
        val cur = _profile.value ?: BusinessProfile(id = userId, userId = userId, companyName = "My Business")
        _profile.value = cur.copy(
            id = userId,
            userId = userId,
            nextInvoiceNumber = nextNumber.coerceIn(1L, 99999999L),
            createdAt = cur.createdAt ?: now,
            updatedAt = now,
        )
    }

    private fun loadFromDiskSync() {
        if (!storeFile.exists()) return
        runCatching {
            val raw = storeFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return
            val bundle = BackupRestoreManager.parseBackupJson(raw)
            val now = Timestamp.now()
            val loadedProfile = bundle.businessProfile?.copy(id = OFFLINE_USER_ID, userId = OFFLINE_USER_ID)
            val loadedParties = bundle.parties.map {
                it.copy(id = it.id.ifBlank { newId() }, userId = OFFLINE_USER_ID, createdAt = now, updatedAt = now)
            }.sortedBy { it.name.lowercase(Locale.US) }
            val sellerState = loadedProfile?.state.orEmpty()
            val normalizedInvoices = bundle.invoices.map { rawInv ->
                IndianGstCalculator.normalizeInvoice(
                    invoice = rawInv,
                    sellerState = sellerState,
                    parties = loadedParties,
                ).copy(id = rawInv.id.ifBlank { newId() }, userId = OFFLINE_USER_ID, createdAt = now, updatedAt = now)
            }
            _profile.value = loadedProfile
            _parties.value = loadedParties
            _inventory.value = bundle.inventory.map {
                it.copy(id = it.id.ifBlank { newId() }, userId = OFFLINE_USER_ID, createdAt = now, updatedAt = now)
            }.sortedBy { it.name.lowercase(Locale.US) }
            _invoices.value = normalizedInvoices

            // Load stock movements if present
            val root = JSONObject(raw)
            val movesArr = root.optJSONArray("stockMovements") ?: JSONArray()
            _movements.value = buildList {
                for (i in 0 until movesArr.length()) {
                    movesArr.optJSONObject(i)?.let { obj ->
                        add(
                            StockMovement(
                                id = obj.optString("id", "").ifBlank { newId() },
                                userId = OFFLINE_USER_ID,
                                itemId = obj.optString("itemId", ""),
                                itemName = obj.optString("itemName", ""),
                                hsnSac = obj.optString("hsnSac", ""),
                                unit = obj.optString("unit", "PCS"),
                                movementType = StockMovementType.fromRaw(obj.optString("movementType", "")).name,
                                quantityDelta = obj.optDouble("quantityDelta", 0.0),
                                balanceAfter = obj.optDouble("balanceAfter", 0.0),
                                referenceInvoiceId = obj.optString("referenceInvoiceId", ""),
                                referenceInvoiceNo = obj.optString("referenceInvoiceNo", ""),
                                partyName = obj.optString("partyName", ""),
                                note = obj.optString("note", ""),
                                createdAt = Timestamp(obj.optLong("createdAtSec", now.seconds), 0),
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun persistToDisk() {
        val baseJson = BackupRestoreManager.buildBackupJson(
            profile = _profile.value,
            parties = _parties.value,
            inventory = _inventory.value,
            invoices = _invoices.value,
        )
        val movementsSnapshot = _movements.value
        withContext(Dispatchers.IO) {
            runCatching {
                val root = JSONObject(baseJson)
                root.put(
                    "stockMovements",
                    JSONArray().apply {
                        movementsSnapshot.take(200).forEach { m ->
                            put(
                                JSONObject().apply {
                                    put("id", m.id)
                                    put("itemId", m.itemId)
                                    put("itemName", m.itemName)
                                    put("hsnSac", m.hsnSac)
                                    put("unit", m.unit)
                                    put("movementType", m.movementType)
                                    put("quantityDelta", m.quantityDelta)
                                    put("balanceAfter", m.balanceAfter)
                                    put("referenceInvoiceId", m.referenceInvoiceId)
                                    put("referenceInvoiceNo", m.referenceInvoiceNo)
                                    put("partyName", m.partyName)
                                    put("note", m.note)
                                    put("createdAtSec", m.createdAt?.seconds ?: Timestamp.now().seconds)
                                },
                            )
                        }
                    },
                )
                val tmp = File(appContext.filesDir, "$STORE_FILE_NAME.tmp")
                tmp.writeText(root.toString(), Charsets.UTF_8)
                tmp.renameTo(storeFile)
            }
        }
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

    companion object {
        const val OFFLINE_USER_ID = "offline_local"
        private const val STORE_FILE_NAME = "khatabill_offline_store.json"
    }
}
