package com.example.data

import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.Party
import com.example.model.PaymentStatus
import com.example.model.StockMovement
import com.example.util.BillingBackupBundle
import com.example.util.RestoreSummary
import kotlinx.coroutines.flow.Flow

interface BillingDataStore {
    fun observeProfile(userId: String): Flow<BusinessProfile?>
    fun observeInvoices(userId: String): Flow<List<Invoice>>
    fun observeInventory(userId: String): Flow<List<InventoryItem>>
    fun observeParties(userId: String): Flow<List<Party>>
    fun observeStockMovements(userId: String): Flow<List<StockMovement>>

    suspend fun saveProfile(userId: String, profile: BusinessProfile): Result<Unit>
    suspend fun saveParty(userId: String, party: Party): Result<Unit>
    suspend fun deleteParty(userId: String, partyId: String): Result<Unit>

    suspend fun saveInventoryItem(userId: String, item: InventoryItem): Result<String>
    suspend fun adjustStockManually(
        userId: String,
        item: InventoryItem,
        deltaQty: Double,
        note: String,
    ): Result<Unit>

    suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit>

    suspend fun saveInvoiceWithAutoStock(
        userId: String,
        rawInvoice: Invoice,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean = true,
        autoCreateMissingItems: Boolean = true,
        incrementProfileCounter: Boolean = true,
    ): Result<Invoice>

    suspend fun bulkImportInvoices(
        userId: String,
        invoices: List<Invoice>,
        existingInventory: List<InventoryItem>,
        updateStock: Boolean,
        autoCreateMissingItems: Boolean,
    ): Result<Int>

    suspend fun restoreFromBackup(
        userId: String,
        bundle: BillingBackupBundle,
        existingProfile: BusinessProfile?,
        existingParties: List<Party>,
        existingInventory: List<InventoryItem>,
        existingInvoices: List<Invoice>,
    ): Result<RestoreSummary>

    suspend fun updateInvoicePaymentStatus(
        userId: String,
        invoiceId: String,
        status: PaymentStatus,
        paymentMode: String,
    ): Result<Unit>

    suspend fun deleteInvoiceWithStockReversal(
        userId: String,
        invoice: Invoice,
        existingInventory: List<InventoryItem>,
    ): Result<Unit>
}
