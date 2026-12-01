package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class BillType {
    SALE,
    PURCHASE;

    companion object {
        fun fromRaw(raw: String?): BillType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SALE
    }
}

enum class PaymentStatus {
    PAID,
    UNPAID,
    PARTIAL;

    companion object {
        fun fromRaw(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNPAID
    }
}

enum class InvoiceSource {
    MANUAL,
    BULK_CSV,
    BULK_AI;

    companion object {
        fun fromRaw(raw: String?): InvoiceSource =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

enum class TaxType {
    IGST,
    CGST_SGST,
    EXEMPT;

    companion object {
        fun fromRaw(raw: String?): TaxType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: IGST
    }
}

enum class PartyType {
    BUYER,
    SUPPLIER,
    BOTH;

    companion object {
        fun fromRaw(raw: String?): PartyType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: BUYER
    }
}

enum class StockMovementType {
    SALE_OUT,
    PURCHASE_IN,
    BULK_IMPORT,
    ADJUST_IN,
    ADJUST_OUT,
    REVERSAL;

    companion object {
        fun fromRaw(raw: String?): StockMovementType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ADJUST_IN
    }
}

enum class InvoiceTemplate(
    val displayName: String,
    val tagline: String,
    val badge: String,
) {
    CLASSIC_GST(
        displayName = "Classic GST",
        tagline = "Traditional full-bordered Tax Invoice grid (Tally/Vyapar style)",
        badge = "Classic",
    ),
    SIMPLE(
        displayName = "Simple",
        tagline = "Clean minimal layout with crisp dividers & ink-saving design",
        badge = "Minimal",
    ),
    PROFESSIONAL(
        displayName = "Professional",
        tagline = "Executive Navy header banner with structured corporate tables",
        badge = "Corporate",
    ),
    MODERN(
        displayName = "Modern",
        tagline = "Contemporary emerald & amber cards with bold total callouts",
        badge = "Stylish",
    );

    companion object {
        fun fromRaw(raw: String?): InvoiceTemplate =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CLASSIC_GST
    }
}

@Keep
@IgnoreExtraProperties
data class BusinessProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val companyName: String = "",
    val address: String = "",
    val city: String = "",
    val state: String = "Rajasthan",
    val email: String = "",
    val gstin: String = "",
    val mobile: String = "",
    val bankName: String = "",
    val accountNo: String = "",
    val ifscCode: String = "",
    val panNo: String = "",
    val declaration: String = DEFAULT_DECLARATION,
    val signatoryName: String = "Authorised Signatory",
    val invoicePrefix: String = "",
    val nextInvoiceNumber: Long = 1001L,
    val logoBase64: String = "",
    val signatureBase64: String = "",
    val invoiceTemplate: String = InvoiceTemplate.CLASSIC_GST.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    companion object {
        const val DEFAULT_DECLARATION =
            "We declare that this invoice shows the actual price of the goods described and that all particulars are true and correct."
    }
}

@Keep
@IgnoreExtraProperties
data class Party(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val partyType: String = PartyType.BUYER.name,
    val address: String = "",
    val cityPin: String = "",
    val state: String = "",
    val gstin: String = "",
    val mobile: String = "",
    val email: String = "",
    val consigneeName: String = "",
    val consigneeAddress: String = "",
    val consigneeState: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InventoryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val hsnSac: String = "",
    val unit: String = "TON",
    val currentStock: Double = 0.0,
    val minStockAlert: Double = 10.0,
    val saleRate: Double = 0.0,
    val purchaseRate: Double = 0.0,
    val gstRate: Double = 5.0,
    val category: String = "",
    val description: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InvoiceLineItem(
    val inventoryItemId: String = "",
    val description: String = "",
    val hsnSac: String = "",
    val quantity: Double = 0.0,
    val rate: Double = 0.0,
    val unit: String = "TON",
    val gstRate: Double = 5.0,
    val taxableAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val lineTotal: Double = 0.0,
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "inventoryItemId" to inventoryItemId.take(128),
        "description" to description.take(150),
        "hsnSac" to hsnSac.take(20),
        "quantity" to quantity,
        "rate" to rate,
        "unit" to unit.take(20),
        "gstRate" to gstRate,
        "taxableAmount" to taxableAmount,
        "taxAmount" to taxAmount,
        "lineTotal" to lineTotal,
    )

    companion object {
        fun fromMap(map: Map<*, *>): InvoiceLineItem = InvoiceLineItem(
            inventoryItemId = map["inventoryItemId"] as? String ?: "",
            description = map["description"] as? String ?: "",
            hsnSac = map["hsnSac"] as? String ?: "",
            quantity = (map["quantity"] as? Number)?.toDouble() ?: 0.0,
            rate = (map["rate"] as? Number)?.toDouble() ?: 0.0,
            unit = map["unit"] as? String ?: "PCS",
            gstRate = (map["gstRate"] as? Number)?.toDouble() ?: 0.0,
            taxableAmount = (map["taxableAmount"] as? Number)?.toDouble() ?: 0.0,
            taxAmount = (map["taxAmount"] as? Number)?.toDouble() ?: 0.0,
            lineTotal = (map["lineTotal"] as? Number)?.toDouble() ?: 0.0,
        )
    }
}

@Keep
@IgnoreExtraProperties
data class Invoice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val invoiceDate: String = "",
    val billType: String = BillType.SALE.name,
    val paymentStatus: String = PaymentStatus.UNPAID.name,
    val paymentMode: String = "",
    val source: String = InvoiceSource.MANUAL.name,
    val ewayBillNumber: String = "",
    val deliveryNote: String = "",
    val vehicleNumber: String = "",
    val buyerName: String = "",
    val buyerAddress: String = "",
    val buyerCityPin: String = "",
    val buyerGstin: String = "",
    val buyerState: String = "",
    val buyerMobile: String = "",
    val consigneeName: String = "",
    val consigneeAddress: String = "",
    val consigneeState: String = "",
    val buyerOrderNo: String = "",
    val buyerOrderDate: String = "",
    val dispatchDocNo: String = "",
    val deliveryNoteDate: String = "",
    val dispatchedThrough: String = "",
    val destination: String = "",
    val termsOfDelivery: String = "",
    val taxType: String = TaxType.IGST.name,
    val items: List<InvoiceLineItem> = emptyList(),
    val totalQty: Double = 0.0,
    val taxableValue: Double = 0.0,
    val igstAmount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val totalTax: Double = 0.0,
    val roundOff: Double = 0.0,
    val grandTotal: Double = 0.0,
    val amountInWords: String = "",
    val stockUpdated: Boolean = false,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val hsnSac: String = "",
    val unit: String = "TON",
    val movementType: String = StockMovementType.SALE_OUT.name,
    val quantityDelta: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val referenceInvoiceId: String = "",
    val referenceInvoiceNo: String = "",
    val partyName: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class HsnTaxSummary(
    val hsnSac: String,
    val taxableValue: Double,
    val gstRate: Double,
    val taxType: TaxType,
    val igstAmount: Double,
    val cgstAmount: Double,
    val sgstAmount: Double,
    val totalTax: Double,
)

data class BulkBillDraft(
    val localId: String,
    val fileName: String,
    val sourceFormat: String,
    val invoice: Invoice,
    val selected: Boolean = true,
)
