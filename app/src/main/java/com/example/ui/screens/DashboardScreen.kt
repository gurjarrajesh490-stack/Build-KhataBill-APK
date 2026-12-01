package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.PaymentStatus
import com.example.model.UiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LedgerNavy
import com.example.ui.theme.LedgerNavyDark
import com.example.ui.theme.LedgerNavyLight
import com.example.ui.theme.MonoAmountStyle
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.SaffronAmberLight
import com.example.util.IndianGstCalculator

private data class DashboardMetrics(
    val totalSales: Double,
    val saleInvoiceCount: Int,
    val totalPurchases: Double,
    val unpaidReceivable: Double,
    val totalSalesGst: Double,
    val totalSkuCount: Int,
    val inStockCount: Int,
    val lowStockCount: Int,
    val outOfStockCount: Int,
    val totalUnitsOnHand: Double,
    val stockValue: Double,
    val lowStockItems: List<InventoryItem>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    profileState: UiState<BusinessProfile?>,
    invoicesState: UiState<List<Invoice>>,
    inventoryState: UiState<List<InventoryItem>>,
    onNewSaleBill: () -> Unit,
    onNewPurchaseBill: () -> Unit,
    onOpenBulkUpload: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenInvoice: (Invoice) -> Unit,
    onOpenAllBills: () -> Unit,
    onBackupData: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    isCloudSignedIn: Boolean = false,
    isSigningIn: Boolean = false,
    onSignInWithGoogle: () -> Unit = {},
) {
    val profile = (profileState as? UiState.Success)?.data
    val invoices = (invoicesState as? UiState.Success)?.data ?: emptyList()
    val inventory = (inventoryState as? UiState.Success)?.data ?: emptyList()

    val metrics = remember(invoices, inventory) {
        val saleBills = invoices.filter { it.billType == BillType.SALE.name }
        val purchaseBills = invoices.filter { it.billType == BillType.PURCHASE.name }
        val outOfStock = inventory.filter { it.currentStock <= 0.0 }
        val lowStockOnly = inventory.filter { it.currentStock > 0.0 && it.currentStock <= it.minStockAlert }
        val inStockHealthy = inventory.count { it.currentStock > it.minStockAlert }

        DashboardMetrics(
            totalSales = saleBills.sumOf { it.grandTotal },
            saleInvoiceCount = saleBills.size,
            totalPurchases = purchaseBills.sumOf { it.grandTotal },
            unpaidReceivable = saleBills
                .filter { it.paymentStatus != PaymentStatus.PAID.name }
                .sumOf { it.grandTotal },
            totalSalesGst = saleBills.sumOf { it.totalTax },
            totalSkuCount = inventory.size,
            inStockCount = inStockHealthy,
            lowStockCount = lowStockOnly.size,
            outOfStockCount = outOfStock.size,
            totalUnitsOnHand = inventory.sumOf { it.currentStock.coerceAtLeast(0.0) },
            stockValue = inventory.sumOf {
                it.currentStock.coerceAtLeast(0.0) * (if (it.purchaseRate > 0.0) it.purchaseRate else it.saleRate)
            },
            lowStockItems = inventory.filter { it.currentStock <= it.minStockAlert },
        )
    }

    val errorMsg = (invoicesState as? UiState.Error)?.message
        ?: (inventoryState as? UiState.Error)?.message
        ?: (profileState as? UiState.Error)?.message

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("dashboard_scaffold"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenProfile)
                                .testTag("dashboard_company_header"),
                        ) {
                            Text(
                                text = profile?.companyName?.ifBlank {
                                    stringResource(R.string.app_name)
                                } ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = buildString {
                                if (!profile?.gstin.isNullOrBlank()) append("GSTIN ${profile?.gstin}")
                                if (!profile?.state.isNullOrBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(profile?.state)
                                }
                                if (isEmpty()) append(stringResource(R.string.dashboard_profile_hint))
                            }
                            Text(
                                text = subtitle,
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        if (!isCloudSignedIn) {
                            TextButton(
                                onClick = onSignInWithGoogle,
                                enabled = !isSigningIn,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_google_login_button"),
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.VerifiedUser,
                                        contentDescription = stringResource(R.string.action_login_with_google),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.action_google_login_short),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onOpenProfile,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_profile_action"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Storefront,
                                contentDescription = stringResource(R.string.dashboard_edit_profile_cd),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onBackupData,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("header_backup_data_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_backup_data),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onRestoreBackup,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("header_restore_backup_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_restore_backup),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewSaleBill,
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.testTag("fab_new_invoice"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.dashboard_add_new_invoice),
                )
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isWide = maxWidth >= 600.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 960.dp)
                    .testTag("dashboard_screen"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (errorMsg != null) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("dashboard_error_banner"),
                        ) {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }

                // Summary Section Header
                item {
                    Text(
                        text = stringResource(R.string.dashboard_summary_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                // Summary Cards: Total Sales, Inventory Count, Low Stock Alerts
                item {
                    if (isWide) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            TotalSalesSummaryCard(
                                metrics = metrics,
                                onOpenAllBills = onOpenAllBills,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                InventoryCountSummaryCard(
                                    metrics = metrics,
                                    isLoading = inventoryState is UiState.Loading,
                                    onOpenInventory = onOpenInventory,
                                    modifier = Modifier.weight(1f),
                                )
                                LowStockAlertsSummaryCard(
                                    metrics = metrics,
                                    onOpenInventory = onOpenInventory,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TotalSalesSummaryCard(
                                metrics = metrics,
                                onOpenAllBills = onOpenAllBills,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            InventoryCountSummaryCard(
                                metrics = metrics,
                                isLoading = inventoryState is UiState.Loading,
                                onOpenInventory = onOpenInventory,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            LowStockAlertsSummaryCard(
                                metrics = metrics,
                                onOpenInventory = onOpenInventory,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Quick Shortcuts Strip (2x2 balanced grid)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CompactQuickActionChip(
                                label = stringResource(R.string.dashboard_quick_purchase),
                                icon = Icons.Filled.ShoppingCart,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                onClick = onNewPurchaseBill,
                                modifier = Modifier.weight(1f).testTag("quick_new_purchase_button"),
                            )
                            CompactQuickActionChip(
                                label = stringResource(R.string.dashboard_quick_bulk),
                                icon = Icons.Filled.CloudUpload,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = onOpenBulkUpload,
                                modifier = Modifier.weight(1f).testTag("quick_bulk_upload_button"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CompactQuickActionChip(
                                label = stringResource(R.string.dashboard_quick_templates),
                                icon = Icons.Filled.Palette,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                onClick = onOpenTemplates,
                                modifier = Modifier.weight(1f).testTag("quick_templates_button"),
                            )
                            CompactQuickActionChip(
                                label = stringResource(R.string.dashboard_quick_stock),
                                icon = Icons.Filled.Inventory2,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = onOpenInventory,
                                modifier = Modifier.weight(1f).testTag("quick_inventory_button"),
                            )
                        }
                    }
                }

                // Recent Invoices Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_recent_invoices_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        TextButton(
                            onClick = onOpenAllBills,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("view_all_bills_button"),
                        ) {
                            Text("View All (${invoices.size})")
                        }
                    }
                }

                if (invoicesState is UiState.Loading) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (invoices.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ReceiptLong,
                                        contentDescription = "No invoices yet",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(14.dp).size(28.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.dashboard_no_bills_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = stringResource(R.string.dashboard_no_bills_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                OutlinedButton(
                                    onClick = onNewSaleBill,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("empty_create_invoice_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AddCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.dashboard_add_new_invoice))
                                }
                            }
                        }
                    }
                } else {
                    items(invoices.take(6), key = { it.id }) { invoice ->
                        InvoiceSummaryCard(
                            invoice = invoice,
                            onClick = { onOpenInvoice(invoice) },
                        )
                    }
                }

                item { Spacer(Modifier.height(84.dp)) }
            }
        }
    }
}

@Composable
private fun TotalSalesSummaryCard(
    metrics: DashboardMetrics,
    onOpenAllBills: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heroAmountStyle = remember {
        TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.5).sp,
        )
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenAllBills)
            .testTag("card_total_sales"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(LedgerNavyDark, LedgerNavy, LedgerNavyLight),
                    ),
                )
                .drawBehind {
                    val lineColor = Color.White.copy(alpha = 0.055f)
                    val step = 36.dp.toPx()
                    var x = step
                    while (x < size.width) {
                        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    drawCircle(
                        color = SaffronAmberLight.copy(alpha = 0.16f),
                        radius = size.minDimension * 0.52f,
                        center = Offset(size.width * 0.92f, size.height * 0.14f),
                    )
                }
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TrendingUp,
                                contentDescription = null,
                                tint = SaffronAmberLight,
                                modifier = Modifier.padding(7.dp).size(18.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.dashboard_total_sales_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = "${metrics.saleInvoiceCount} Sale Bills",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                Text(
                    text = IndianGstCalculator.formatIndianCurrency(metrics.totalSales),
                    style = heroAmountStyle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("dashboard_total_sales_value"),
                )

                Surface(
                    color = Color.White.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HeroSubStat(
                            label = stringResource(R.string.dashboard_to_collect_label),
                            value = IndianGstCalculator.formatIndianCurrency(metrics.unpaidReceivable),
                            dotColor = SaffronAmberLight,
                            modifier = Modifier.weight(1f),
                        )
                        HeroSubStat(
                            label = stringResource(R.string.dashboard_purchases_label),
                            value = IndianGstCalculator.formatIndianCurrency(metrics.totalPurchases),
                            dotColor = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f),
                        )
                        HeroSubStat(
                            label = stringResource(R.string.dashboard_gst_collected_label),
                            value = IndianGstCalculator.formatIndianCurrency(metrics.totalSalesGst),
                            dotColor = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroSubStat(
    label: String,
    value: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = value,
            style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InventoryCountSummaryCard(
    metrics: DashboardMetrics,
    isLoading: Boolean,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenInventory)
            .testTag("card_inventory_count"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Inventory2,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(8.dp).size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.dashboard_inventory_summary_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${stringResource(R.string.dashboard_inventory_stock_value)}: ${
                                IndianGstCalculator.formatIndianCurrency(metrics.stockValue)
                            }",
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Open inventory management",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (isLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InventoryCountTile(
                        count = metrics.totalSkuCount.toString(),
                        label = stringResource(R.string.dashboard_inventory_total_skus),
                        accentColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.weight(1f).testTag("inventory_count_total_skus"),
                    )
                    InventoryCountTile(
                        count = metrics.inStockCount.toString(),
                        label = stringResource(R.string.dashboard_inventory_in_stock),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.weight(1f).testTag("inventory_count_in_stock"),
                    )
                    InventoryCountTile(
                        count = IndianGstCalculator.formatQty(metrics.totalUnitsOnHand),
                        label = "Units",
                        accentColor = MaterialTheme.colorScheme.onSurface,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f).testTag("inventory_total_units_value"),
                    )
                }

                if (metrics.totalSkuCount > 0) {
                    StockHealthProgressBar(
                        inStock = metrics.inStockCount,
                        lowStock = metrics.lowStockCount,
                        outOfStock = metrics.outOfStockCount,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.dashboard_inventory_empty_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LowStockAlertsSummaryCard(
    metrics: DashboardMetrics,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alertCount = metrics.lowStockItems.size
    val hasAlerts = alertCount > 0
    val containerColor = if (hasAlerts) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (hasAlerts) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderStroke = if (hasAlerts) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = borderStroke,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenInventory)
            .testTag("card_low_stock_alerts"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = if (hasAlerts) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = if (hasAlerts) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.dashboard_low_stock_alerts_title),
                            tint = if (hasAlerts) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            },
                            modifier = Modifier.padding(8.dp).size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.dashboard_low_stock_alerts_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = contentColor,
                        )
                        Text(
                            text = if (hasAlerts) {
                                "${metrics.lowStockCount} low • ${metrics.outOfStockCount} out of stock"
                            } else {
                                stringResource(R.string.dashboard_low_stock_all_healthy)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.8f),
                        )
                    }
                }

                Surface(
                    color = if (hasAlerts) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = alertCount.toString(),
                        style = MonoAmountStyle,
                        color = if (hasAlerts) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("low_stock_alerts_count"),
                    )
                }
            }

            if (hasAlerts) {
                HorizontalDivider(color = MaterialTheme.colorScheme.error.copy(alpha = 0.2f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    metrics.lowStockItems.take(3).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${IndianGstCalculator.formatQty(item.currentStock)} ${item.unit}",
                                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                color = contentColor,
                            )
                        }
                    }
                }
            } else if (metrics.totalSkuCount == 0) {
                Text(
                    text = stringResource(R.string.dashboard_low_stock_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CompactQuickActionChip(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InventoryCountTile(
    count: String,
    label: String,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = count,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                ),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StockHealthProgressBar(
    inStock: Int,
    lowStock: Int,
    outOfStock: Int,
) {
    val total = (inStock + lowStock + outOfStock).coerceAtLeast(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (inStock > 0) {
            Box(
                modifier = Modifier
                    .weight(inStock.toFloat() / total)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.tertiary),
            )
        }
        if (lowStock > 0) {
            Box(
                modifier = Modifier
                    .weight(lowStock.toFloat() / total)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.secondary),
            )
        }
        if (outOfStock > 0) {
            Box(
                modifier = Modifier
                    .weight(outOfStock.toFloat() / total)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.error),
            )
        }
    }
}

@Composable
fun InvoiceSummaryCard(
    invoice: Invoice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSale = invoice.billType == BillType.SALE.name
    val isPaid = invoice.paymentStatus == PaymentStatus.PAID.name

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("invoice_card_${invoice.invoiceNumber}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusChip(
                            text = if (isSale) "SALE" else "PURCHASE",
                            container = if (isSale) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                            content = if (isSale) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            text = "#${invoice.invoiceNumber}",
                            style = MonoCodeStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "• ${invoice.invoiceDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = invoice.buyerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = IndianGstCalculator.formatIndianCurrency(invoice.grandTotal),
                        style = MonoAmountStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusChip(
                        text = invoice.paymentStatus,
                        container = if (isPaid) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        content = if (isPaid) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val itemSummary = invoice.items.firstOrNull()?.let { first ->
                    val extra = if (invoice.items.size > 1) " +${invoice.items.size - 1}" else ""
                    "${first.description} (${IndianGstCalculator.formatQty(invoice.totalQty)} ${first.unit})$extra"
                } ?: "${invoice.items.size} items"
                Text(
                    text = itemSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (invoice.vehicleNumber.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalShipping,
                            contentDescription = "Vehicle number",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = invoice.vehicleNumber,
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatusChip(
    text: String,
    container: Color,
    content: Color,
) {
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}
