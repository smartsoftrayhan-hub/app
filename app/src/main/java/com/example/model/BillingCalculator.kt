package com.example.model

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

object BillingCalculator {

    private val wholeFormatter = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    private val decimalFormatter = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    fun calculate(
        items: List<DraftLineItem>,
        costingCharge: Double,
        advanceAmount: Double
    ): BillingSummary {
        val safeCosting = max(0.0, costingCharge)
        val safeAdvance = max(0.0, advanceAmount)
        val subtotal = items.sumOf { max(0.0, it.quantity * it.unitPrice) }
        val total = subtotal + safeCosting
        val due = max(0.0, total - safeAdvance)
        val change = max(0.0, safeAdvance - total)

        val status = when {
            total <= 0.001 && safeAdvance <= 0.001 -> PaymentStatus.PAID
            due <= 0.009 -> PaymentStatus.PAID
            safeAdvance > 0.009 -> PaymentStatus.PARTIAL
            else -> PaymentStatus.DUE
        }

        return BillingSummary(
            subtotal = roundMoney(subtotal),
            costingCharge = roundMoney(safeCosting),
            totalAmount = roundMoney(total),
            advanceAmount = roundMoney(safeAdvance),
            dueAmount = roundMoney(due),
            changeAmount = roundMoney(change),
            paymentStatus = status
        )
    }

    fun calculateFromAmounts(
        subtotal: Double,
        costingCharge: Double,
        advanceAmount: Double
    ): BillingSummary {
        val safeSubtotal = max(0.0, subtotal)
        val safeCosting = max(0.0, costingCharge)
        val safeAdvance = max(0.0, advanceAmount)
        val total = safeSubtotal + safeCosting
        val due = max(0.0, total - safeAdvance)
        val change = max(0.0, safeAdvance - total)
        val status = when {
            due <= 0.009 -> PaymentStatus.PAID
            safeAdvance > 0.009 -> PaymentStatus.PARTIAL
            else -> PaymentStatus.DUE
        }
        return BillingSummary(
            subtotal = roundMoney(safeSubtotal),
            costingCharge = roundMoney(safeCosting),
            totalAmount = roundMoney(total),
            advanceAmount = roundMoney(safeAdvance),
            dueAmount = roundMoney(due),
            changeAmount = roundMoney(change),
            paymentStatus = status
        )
    }

    fun roundMoney(value: Double): Double {
        return (value * 100.0).roundToLong() / 100.0
    }

    fun formatTaka(amount: Double): String {
        val rounded = roundMoney(amount)
        return if (rounded % 1.0 == 0.0) {
            "৳${wholeFormatter.format(rounded)}"
        } else {
            "৳${decimalFormatter.format(rounded)}"
        }
    }

    fun formatReceiptAmount(amount: Double): String {
        val rounded = roundMoney(amount)
        return String.format(Locale.US, "%.2f", rounded)
    }

    fun formatCompactNumber(amount: Double): String {
        val rounded = roundMoney(amount)
        return if (rounded % 1.0 == 0.0) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    fun generateInvoiceNumber(now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyMMdd-HHmmss", Locale.US).format(now)
        return "INV-$stamp"
    }
}
