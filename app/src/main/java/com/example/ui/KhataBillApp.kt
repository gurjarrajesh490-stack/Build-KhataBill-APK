package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.AiBillExtractor
import com.example.data.BillingDataStore
import com.example.data.KhataBillRepository
import com.example.data.LocalBillingStore
import com.example.firebase.onGoogleSignInClicked
import com.example.firebase.signOut
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.Invoice
import com.example.model.Party
import com.example.model.PaymentStatus
import com.example.model.UiState
import com.example.ui.screens.BillsScreen
import com.example.ui.screens.BulkUploadScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.InvoiceEditorScreen
import com.example.ui.screens.InvoiceTemplatesScreen
import com.example.ui.screens.ProfilePartiesScreen
import com.example.ui.screens.TaxInvoicePreviewScreen
import com.example.util.BackupRestoreManager
import com.example.viewmodel.KhataBillViewModel
import com.google.firebase.firestore.FirebaseFirestore

private enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    DASHBOARD("Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    BILLS("Bills", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    CUSTOMERS("Customers", Icons.Filled.People, Icons.Outlined.People),
    INVENTORY("Stock", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
    PROFILE("Settings", Icons.Filled.Business, Icons.Outlined.Business),
}

private sealed interface SubScreen {
    data object None : SubScreen
    data object BulkUpload : SubScreen
    data class InvoiceTemplates(val returnToInvoiceId: String? = null) : SubScreen
    data class PreviewInvoice(val invoiceId: String) : SubScreen
    data class EditInvoice(
        val invoice: Invoice?,
        val defaultType: BillType,
        val initialCustomer: Party? = null,
        val openAiScanOnStart: Boolean = false,
    ) : SubScreen
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataBillApp(
    currentUserId: String,
    isCloudSignedIn: Boolean,
    userEmail: String,
    onAuthStateUpdated: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: KhataBillViewModel = viewModel(
        key = "${currentUserId}_$isCloudSignedIn",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dataStore: BillingDataStore = if (isCloudSignedIn) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    KhataBillRepository(db)
                } else {
                    LocalBillingStore(app)
                }
                KhataBillViewModel(
                    repository = dataStore,
                    aiBillExtractor = AiBillExtractor(),
                    currentUserId = currentUserId,
                    appContext = app.applicationContext,
                )
            }
        },
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val invoicesState by viewModel.invoicesState.collectAsStateWithLifecycle()
    val inventoryState by viewModel.inventoryState.collectAsStateWithLifecycle()
    val partiesState by viewModel.partiesState.collectAsStateWithLifecycle()
    val movementsState by viewModel.stockMovementsState.collectAsStateWithLifecycle()
    val bulkState by viewModel.bulkState.collectAsStateWithLifecycle()
    val aiSmartScanEnabled by viewModel.aiSmartScanEnabled.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var showBackupOptionsDialog by remember { mutableStateOf(false) }
    var isSigningInWithGoogle by remember { mutableStateOf(false) }

    val triggerGoogleSignIn: () -> Unit = {
        if (!isSigningInWithGoogle) {
            isSigningInWithGoogle = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isSigningInWithGoogle = false
                    onAuthStateUpdated()
                },
                onAuthError = { msg ->
                    isSigningInWithGoogle = false
                    viewModel.showMessage(
                        "Google Sign-In unavailable on this device ($msg). Continuing in Offline Mode.",
                    )
                },
                scope = scope,
                onAuthCancelled = {
                    isSigningInWithGoogle = false
                },
            )
        }
    }

    val createBackupDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.saveBackupToUri(context, uri)
            }
        },
    )

    val openRestoreDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.restoreBackupFromUri(context, uri)
            }
        },
    )

    val triggerBackupData: () -> Unit = { showBackupOptionsDialog = true }
    val triggerRestoreBackup: () -> Unit = {
        openRestoreDocLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    val activeProfile = (profileState as? UiState.Success)?.data ?: BusinessProfile()
    val invoicesList = (invoicesState as? UiState.Success)?.data ?: emptyList()
    val inventoryList = (inventoryState as? UiState.Success)?.data ?: emptyList()
    val partiesList = (partiesState as? UiState.Success)?.data ?: emptyList()

    var billsSelectedCount by remember { mutableStateOf(0) }

    when (val active = subScreen) {
        is SubScreen.EditInvoice -> {
            InvoiceEditorScreen(
                initialInvoice = active.invoice,
                defaultBillType = active.defaultType,
                profile = activeProfile,
                inventory = inventoryList,
                parties = partiesList,
                busy = busy,
                onBack = { subScreen = SubScreen.None },
                onSave = { invoice, autoUpdateStock ->
                    viewModel.saveInvoice(invoice, autoUpdateStock) { saved ->
                        subScreen = SubScreen.PreviewInvoice(saved.id)
                    }
                },
                initialCustomer = active.initialCustomer,
                onQuickAddCustomer = { viewModel.saveParty(it) },
                existingInvoices = invoicesList,
                aiSmartScanEnabled = aiSmartScanEnabled,
                openAiScanOnStart = active.openAiScanOnStart,
                onScanOrderImage = { uri, bType ->
                    viewModel.scanOrderForAutoFill(context = context, imageUri = uri, billType = bType)
                },
                onScanOrderText = { text, bType ->
                    viewModel.scanOrderForAutoFill(context = context, pastedText = text, billType = bType)
                },
            )
            return
        }
        SubScreen.BulkUpload -> {
            BackHandler { subScreen = SubScreen.None }
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = { Text("Bulk Upload Old Bills") },
                        navigationIcon = {
                            IconButton(
                                onClick = { subScreen = SubScreen.None },
                                modifier = Modifier.testTag("bulk_back_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                    )
                },
            ) { innerPad ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPad)) {
                    BulkUploadScreen(
                        bulkState = bulkState,
                        onSetDefaultBillType = viewModel::setBulkDefaultBillType,
                        onSetAutoUpdateStock = viewModel::setBulkAutoUpdateStock,
                        onSetAutoCreateMissing = viewModel::setBulkAutoCreateMissing,
                        onScanImages = { uris -> viewModel.scanBulkImages(context, uris) },
                        onImportFiles = { uris -> viewModel.importBulkFiles(context, uris) },
                        onParsePastedText = viewModel::parsePastedText,
                        onToggleSelect = viewModel::toggleDraftSelected,
                        onToggleDraftType = viewModel::toggleDraftBillType,
                        onRemoveDraft = viewModel::removeDraft,
                        onClearQueue = viewModel::clearBulkQueue,
                        onCommitImport = {
                            viewModel.commitBulkImport {
                                subScreen = SubScreen.None
                                currentTab = MainTab.BILLS
                            }
                        },
                        onShowMessage = viewModel::showMessage,
                    )
                }
            }
            return
        }
        is SubScreen.InvoiceTemplates -> {
            val previewSource = active.returnToInvoiceId?.let { id ->
                invoicesList.firstOrNull { it.id == id }
            } ?: invoicesList.firstOrNull()
            InvoiceTemplatesScreen(
                profile = activeProfile,
                sampleSourceInvoice = previewSource,
                busy = busy,
                onBack = {
                    subScreen = active.returnToInvoiceId?.let { SubScreen.PreviewInvoice(it) }
                        ?: SubScreen.None
                },
                onApplyTemplate = { selected ->
                    viewModel.updateInvoiceTemplate(selected) {
                        subScreen = active.returnToInvoiceId?.let { SubScreen.PreviewInvoice(it) }
                            ?: SubScreen.None
                    }
                },
            )
            return
        }
        is SubScreen.PreviewInvoice -> {
            val found = invoicesList.firstOrNull { it.id == active.invoiceId }
            if (found != null) {
                TaxInvoicePreviewScreen(
                    invoice = found,
                    profile = activeProfile,
                    onBack = { subScreen = SubScreen.None },
                    onEdit = {
                        subScreen = SubScreen.EditInvoice(found, BillType.fromRaw(found.billType))
                    },
                    onOpenTemplates = {
                        subScreen = SubScreen.InvoiceTemplates(returnToInvoiceId = found.id)
                    },
                    onTogglePaid = {
                        val next = if (found.paymentStatus == PaymentStatus.PAID.name) {
                            PaymentStatus.UNPAID
                        } else {
                            PaymentStatus.PAID
                        }
                        viewModel.updatePaymentStatus(found.id, next, found.paymentMode)
                    },
                    onDelete = {
                        viewModel.deleteInvoice(found) {
                            subScreen = SubScreen.None
                        }
                    },
                    onShowMessage = { viewModel.showMessage(it) },
                )
                return
            } else {
                subScreen = SubScreen.None
            }
        }
        SubScreen.None -> Unit
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (currentTab == MainTab.BILLS && billsSelectedCount == 0) {
                    ExtendedFloatingActionButton(
                        onClick = { subScreen = SubScreen.EditInvoice(null, BillType.SALE) },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.dashboard_fab_new_invoice)) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_invoice_bills"),
                    )
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            profileState = profileState,
                            invoicesState = invoicesState,
                            inventoryState = inventoryState,
                            onNewSaleBill = { subScreen = SubScreen.EditInvoice(null, BillType.SALE) },
                            onNewPurchaseBill = { subScreen = SubScreen.EditInvoice(null, BillType.PURCHASE) },
                            onOpenBulkUpload = { subScreen = SubScreen.BulkUpload },
                            onOpenInventory = { currentTab = MainTab.INVENTORY },
                            onOpenProfile = { currentTab = MainTab.PROFILE },
                            onOpenInvoice = { inv -> subScreen = SubScreen.PreviewInvoice(inv.id) },
                            onOpenAllBills = { currentTab = MainTab.BILLS },
                            onBackupData = triggerBackupData,
                            onRestoreBackup = triggerRestoreBackup,
                            onOpenTemplates = { subScreen = SubScreen.InvoiceTemplates() },
                            isCloudSignedIn = isCloudSignedIn,
                            isSigningIn = isSigningInWithGoogle,
                            onSignInWithGoogle = triggerGoogleSignIn,
                        )

                        MainTab.BILLS -> BillsScreen(
                            invoicesState = invoicesState,
                            profile = activeProfile,
                            onOpenInvoice = { inv -> subScreen = SubScreen.PreviewInvoice(inv.id) },
                            onCreateSale = { subScreen = SubScreen.EditInvoice(null, BillType.SALE) },
                            onCreatePurchase = { subScreen = SubScreen.EditInvoice(null, BillType.PURCHASE) },
                            onOpenBulkUpload = { subScreen = SubScreen.BulkUpload },
                            onShowMessage = viewModel::showMessage,
                            onSelectionCountChanged = { billsSelectedCount = it },
                        )

                        MainTab.CUSTOMERS -> CustomersScreen(
                            partiesState = partiesState,
                            onSaveCustomer = { viewModel.saveParty(it) },
                            onDeleteCustomer = { viewModel.deleteParty(it) },
                            onCreateInvoiceForCustomer = { customer ->
                                val billType = if (customer.partyType == com.example.model.PartyType.SUPPLIER.name) {
                                    BillType.PURCHASE
                                } else {
                                    BillType.SALE
                                }
                                subScreen = SubScreen.EditInvoice(
                                    invoice = null,
                                    defaultType = billType,
                                    initialCustomer = customer,
                                )
                            },
                        )

                        MainTab.INVENTORY -> InventoryScreen(
                            inventoryState = inventoryState,
                            movementsState = movementsState,
                            onSaveItem = { viewModel.saveInventoryItem(it) },
                            onAdjustStock = { item, delta, note -> viewModel.adjustStock(item, delta, note) },
                            onDeleteItem = { viewModel.deleteInventoryItem(it) },
                        )

                        MainTab.PROFILE -> ProfilePartiesScreen(
                            profileState = profileState,
                            partiesState = partiesState,
                            userEmail = userEmail,
                            isCloudSignedIn = isCloudSignedIn,
                            isSigningIn = isSigningInWithGoogle,
                            busy = busy,
                            aiSmartScanEnabled = aiSmartScanEnabled,
                            onToggleAiSmartScan = viewModel::setAiSmartScanEnabled,
                            onQuickTriggerAiScan = {
                                subScreen = SubScreen.EditInvoice(
                                    invoice = null,
                                    defaultType = BillType.SALE,
                                    openAiScanOnStart = true,
                                )
                            },
                            onOpenBulkUpload = { subScreen = SubScreen.BulkUpload },
                            onOpenBulkPdfExport = { currentTab = MainTab.BILLS },
                            onSaveProfile = { viewModel.saveProfile(it) },
                            onSaveParty = { viewModel.saveParty(it) },
                            onDeleteParty = { viewModel.deleteParty(it) },
                            onSignInWithGoogle = triggerGoogleSignIn,
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onAuthStateUpdated,
                                )
                            },
                            onBackupData = triggerBackupData,
                            onRestoreBackup = triggerRestoreBackup,
                            onOpenTemplates = { subScreen = SubScreen.InvoiceTemplates() },
                        )
                    }
                }
            }
        }
    }

    if (showBackupOptionsDialog) {
        val suggestedName = remember { BackupRestoreManager.defaultBackupFileName() }
        AlertDialog(
            onDismissRequest = { showBackupOptionsDialog = false },
            title = { Text(stringResource(R.string.backup_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.backup_dialog_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "File: $suggestedName (${invoicesList.size} bills • ${partiesList.size} parties • ${inventoryList.size} stock items)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            showBackupOptionsDialog = false
                            viewModel.shareBackup(context)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("backup_dialog_share_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_share_whatsapp))
                    }
                    OutlinedButton(
                        onClick = {
                            showBackupOptionsDialog = false
                            createBackupDocLauncher.launch(suggestedName)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("backup_dialog_save_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_save_storage))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBackupOptionsDialog = false }) {
                    Text("Close")
                }
            },
        )
    }
}
