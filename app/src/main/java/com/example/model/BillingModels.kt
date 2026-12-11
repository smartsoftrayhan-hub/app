package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

enum class PaymentStatus(val label: String) {
    PAID("Paid"),
    PARTIAL("Partial"),
    DUE("Due");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DUE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class InvoiceLineItem(
    val productName: String = "",
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0,
    val lineTotal: Double = 0.0
)

@Keep
@IgnoreExtraProperties
data class Invoice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val items: List<InvoiceLineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val costingCharge: Double = 0.0,
    val totalAmount: Double = 0.0,
    val advanceAmount: Double = 0.0,
    val dueAmount: Double = 0.0,
    val changeAmount: Double = 0.0,
    val paymentStatus: String = PaymentStatus.DUE.name,
    val notes: String = "",
    val printedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProductItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val unitPrice: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShopSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val shopName: String = "My Shop",
    val shopPhone: String = "",
    val shopAddress: String = "",
    val receiptFooter: String = "Thank you for your business!",
    val defaultPrinterName: String = "",
    val defaultPrinterAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DraftLineItem(
    val localId: String = UUID.randomUUID().toString(),
    val productName: String,
    val quantity: Int,
    val unitPrice: Double
) {
    val lineTotal: Double
        get() = quantity * unitPrice
}

data class BillingSummary(
    val subtotal: Double,
    val costingCharge: Double,
    val totalAmount: Double,
    val advanceAmount: Double,
    val dueAmount: Double,
    val changeAmount: Double,
    val paymentStatus: PaymentStatus
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
