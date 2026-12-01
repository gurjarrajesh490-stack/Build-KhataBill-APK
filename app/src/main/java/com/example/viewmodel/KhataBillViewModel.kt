package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiBillExtractor
import com.example.data.BillingDataStore
import com.example.model.BillType
import com.example.model.BulkBillDraft
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.InvoiceTemplate
import com.example.model.Party
import com.example.model.PaymentStatus
import com.example.model.StockMovement
import com.example.model.UiState
import com.example.util.BackupRestoreManager
import com.example.util.BulkBillParser
import com.example.util.IndianGstCalculator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BulkUploadUiState(
    val queue: List<BulkBillDraft> = emptyList(),
    val processing: Boolean = false,
    val progressMessage: String = "",
    val errorMessage: String? = null,
    val defaultBillType: BillType = BillType.SALE,
    val autoUpdateStock: Boolean = true,
    val autoCreateMissingItems: Boolean = true,
)

class KhataBillViewModel(
    private val repository: BillingDataStore,
    private val aiBillExtractor: AiBillExtractor,
    private val currentUserId: String,
    appContext: Context? = null,
) : ViewModel() {

    private val prefs = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val profileState: StateFlow<UiState<BusinessProfile?>> =
        repository.observeProfile(currentUserId).toUiState("Failed to load business profile")

    val invoicesState: StateFlow<UiState<List<Invoice>>> =
        repository.observeInvoices(currentUserId).toUiState("Failed to load invoices")

    val inventoryState: StateFlow<UiState<List<InventoryItem>>> =
        repository.observeInventory(currentUserId).toUiState("Failed to load inventory")

    val partiesState: StateFlow<UiState<List<Party>>> =
        repository.observeParties(currentUserId).toUiState("Failed to load parties")

    val stockMovementsState: StateFlow<UiState<List<StockMovement>>> =
        repository.observeStockMovements(currentUserId).toUiState("Failed to load stock ledger")

    private val _aiSmartScanEnabled = MutableStateFlow(
        prefs?.getBoolean(KEY_AI_SMART_SCAN_ENABLED, true) ?: true,
    )
    val aiSmartScanEnabled: StateFlow<Boolean> = _aiSmartScanEnabled.asStateFlow()

    private val _bulkState = MutableStateFlow(BulkUploadUiState())
    val bulkState: StateFlow<BulkUploadUiState> = _bulkState.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun setAiSmartScanEnabled(enabled: Boolean) {
        _aiSmartScanEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_AI_SMART_SCAN_ENABLED, enabled)?.apply()
        _snackbarMessage.value = if (enabled) {
            "AI Smart Scan enabled on New Invoice form"
        } else {
            "AI Smart Scan hidden on New Invoice form"
        }
    }

    suspend fun scanOrderForAutoFill(
        context: Context,
        imageUri: Uri? = null,
        pastedText: String = "",
        billType: BillType = BillType.SALE,
    ): Result<Invoice> {
        val result = aiBillExtractor.extractSingleOrderForAutoFill(
            context = context,
            imageUri = imageUri,
            pastedText = pastedText,
            sellerState = currentSellerState(),
            defaultBillType = billType,
        )
        return result.map { extracted ->
            val currentParties = (partiesState.value as? UiState.Success)?.data ?: emptyList()
            IndianGstCalculator.normalizeInvoice(
                invoice = extracted,
                sellerState = currentSellerState(),
                parties = currentParties,
            )
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    private fun currentInventoryList(): List<InventoryItem> =
        (inventoryState.value as? UiState.Success)?.data ?: emptyList()

    private fun currentSellerState(): String =
        (profileState.value as? UiState.Success)?.data?.state?.takeIf { it.isNotBlank() } ?: "Rajasthan"

    // --- PROFILE ACTIONS ---

    fun saveProfile(profile: BusinessProfile, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveProfile(currentUserId, profile)
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = "Business profile saved"
                onDone()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save profile"
            }
        }
    }

    fun updateInvoiceTemplate(template: InvoiceTemplate, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val base = (profileState.value as? UiState.Success)?.data
                ?: BusinessProfile(companyName = "My Business", state = "Rajasthan")
            val updated = base.copy(
                companyName = base.companyName.ifBlank { "My Business" },
                state = base.state.ifBlank { "Rajasthan" },
                invoiceTemplate = template.name,
            )
            val result = repository.saveProfile(currentUserId, updated)
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = "${template.displayName} invoice template applied!"
                onDone()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to apply invoice template"
            }
        }
    }

    // --- PARTY ACTIONS ---

    fun saveParty(party: Party, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveParty(currentUserId, party)
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = "Party saved"
                onDone()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save party"
            }
        }
    }

    fun deleteParty(partyId: String) {
        viewModelScope.launch {
            val result = repository.deleteParty(currentUserId, partyId)
            result.onSuccess {
                _snackbarMessage.value = "Party deleted"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to delete party"
            }
        }
    }

    // --- INVENTORY ACTIONS ---

    fun saveInventoryItem(item: InventoryItem, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveInventoryItem(currentUserId, item)
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = if (item.id.isBlank()) "Item added to inventory" else "Inventory item updated"
                onDone()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save item"
            }
        }
    }

    fun adjustStock(item: InventoryItem, deltaQty: Double, note: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.adjustStockManually(currentUserId, item, deltaQty, note)
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = "Stock updated for ${item.name}"
                onDone()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to adjust stock"
            }
        }
    }

    fun deleteInventoryItem(itemId: String) {
        viewModelScope.launch {
            val result = repository.deleteInventoryItem(currentUserId, itemId)
            result.onSuccess {
                _snackbarMessage.value = "Inventory item deleted"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to delete item"
            }
        }
    }

    // --- INVOICE ACTIONS ---

    fun saveInvoice(
        invoice: Invoice,
        autoUpdateStock: Boolean = true,
        onSaved: (Invoice) -> Unit = {},
    ) {
        val currentInvoices = (invoicesState.value as? UiState.Success)?.data ?: emptyList()
        if (IndianGstCalculator.isDuplicateInvoiceNumber(
                candidate = invoice.invoiceNumber,
                existingInvoices = currentInvoices,
                excludeInvoiceId = invoice.id,
            )
        ) {
            _snackbarMessage.value = "Invoice #${invoice.invoiceNumber.trim()} already exists. Use a unique invoice number."
            return
        }

        viewModelScope.launch {
            _busy.value = true
            val result = repository.saveInvoiceWithAutoStock(
                userId = currentUserId,
                rawInvoice = invoice,
                existingInventory = currentInventoryList(),
                updateStock = autoUpdateStock,
                autoCreateMissingItems = true,
                incrementProfileCounter = invoice.id.isBlank(),
            )
            _busy.value = false
            result.onSuccess { saved ->
                _snackbarMessage.value = if (autoUpdateStock) {
                    "Bill #${saved.invoiceNumber} saved & stock updated"
                } else {
                    "Bill #${saved.invoiceNumber} saved"
                }
                onSaved(saved)
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save invoice"
            }
        }
    }

    fun updatePaymentStatus(invoiceId: String, status: PaymentStatus, paymentMode: String) {
        viewModelScope.launch {
            val result = repository.updateInvoicePaymentStatus(currentUserId, invoiceId, status, paymentMode)
            result.onSuccess {
                _snackbarMessage.value = "Marked as ${status.name}"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to update payment status"
            }
        }
    }

    fun deleteInvoice(invoice: Invoice, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            val result = repository.deleteInvoiceWithStockReversal(
                userId = currentUserId,
                invoice = invoice,
                existingInventory = currentInventoryList(),
            )
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = if (invoice.stockUpdated) {
                    "Bill #${invoice.invoiceNumber} deleted & stock reversed"
                } else {
                    "Bill #${invoice.invoiceNumber} deleted"
                }
                onDeleted()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to delete invoice"
            }
        }
    }

    // --- OFFLINE JSON BACKUP & RESTORE ---

    fun buildBackupJson(): String {
        val profile = (profileState.value as? UiState.Success)?.data
        val parties = (partiesState.value as? UiState.Success)?.data ?: emptyList()
        val inventory = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        val invoices = (invoicesState.value as? UiState.Success)?.data ?: emptyList()
        return BackupRestoreManager.buildBackupJson(
            profile = profile,
            parties = parties,
            inventory = inventory,
            invoices = invoices,
        )
    }

    fun shareBackup(context: Context) {
        viewModelScope.launch {
            _busy.value = true
            val json = withContext(Dispatchers.Default) { buildBackupJson() }
            val result = withContext(Dispatchers.IO) {
                BackupRestoreManager.shareBackupViaChooser(context, json)
            }
            _busy.value = false
            result.onSuccess { fileName ->
                _snackbarMessage.value = "Backup ready: $fileName"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to share backup file"
            }
        }
    }

    fun saveBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            val json = withContext(Dispatchers.Default) { buildBackupJson() }
            val result = withContext(Dispatchers.IO) {
                BackupRestoreManager.writeBackupToUri(context, uri, json)
            }
            _busy.value = false
            result.onSuccess {
                _snackbarMessage.value = "Backup saved: ${BackupRestoreManager.defaultBackupFileName()}"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save backup file"
            }
        }
    }

    fun restoreBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            val parsedResult = withContext(Dispatchers.IO) {
                BackupRestoreManager.readBackupFromUri(context, uri)
            }
            val bundle = parsedResult.getOrElse { err ->
                _busy.value = false
                _snackbarMessage.value = err.localizedMessage ?: "Invalid backup JSON file"
                return@launch
            }
            val existingProfile = (profileState.value as? UiState.Success)?.data
            val existingParties = (partiesState.value as? UiState.Success)?.data ?: emptyList()
            val existingInventory = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
            val existingInvoices = (invoicesState.value as? UiState.Success)?.data ?: emptyList()

            val restoreResult = repository.restoreFromBackup(
                userId = currentUserId,
                bundle = bundle,
                existingProfile = existingProfile,
                existingParties = existingParties,
                existingInventory = existingInventory,
                existingInvoices = existingInvoices,
            )
            _busy.value = false
            restoreResult.onSuccess { summary ->
                _snackbarMessage.value =
                    "Backup Restored Successfully! ${summary.restoredInvoices} bills, ${summary.restoredParties} parties, ${summary.restoredInventory} items (Next #${summary.nextInvoiceNumber})"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to restore backup"
            }
        }
    }

    // --- BULK MULTI-FORMAT OLD BILL UPLOAD ---

    fun setBulkDefaultBillType(type: BillType) {
        _bulkState.update { it.copy(defaultBillType = type) }
    }

    fun setBulkAutoUpdateStock(enabled: Boolean) {
        _bulkState.update { it.copy(autoUpdateStock = enabled) }
    }

    fun setBulkAutoCreateMissing(enabled: Boolean) {
        _bulkState.update { it.copy(autoCreateMissingItems = enabled) }
    }

    fun toggleDraftSelected(localId: String) {
        _bulkState.update { state ->
            state.copy(
                queue = state.queue.map {
                    if (it.localId == localId) it.copy(selected = !it.selected) else it
                },
            )
        }
    }

    fun toggleDraftBillType(localId: String) {
        _bulkState.update { state ->
            state.copy(
                queue = state.queue.map { draft ->
                    if (draft.localId == localId) {
                        val next = if (draft.invoice.billType == BillType.SALE.name) BillType.PURCHASE else BillType.SALE
                        draft.copy(invoice = draft.invoice.copy(billType = next.name))
                    } else {
                        draft
                    }
                },
            )
        }
    }

    fun removeDraft(localId: String) {
        _bulkState.update { state ->
            state.copy(queue = state.queue.filterNot { it.localId == localId })
        }
    }

    fun clearBulkQueue() {
        _bulkState.update { it.copy(queue = emptyList(), errorMessage = null) }
    }

    fun scanBulkImages(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val sellerState = currentSellerState()
            val defaultType = _bulkState.value.defaultBillType
            val errors = mutableListOf<String>()
            val added = mutableListOf<BulkBillDraft>()

            _bulkState.update {
                it.copy(
                    processing = true,
                    errorMessage = null,
                    progressMessage = "Scanning 0/${uris.size} bill images with AI...",
                )
            }

            uris.forEachIndexed { idx, uri ->
                val fileName = resolveFileName(context, uri, "bill_photo_${idx + 1}.jpg")
                _bulkState.update {
                    it.copy(progressMessage = "Scanning ${idx + 1}/${uris.size}: $fileName")
                }
                val result = aiBillExtractor.extractFromImageUri(
                    context = context,
                    uri = uri,
                    fileName = fileName,
                    sellerState = sellerState,
                    defaultBillType = defaultType,
                )
                result.onSuccess { drafts -> added.addAll(drafts) }
                    .onFailure { err -> errors.add("$fileName: ${err.localizedMessage ?: "Failed"}") }
            }

            _bulkState.update { state ->
                state.copy(
                    processing = false,
                    progressMessage = "",
                    queue = state.queue + added,
                    errorMessage = errors.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                )
            }
            if (added.isNotEmpty()) {
                _snackbarMessage.value = "Extracted ${added.size} bill(s) ready for review"
            }
        }
    }

    fun importBulkFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val sellerState = currentSellerState()
            val defaultType = _bulkState.value.defaultBillType
            val errors = mutableListOf<String>()
            val added = mutableListOf<BulkBillDraft>()

            _bulkState.update {
                it.copy(
                    processing = true,
                    errorMessage = null,
                    progressMessage = "Reading 0/${uris.size} files...",
                )
            }

            uris.forEachIndexed { idx, uri ->
                val fileName = resolveFileName(context, uri, "file_${idx + 1}")
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                val lowerName = fileName.lowercase()
                _bulkState.update {
                    it.copy(progressMessage = "Processing ${idx + 1}/${uris.size}: $fileName")
                }

                when {
                    mime.startsWith("image/") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".png") || lowerName.endsWith(".webp") -> {
                        aiBillExtractor.extractFromImageUri(context, uri, fileName, sellerState, defaultType)
                            .onSuccess { added.addAll(it) }
                            .onFailure { errors.add("$fileName: ${it.localizedMessage ?: "Image parse failed"}") }
                    }
                    mime == "application/pdf" || lowerName.endsWith(".pdf") -> {
                        aiBillExtractor.extractFromPdfUri(
                            context = context,
                            uri = uri,
                            fileName = fileName,
                            sellerState = sellerState,
                            defaultBillType = defaultType,
                            onProgress = { msg ->
                                _bulkState.update { it.copy(progressMessage = msg) }
                            },
                        )
                            .onSuccess { added.addAll(it) }
                            .onFailure { errors.add("$fileName: ${it.localizedMessage ?: "PDF scan failed"}") }
                    }
                    else -> {
                        val text = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            }.getOrNull()
                        }
                        if (text.isNullOrBlank()) {
                            errors.add("$fileName: File is empty or unreadable (try CSV, JSON, PDF, or photo)")
                        } else {
                            // Try instant deterministic CSV/TSV/JSON parser first; fall back to Gemini AI for any custom format!
                            val deterministic = BulkBillParser.parseTextContent(text, fileName, sellerState, defaultType)
                            if (deterministic.isNotEmpty()) {
                                added.addAll(deterministic)
                            } else {
                                aiBillExtractor.extractFromArbitraryText(text, fileName, sellerState, defaultType)
                                    .onSuccess { added.addAll(it) }
                                    .onFailure { errors.add("$fileName: ${it.localizedMessage ?: "Could not parse format"}") }
                            }
                        }
                    }
                }
            }

            _bulkState.update { state ->
                state.copy(
                    processing = false,
                    progressMessage = "",
                    queue = state.queue + added,
                    errorMessage = errors.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                )
            }
            if (added.isNotEmpty()) {
                _snackbarMessage.value = "Loaded ${added.size} bill(s) into review queue"
            }
        }
    }

    fun parsePastedText(rawText: String, forceAi: Boolean = false) {
        if (rawText.isBlank()) {
            _snackbarMessage.value = "Paste CSV, Excel, JSON, or raw bill text first"
            return
        }
        viewModelScope.launch {
            val sellerState = currentSellerState()
            val defaultType = _bulkState.value.defaultBillType

            if (!forceAi) {
                val deterministic = BulkBillParser.parseTextContent(rawText, "Pasted Data", sellerState, defaultType)
                if (deterministic.isNotEmpty()) {
                    _bulkState.update { state ->
                        state.copy(queue = state.queue + deterministic, errorMessage = null)
                    }
                    _snackbarMessage.value = "Parsed ${deterministic.size} bill(s) instantly"
                    return@launch
                }
            }

            _bulkState.update {
                it.copy(
                    processing = true,
                    errorMessage = null,
                    progressMessage = "AI is reading your custom bill format...",
                )
            }
            val result = aiBillExtractor.extractFromArbitraryText(rawText, "Pasted Text", sellerState, defaultType)
            result.onSuccess { drafts ->
                _bulkState.update { state ->
                    state.copy(processing = false, progressMessage = "", queue = state.queue + drafts)
                }
                _snackbarMessage.value = "AI extracted ${drafts.size} bill(s)!"
            }.onFailure { err ->
                _bulkState.update {
                    it.copy(
                        processing = false,
                        progressMessage = "",
                        errorMessage = err.localizedMessage ?: "Failed to parse pasted bill text",
                    )
                }
            }
        }
    }

    fun commitBulkImport(onComplete: () -> Unit = {}) {
        val state = _bulkState.value
        val selectedInvoices = state.queue.filter { it.selected }.map { it.invoice }
        if (selectedInvoices.isEmpty()) {
            _snackbarMessage.value = "Select at least one bill to import"
            return
        }
        viewModelScope.launch {
            _bulkState.update {
                it.copy(
                    processing = true,
                    progressMessage = "Importing ${selectedInvoices.size} bills & updating stock...",
                    errorMessage = null,
                )
            }
            val result = repository.bulkImportInvoices(
                userId = currentUserId,
                invoices = selectedInvoices,
                existingInventory = currentInventoryList(),
                updateStock = state.autoUpdateStock,
                autoCreateMissingItems = state.autoCreateMissingItems,
            )
            result.onSuccess { count ->
                _bulkState.update {
                    it.copy(
                        processing = false,
                        progressMessage = "",
                        queue = it.queue.filterNot { d -> d.selected },
                    )
                }
                _snackbarMessage.value = if (state.autoUpdateStock) {
                    "Imported $count bill(s) & automatically updated inventory stock!"
                } else {
                    "Imported $count bill(s) successfully!"
                }
                onComplete()
            }.onFailure { err ->
                _bulkState.update {
                    it.copy(
                        processing = false,
                        progressMessage = "",
                        errorMessage = err.localizedMessage ?: "Bulk import failed",
                    )
                }
            }
        }
    }

    private fun resolveFileName(context: Context, uri: Uri, fallback: String): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                }
        }.getOrNull() ?: fallback
    }

    private fun <T> Flow<T>.toUiState(defaultError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, defaultError, rootError)
                emit(UiState.Error(rootError.message ?: defaultError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    private companion object {
        const val TAG = "KhataBillVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val PREFS_NAME = "khatabill_settings_prefs"
        const val KEY_AI_SMART_SCAN_ENABLED = "ai_smart_scan_enabled"
    }
}
