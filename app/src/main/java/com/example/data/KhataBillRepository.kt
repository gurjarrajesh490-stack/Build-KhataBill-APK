package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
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
import com.example.model.TaxType
import com.example.util.BackupRestoreManager
import com.example.util.BillingBackupBundle
import com.example.util.IndianGstCalculator
import com.example.util.RestoreSummary
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class KhataBillRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : BillingDataStore {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun partiesCol(uid: String) = userDoc(uid).collection("parties")
    private fun inventoryCol(uid: String) = userDoc(uid).collection("inventory")
    private fun invoicesCol(uid: String) = userDoc(uid).collection("invoices")
    private fun movementsCol(uid: String) = userDoc(uid).collection("stock_movements")

    // --- REALTIME SNAPSHOT OBSERVERS ---

    override fun observeProfile(userId: String): Flow<BusinessProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(BusinessProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                },
        )
    }

    override fun observeInvoices(userId: String): Flow<List<Invoice>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/invoices"
        emitAll(
            invoicesCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc -> parseInvoiceSnapshot(doc) }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    override fun observeInventory(userId: String): Flow<List<InventoryItem>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/inventory"
        emitAll(
            inventoryCol(uid)
                .orderBy("name", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(InventoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    override fun observeParties(userId: String): Flow<List<Party>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/parties"
        emitAll(
            partiesCol(uid)
                .orderBy("name", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Party::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    override fun observeStockMovements(userId: String): Flow<List<StockMovement>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/stock_movements"
        emitAll(
            movementsCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(150)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(StockMovement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                },
        )
    }

    private fun parseInvoiceSnapshot(doc: DocumentSnapshot): Invoice? {
        val data = doc.data ?: return null
        val rawItems = (data["items"] as? List<*>) ?: emptyList<Any>()
        val parsedItems = rawItems.mapNotNull { entry ->
            (entry as? Map<*, *>)?.let { InvoiceLineItem.fromMap(it) }
        }
        return Invoice(
            id = doc.id,
            userId = data["userId"] as? String ?: "",
            invoiceNumber = data["invoiceNumber"] as? String ?: "",
            invoiceDate = data["invoiceDate"] as? String ?: "",
            billType = BillType.fromRaw(data["billType"] as? String).name,
            paymentStatus = PaymentStatus.fromRaw(data["paymentStatus"] as? String).name,
            paymentMode = data["paymentMode"] as? String ?: "",
            source = InvoiceSource.fromRaw(data["source"] as? String).name,
            ewayBillNumber = data["ewayBillNumber"] as? String ?: "",
            deliveryNote = data["deliveryNote"] as? String ?: "",
            vehicleNumber = data["vehicleNumber"] as? String ?: "",
            buyerName = data["buyerName"] as? String ?: "",
            buyerAddress = data["buyerAddress"] as? String ?: "",
            buyerCityPin = data["buyerCityPin"] as? String ?: "",
            buyerGstin = data["buyerGstin"] as? String ?: "",
            buyerState = data["buyerState"] as? String ?: "",
            buyerMobile = data["buyerMobile"] as? String ?: "",
            consigneeName = data["consigneeName"] as? String ?: "",
            consigneeAddress = data["consigneeAddress"] as? String ?: "",
            consigneeState = data["consigneeState"] as? String ?: "",
            buyerOrderNo = data["buyerOrderNo"] as? String ?: "",
            buyerOrderDate = data["buyerOrderDate"] as? String ?: "",
            dispatchDocNo = data["dispatchDocNo"] as? String ?: "",
            deliveryNoteDate = data["deliveryNoteDate"] as? String ?: "",
            dispatchedThrough = data["dispatchedThrough"] as? String ?: "",
            destination = data["destination"] as? String ?: "",
            termsOfDelivery = data["termsOfDelivery"] as? String ?: "",
            taxType = TaxType.fromRaw(data["taxType"] as? String).name,
            items = parsedItems,
            totalQty = (data["totalQty"] as? Number)?.toDouble() ?: 0.0,
            taxableValue = (data["taxableValue"] as? Number)?.toDouble() ?: 0.0,
            igstAmount = (data["igstAmount"] as? Number)?.toDouble() ?: 0.0,
            cgstAmount = (data["cgstAmount"] as? Number)?.toDouble() ?: 0.0,
            sgstAmount = (data["sgstAmount"] as? Number)?.toDouble() ?: 0.0,
            totalTax = (data["totalTax"] as? Number)?.toDouble() ?: 0.0,
            roundOff = (data["roundOff"] as? Number)?.toDouble() ?: 0.0,
            grandTotal = (data["grandTotal"] as? Number)?.toDouble() ?: 0.0,
            amountInWords = data["amountInWords"] as? String ?: "",
            stockUpdated = data["stockUpdated"] as? Boolean ?: false,
            notes = data["notes"] as? String ?: "",
            createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        )
    }

    private fun logStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    // --- BUSINESS PROFILE ---

    override suspend fun saveProfile(userId: String, profile: BusinessProfile): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val company = profile.companyName.trim().ifBlank { "My Business" }.take(150)
            val state = profile.state.trim().ifBlank { "Rajasthan" }.take(100)
            val nextNo = profile.nextInvoiceNumber.coerceIn(1L, 99999999L)
            val docRef = userDoc(uid)
            val existingSnap = docRef.get().await()

            if (existingSnap.exists()) {
                val updateMap = mapOf(
                    "companyName" to company,
                    "address" to profile.address.trim().take(400),
                    "city" to profile.city.trim().take(100),
                    "state" to state,
                    "email" to profile.email.trim().take(150),
                    "gstin" to profile.gstin.trim().uppercase(Locale.US).take(20),
                    "mobile" to profile.mobile.trim().take(30),
                    "bankName" to profile.bankName.trim().take(150),
                    "accountNo" to profile.accountNo.trim().take(50),
                    "ifscCode" to profile.ifscCode.trim().uppercase(Locale.US).take(20),
                    "panNo" to profile.panNo.trim().uppercase(Locale.US).take(20),
                    "declaration" to profile.declaration.trim().ifBlank { BusinessProfile.DEFAULT_DECLARATION }.take(500),
                    "signatoryName" to profile.signatoryName.trim().ifBlank { "Authorised Signatory" }.take(100),
                    "invoicePrefix" to profile.invoicePrefix.trim().take(20),
                    "nextInvoiceNumber" to nextNo,
                    "logoBase64" to profile.logoBase64.take(150000),
                    "signatureBase64" to profile.signatureBase64.take(150000),
                    "invoiceTemplate" to InvoiceTemplate.fromRaw(profile.invoiceTemplate).name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updateMap).await()
            } else {
                val createMap = mapOf(
                    "userId" to uid,
                    "companyName" to company,
                    "address" to profile.address.trim().take(400),
                    "city" to profile.city.trim().take(100),
                    "state" to state,
                    "email" to profile.email.trim().take(150),
                    "gstin" to profile.gstin.trim().uppercase(Locale.US).take(20),
                    "mobile" to profile.mobile.trim().take(30),
                    "bankName" to profile.bankName.trim().take(150),
                    "accountNo" to profile.accountNo.trim().take(50),
                    "ifscCode" to profile.ifscCode.trim().uppercase(Locale.US).take(20),
                    "panNo" to profile.panNo.trim().uppercase(Locale.US).take(20),
                    "declaration" to profile.declaration.trim().ifBlank { BusinessProfile.DEFAULT_DECLARATION }.take(500),
                    "signatoryName" to profile.signatoryName.trim().ifBlank { "Authorised Signatory" }.take(100),
                    "invoicePrefix" to profile.invoicePrefix.trim().take(20),
                    "nextInvoiceNumber" to nextNo,
                    "logoBase64" to profile.logoBase64.take(150000),
                    "signatureBase64" to profile.signatureBase64.take(150000),
                    "invoiceTemplate" to InvoiceTemplate.fromRaw(profile.invoiceTemplate).name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- PARTIES CRUD ---

    override suspend fun saveParty(userId: String, party: Party): Result<Unit> {
        var path = "users/$userId/parties"
        return try {
            val uid = requireUserId(userId)
            val name = party.name.trim().take(150)
            require(name.isNotEmpty()) { "Party name is required." }
            val partyType = PartyType.fromRaw(party.partyType).name

            if (party.id.isBlank()) {
                val docRef = partiesCol(uid).document()
                path = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to name,
                        "partyType" to partyType,
                        "address" to party.address.trim().take(400),
                        "cityPin" to party.cityPin.trim().take(150),
                        "state" to party.state.trim().take(100),
                        "gstin" to party.gstin.trim().uppercase(Locale.US).take(20),
                        "mobile" to party.mobile.trim().take(30),
                        "email" to party.email.trim().take(150),
                        "consigneeName" to party.consigneeName.trim().take(150),
                        "consigneeAddress" to party.consigneeAddress.trim().take(300),
                        "consigneeState" to party.consigneeState.trim().take(100),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                val docRef = partiesCol(uid).document(party.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "name" to name,
                        "partyType" to partyType,
                        "address" to party.address.trim().take(400),
                        "cityPin" to party.cityPin.trim().take(150),
                        "state" to party.state.trim().take(100),
                        "gstin" to party.gstin.trim().uppercase(Locale.US).take(20),
                        "mobile" to party.mobile.trim().take(30),
                        "email" to party.email.trim().take(150),
                        "consigneeName" to party.consigneeName.trim().take(150),
                        "consigneeAddress" to party.consigneeAddress.trim().take(300),
                        "consigneeState" to party.consigneeState.trim().take(100),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteParty(userId: String, partyId: String): Result<Unit> {
        val path = "users/$userId/parties/$partyId"
        return try {
            val uid = requireUserId(userId)
            require(partyId.isNotBlank())
            partiesCol(uid).document(partyId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- INVENTORY CRUD & MANUAL STOCK ADJUSTMENT ---

    override suspend fun saveInventoryItem(userId: String, item: InventoryItem): Result<String> {
        var path = "users/$userId/inventory"
        return try {
            val uid = requireUserId(userId)
            val name = item.name.trim().take(150)
            require(name.isNotEmpty()) { "Item name is required." }
            val unit = item.unit.trim().uppercase(Locale.US).ifBlank { "PCS" }.take(20)
            val stock = IndianGstCalculator.round3(item.currentStock.coerceIn(-999999999.0, 999999999.0))
            val minAlert = IndianGstCalculator.round3(item.minStockAlert.coerceIn(0.0, 999999999.0))
            val saleRate = IndianGstCalculator.round2(item.saleRate.coerceIn(0.0, 999999999.0))
            val purchaseRate = IndianGstCalculator.round2(item.purchaseRate.coerceIn(0.0, 999999999.0))
            val gstRate = IndianGstCalculator.round2(item.gstRate.coerceIn(0.0, 100.0))

            if (item.id.isBlank()) {
                val docRef = inventoryCol(uid).document()
                path = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to name,
                        "hsnSac" to item.hsnSac.trim().take(20),
                        "unit" to unit,
                        "currentStock" to stock,
                        "minStockAlert" to minAlert,
                        "saleRate" to saleRate,
                        "purchaseRate" to purchaseRate,
                        "gstRate" to gstRate,
                        "category" to item.category.trim().take(80),
                        "description" to item.description.trim().take(300),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                if (stock != 0.0) {
                    recordStockMovement(
                        uid = uid,
                        itemId = docRef.id,
                        itemName = name,
                        hsnSac = item.hsnSac,
                        unit = unit,
                        movementType = StockMovementType.ADJUST_IN,
                        quantityDelta = stock,
                        balanceAfter = stock,
                        note = "Opening stock balance",
                    )
                }
                Result.success(docRef.id)
            } else {
                val docRef = inventoryCol(uid).document(item.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "name" to name,
                        "hsnSac" to item.hsnSac.trim().take(20),
                        "unit" to unit,
                        "currentStock" to stock,
                        "minStockAlert" to minAlert,
                        "saleRate" to saleRate,
                        "purchaseRate" to purchaseRate,
                        "gstRate" to gstRate,
                        "category" to item.category.trim().take(80),
                        "description" to item.description.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                Result.success(item.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun adjustStockManually(
        userId: String,
        item: InventoryItem,
        deltaQty: Double,
        note: String,
    ): Result<Unit> {
        val path = "users/$userId/inventory/${item.id}"
        return try {
            val uid = requireUserId(userId)
            require(item.id.isNotBlank())
            val newBalance = IndianGstCalculator.round3(item.currentStock + deltaQty)
            inventoryCol(uid).document(item.id).update(
                mapOf(
                    "currentStock" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            val moveType = if (deltaQty >= 0) StockMovementType.ADJUST_IN else StockMovementType.ADJUST_OUT
            recordStockMovement(
                uid = uid,
                itemId = item.id,
                itemName = item.name,
                hsnSac = item.hsnSac,
                unit = item.unit,
                movementType = moveType,
                quantityDelta = IndianGstCalculator.round3(deltaQty),
                balanceAfter = newBalance,
                note = note.trim().ifBlank { if (deltaQty >= 0) "Manual stock added" else "Manual stock reduced" },
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit> {
        val path = "users/$userId/inventory/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank())
            inventoryCol(uid).document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- INVOICES + AUTOMATIC STOCK MANAGEMENT ENGINE ---

    override suspend fun saveInvoiceWithAutoStock(
        userId: String,
        rawInvoice: Invoice,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean,
        autoCreateMissingItems: Boolean,
        incrementProfileCounter: Boolean,
    ): Result<Invoice> {
        var path = "users/$userId/invoices"
        return try {
            val uid = requireUserId(userId)
            val calculated = IndianGstCalculator.recalculateInvoice(rawInvoice, enableRoundOff = true)
            require(calculated.invoiceNumber.isNotBlank()) { "Invoice number is required." }
            require(calculated.buyerName.isNotBlank()) { "Buyer / Party name is required." }

            val isEdit = calculated.id.isNotBlank()
            val existingInvoice: Invoice? = if (isEdit) {
                val snap = invoicesCol(uid).document(calculated.id).get().await()
                if (snap.exists()) parseInvoiceSnapshot(snap) else null
            } else {
                null
            }

            // Mutable working cache of inventory for accurate sequential math
            val invCache = existingInventory.associateBy { it.id }.toMutableMap()

            // If editing an existing invoice that had updated stock, first reverse old stock impact
            if (existingInvoice != null && existingInvoice.stockUpdated) {
                applyInvoiceStockDelta(
                    uid = uid,
                    invoiceId = existingInvoice.id,
                    invoiceNo = existingInvoice.invoiceNumber,
                    partyName = existingInvoice.buyerName,
                    items = existingInvoice.items,
                    billType = BillType.fromRaw(existingInvoice.billType),
                    reverse = true,
                    invCache = invCache,
                    autoCreateMissing = false,
                    source = InvoiceSource.fromRaw(existingInvoice.source),
                )
            }

            // Link or auto-create inventory items & compute new stock changes
            val resolvedItems = mutableListOf<InvoiceLineItem>()
            val invoiceDocRef = if (isEdit) invoicesCol(uid).document(calculated.id) else invoicesCol(uid).document()
            path = invoiceDocRef.path

            if (updateStock) {
                val linked = applyInvoiceStockDelta(
                    uid = uid,
                    invoiceId = invoiceDocRef.id,
                    invoiceNo = calculated.invoiceNumber,
                    partyName = calculated.buyerName,
                    items = calculated.items,
                    billType = BillType.fromRaw(calculated.billType),
                    reverse = false,
                    invCache = invCache,
                    autoCreateMissing = autoCreateMissingItems,
                    source = InvoiceSource.fromRaw(calculated.source),
                )
                resolvedItems.addAll(linked)
            } else {
                resolvedItems.addAll(calculated.items)
            }

            val finalInvoice = calculated.copy(
                id = invoiceDocRef.id,
                userId = uid,
                items = resolvedItems,
                stockUpdated = updateStock,
            )

            val payload = buildInvoiceFirestoreMap(uid, finalInvoice, isCreate = !isEdit)
            if (isEdit) {
                invoiceDocRef.update(payload).await()
            } else {
                invoiceDocRef.set(payload).await()
                // Increment business profile invoice number if numeric match
                if (incrementProfileCounter) {
                    bumpInvoiceCounterIfNeeded(uid, finalInvoice.invoiceNumber)
                }
            }

            Result.success(finalInvoice)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun bulkImportInvoices(
        userId: String,
        invoices: List<Invoice>,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean,
        autoCreateMissingItems: Boolean,
    ): Result<Int> {
        val path = "users/$userId/invoices"
        return try {
            val uid = requireUserId(userId)
            val invCache = existingInventory.associateBy { it.id }.toMutableMap()
            var importedCount = 0

            for (raw in invoices) {
                val calculated = IndianGstCalculator.recalculateInvoice(raw, enableRoundOff = true)
                if (calculated.buyerName.isBlank() || calculated.invoiceNumber.isBlank()) continue

                val docRef = invoicesCol(uid).document()
                val resolvedItems = if (updateStock) {
                    applyInvoiceStockDelta(
                        uid = uid,
                        invoiceId = docRef.id,
                        invoiceNo = calculated.invoiceNumber,
                        partyName = calculated.buyerName,
                        items = calculated.items,
                        billType = BillType.fromRaw(calculated.billType),
                        reverse = false,
                        invCache = invCache,
                        autoCreateMissing = autoCreateMissingItems,
                        source = InvoiceSource.fromRaw(calculated.source),
                    )
                } else {
                    calculated.items
                }

                val finalInv = calculated.copy(
                    id = docRef.id,
                    userId = uid,
                    items = resolvedItems,
                    stockUpdated = updateStock,
                )
                docRef.set(buildInvoiceFirestoreMap(uid, finalInv, isCreate = true)).await()
                importedCount++
            }
            Result.success(importedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun restoreFromBackup(
        userId: String,
        bundle: BillingBackupBundle,
        existingProfile: BusinessProfile?,
        existingParties: List<Party>,
        existingInventory: List<InventoryItem>,
        existingInvoices: List<Invoice>,
    ): Result<RestoreSummary> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)

            // 1. Merge Parties (deduplicate by normalized name + GSTIN)
            val existingPartyByKey = existingParties.associateBy {
                "${it.name.trim().lowercase(Locale.US)}|${it.gstin.trim().uppercase(Locale.US)}"
            }.toMutableMap()
            var restoredPartiesCount = 0
            for (party in bundle.parties) {
                val key = "${party.name.trim().lowercase(Locale.US)}|${party.gstin.trim().uppercase(Locale.US)}"
                val matched = existingPartyByKey[key]
                val toSave = if (matched != null) party.copy(id = matched.id) else party.copy(id = "")
                saveParty(uid, toSave).getOrThrow()
                existingPartyByKey[key] = toSave
                restoredPartiesCount++
            }

            // 2. Merge Inventory Items (deduplicate by normalized item name)
            val existingInvByName = existingInventory.associateBy {
                it.name.trim().lowercase(Locale.US)
            }.toMutableMap()
            var restoredInventoryCount = 0
            for (item in bundle.inventory) {
                val key = item.name.trim().lowercase(Locale.US)
                val matched = existingInvByName[key]
                val toSave = if (matched != null) item.copy(id = matched.id) else item.copy(id = "")
                val savedId = saveInventoryItem(uid, toSave).getOrThrow()
                existingInvByName[key] = toSave.copy(id = savedId)
                restoredInventoryCount++
            }

            // 3. Merge Invoices (deduplicate by invoiceNumber + billType + buyerName)
            val existingBillByKey = existingInvoices.associateBy {
                "${it.invoiceNumber.trim().lowercase(Locale.US)}|${it.billType}|${it.buyerName.trim().lowercase(Locale.US)}"
            }.toMutableMap()
            var restoredInvoicesCount = 0
            for (rawInv in bundle.invoices) {
                val inv = if (rawInv.items.isNotEmpty() && rawInv.grandTotal <= 0.0) {
                    IndianGstCalculator.recalculateInvoice(rawInv, enableRoundOff = true)
                } else {
                    rawInv
                }
                val key = "${inv.invoiceNumber.trim().lowercase(Locale.US)}|${inv.billType}|${inv.buyerName.trim().lowercase(Locale.US)}"
                val matched = existingBillByKey[key]
                if (matched != null) {
                    val docRef = invoicesCol(uid).document(matched.id)
                    docRef.update(buildInvoiceFirestoreMap(uid, inv.copy(id = matched.id), isCreate = false)).await()
                } else {
                    val docRef = invoicesCol(uid).document()
                    docRef.set(buildInvoiceFirestoreMap(uid, inv.copy(id = docRef.id), isCreate = true)).await()
                    existingBillByKey[key] = inv.copy(id = docRef.id)
                }
                restoredInvoicesCount++
            }

            // 4. Advance auto-increment invoice counter to highest restored/existing invoice number + 1
            val combinedInvoices = existingInvoices + bundle.invoices
            val nextCounter = BackupRestoreManager.computeNextInvoiceCounter(
                profileNextCounter = maxOf(
                    existingProfile?.nextInvoiceNumber ?: 1001L,
                    bundle.businessProfile?.nextInvoiceNumber ?: 1001L,
                ),
                invoices = combinedInvoices,
                explicitCounter = bundle.latestInvoiceCounter,
            )

            // 5. Save merged Business Settings with updated invoice counter
            val baseProfile = bundle.businessProfile ?: existingProfile ?: BusinessProfile(companyName = "My Business")
            val mergedProfile = baseProfile.copy(
                companyName = baseProfile.companyName.ifBlank { existingProfile?.companyName ?: "My Business" },
                state = baseProfile.state.ifBlank { existingProfile?.state ?: "Rajasthan" },
                nextInvoiceNumber = nextCounter,
            )
            saveProfile(uid, mergedProfile).getOrThrow()

            Result.success(
                RestoreSummary(
                    restoredInvoices = restoredInvoicesCount,
                    restoredParties = restoredPartiesCount,
                    restoredInventory = restoredInventoryCount,
                    nextInvoiceNumber = nextCounter,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateInvoicePaymentStatus(
        userId: String,
        invoiceId: String,
        status: PaymentStatus,
        paymentMode: String,
    ): Result<Unit> {
        val path = "users/$userId/invoices/$invoiceId"
        return try {
            val uid = requireUserId(userId)
            require(invoiceId.isNotBlank())
            invoicesCol(uid).document(invoiceId).update(
                mapOf(
                    "paymentStatus" to status.name,
                    "paymentMode" to paymentMode.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteInvoiceWithStockReversal(
        userId: String,
        invoice: Invoice,
        existingInventory: List<InventoryItem>,
    ): Result<Unit> {
        val path = "users/$userId/invoices/${invoice.id}"
        return try {
            val uid = requireUserId(userId)
            require(invoice.id.isNotBlank())
            if (invoice.stockUpdated) {
                val invCache = existingInventory.associateBy { it.id }.toMutableMap()
                applyInvoiceStockDelta(
                    uid = uid,
                    invoiceId = invoice.id,
                    invoiceNo = invoice.invoiceNumber,
                    partyName = invoice.buyerName,
                    items = invoice.items,
                    billType = BillType.fromRaw(invoice.billType),
                    reverse = true,
                    invCache = invCache,
                    autoCreateMissing = false,
                    source = InvoiceSource.fromRaw(invoice.source),
                )
            }
            invoicesCol(uid).document(invoice.id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun applyInvoiceStockDelta(
        uid: String,
        invoiceId: String,
        invoiceNo: String,
        partyName: String,
        items: List<InvoiceLineItem>,
        billType: BillType,
        reverse: Boolean,
        invCache: MutableMap<String, InventoryItem>,
        autoCreateMissing: Boolean,
        source: InvoiceSource,
    ): List<InvoiceLineItem> {
        val resolved = mutableListOf<InvoiceLineItem>()

        for (line in items) {
            if (line.quantity <= 0.0 || line.description.isBlank()) {
                resolved.add(line)
                continue
            }

            // Direction: SALE deducts (-qty), PURCHASE adds (+qty); reverse flips the sign
            val baseSign = if (billType == BillType.SALE) -1.0 else 1.0
            val delta = IndianGstCalculator.round3(line.quantity * baseSign * if (reverse) -1.0 else 1.0)

            // Match by inventoryItemId, or case-insensitive item name
            var matched = line.inventoryItemId.takeIf { it.isNotBlank() }?.let { invCache[it] }
                ?: invCache.values.firstOrNull {
                    it.name.trim().equals(line.description.trim(), ignoreCase = true)
                }

            if (matched == null && autoCreateMissing && !reverse) {
                // Auto-create new inventory item from invoice / bulk bill
                val newRef = inventoryCol(uid).document()
                val newItem = InventoryItem(
                    id = newRef.id,
                    userId = uid,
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
                )
                newRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to newItem.name,
                        "hsnSac" to newItem.hsnSac,
                        "unit" to newItem.unit,
                        "currentStock" to newItem.currentStock,
                        "minStockAlert" to newItem.minStockAlert,
                        "saleRate" to newItem.saleRate,
                        "purchaseRate" to newItem.purchaseRate,
                        "gstRate" to newItem.gstRate,
                        "category" to newItem.category,
                        "description" to newItem.description,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                invCache[newItem.id] = newItem
                matched = newItem

                val moveType = when {
                    source != InvoiceSource.MANUAL -> StockMovementType.BULK_IMPORT
                    billType == BillType.SALE -> StockMovementType.SALE_OUT
                    else -> StockMovementType.PURCHASE_IN
                }
                recordStockMovement(
                    uid = uid,
                    itemId = newItem.id,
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
                resolved.add(line.copy(inventoryItemId = newItem.id))
            } else if (matched != null) {
                val newBalance = IndianGstCalculator.round3(matched.currentStock + delta)
                inventoryCol(uid).document(matched.id).update(
                    mapOf(
                        "currentStock" to newBalance,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                val updated = matched.copy(currentStock = newBalance)
                invCache[matched.id] = updated

                val moveType = when {
                    reverse -> StockMovementType.REVERSAL
                    source != InvoiceSource.MANUAL -> StockMovementType.BULK_IMPORT
                    billType == BillType.SALE -> StockMovementType.SALE_OUT
                    else -> StockMovementType.PURCHASE_IN
                }
                recordStockMovement(
                    uid = uid,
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
        return resolved
    }

    private suspend fun recordStockMovement(
        uid: String,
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
        val docRef = movementsCol(uid).document()
        docRef.set(
            mapOf(
                "userId" to uid,
                "itemId" to itemId.take(128),
                "itemName" to itemName.take(150),
                "hsnSac" to hsnSac.take(20),
                "unit" to unit.take(20),
                "movementType" to movementType.name,
                "quantityDelta" to quantityDelta,
                "balanceAfter" to balanceAfter,
                "referenceInvoiceId" to referenceInvoiceId.take(128),
                "referenceInvoiceNo" to referenceInvoiceNo.take(50),
                "partyName" to partyName.take(150),
                "note" to note.take(300),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    private suspend fun bumpInvoiceCounterIfNeeded(uid: String, usedInvoiceNo: String) {
        val numericTail = usedInvoiceNo.filter { it.isDigit() }.toLongOrNull() ?: return
        val docRef = userDoc(uid)
        val snap = docRef.get().await()
        if (!snap.exists()) return
        val currentNext = snap.getLong("nextInvoiceNumber") ?: 1001L
        if (numericTail >= currentNext) {
            docRef.update(
                mapOf(
                    "nextInvoiceNumber" to (numericTail + 1L).coerceAtMost(99999999L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    private fun buildInvoiceFirestoreMap(
        uid: String,
        inv: Invoice,
        isCreate: Boolean,
    ): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "invoiceNumber" to inv.invoiceNumber.trim().take(50),
            "invoiceDate" to inv.invoiceDate.trim().ifBlank { IndianGstCalculator.todayFormatted() }.take(30),
            "billType" to BillType.fromRaw(inv.billType).name,
            "paymentStatus" to PaymentStatus.fromRaw(inv.paymentStatus).name,
            "paymentMode" to inv.paymentMode.trim().take(80),
            "ewayBillNumber" to inv.ewayBillNumber.trim().take(50),
            "deliveryNote" to inv.deliveryNote.trim().take(100),
            "vehicleNumber" to inv.vehicleNumber.trim().uppercase(Locale.US).take(40),
            "buyerName" to inv.buyerName.trim().take(150),
            "buyerAddress" to inv.buyerAddress.trim().take(400),
            "buyerCityPin" to inv.buyerCityPin.trim().take(150),
            "buyerGstin" to inv.buyerGstin.trim().uppercase(Locale.US).take(25),
            "buyerState" to inv.buyerState.trim().take(100),
            "buyerMobile" to inv.buyerMobile.trim().take(30),
            "consigneeName" to inv.consigneeName.trim().take(150),
            "consigneeAddress" to inv.consigneeAddress.trim().take(400),
            "consigneeState" to inv.consigneeState.trim().take(100),
            "buyerOrderNo" to inv.buyerOrderNo.trim().take(60),
            "buyerOrderDate" to inv.buyerOrderDate.trim().take(30),
            "dispatchDocNo" to inv.dispatchDocNo.trim().take(60),
            "deliveryNoteDate" to inv.deliveryNoteDate.trim().take(30),
            "dispatchedThrough" to inv.dispatchedThrough.trim().take(100),
            "destination" to inv.destination.trim().take(150),
            "termsOfDelivery" to inv.termsOfDelivery.trim().take(200),
            "taxType" to TaxType.fromRaw(inv.taxType).name,
            "items" to inv.items.take(50).map { it.toFirestoreMap() },
            "totalQty" to inv.totalQty.coerceAtLeast(0.0),
            "taxableValue" to inv.taxableValue.coerceAtLeast(0.0),
            "igstAmount" to inv.igstAmount.coerceAtLeast(0.0),
            "cgstAmount" to inv.cgstAmount.coerceAtLeast(0.0),
            "sgstAmount" to inv.sgstAmount.coerceAtLeast(0.0),
            "totalTax" to inv.totalTax.coerceAtLeast(0.0),
            "roundOff" to inv.roundOff.coerceIn(-100.0, 100.0),
            "grandTotal" to inv.grandTotal.coerceAtLeast(0.0),
            "amountInWords" to inv.amountInWords.trim().take(300),
            "stockUpdated" to inv.stockUpdated,
            "notes" to inv.notes.trim().take(500),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (isCreate) {
            map["userId"] = uid
            map["source"] = InvoiceSource.fromRaw(inv.source).name
            map["createdAt"] = FieldValue.serverTimestamp()
        }
        return map
    }
}
