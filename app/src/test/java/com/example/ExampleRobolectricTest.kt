package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.model.BillType
import com.example.model.BusinessProfile
import com.example.model.InventoryItem
import com.example.model.Invoice
import com.example.model.PaymentStatus
import com.example.model.UiState
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.KhataBillTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("KhataBill", appName)
    }

    @Test
    fun `dashboard renders summary cards and add invoice fab`() {
        val sampleProfile = BusinessProfile(
            companyName = "SHREE BALAJI TRANSPORT COMPANY",
            gstin = "08CEIPG4831F1ZM",
            state = "Rajasthan",
        )
        val sampleInvoices = listOf(
            Invoice(
                id = "inv1",
                invoiceNumber = "1534",
                invoiceDate = "01/10/2026",
                billType = BillType.SALE.name,
                paymentStatus = PaymentStatus.UNPAID.name,
                buyerName = "Rajeev Prakash Singh",
                grandTotal = 33722.0,
                totalTax = 1605.82,
            ),
        )
        val sampleInventory = listOf(
            InventoryItem(
                id = "item1",
                name = "20mm Grit",
                unit = "TON",
                currentStock = 5.0,
                minStockAlert = 10.0,
                saleRate = 730.0,
            ),
            InventoryItem(
                id = "item2",
                name = "10mm Grit",
                unit = "TON",
                currentStock = 40.0,
                minStockAlert = 10.0,
                saleRate = 680.0,
            ),
        )

        composeTestRule.setContent {
            KhataBillTheme {
                DashboardScreen(
                    profileState = UiState.Success(sampleProfile),
                    invoicesState = UiState.Success(sampleInvoices),
                    inventoryState = UiState.Success(sampleInventory),
                    onNewSaleBill = {},
                    onNewPurchaseBill = {},
                    onOpenBulkUpload = {},
                    onOpenInventory = {},
                    onOpenProfile = {},
                    onOpenInvoice = {},
                    onOpenAllBills = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_scaffold").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_total_sales").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_inventory_count").assertIsDisplayed()
        composeTestRule.onNodeWithTag("card_low_stock_alerts").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fab_new_invoice").assertIsDisplayed()
        composeTestRule.onNodeWithText("Total Sales").assertIsDisplayed()
        composeTestRule.onNodeWithText("Inventory Count").assertIsDisplayed()
        composeTestRule.onNodeWithText("Low Stock Alerts").assertIsDisplayed()
    }
}
