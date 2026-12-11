package com.example

import com.example.model.BillingCalculator
import com.example.model.DraftLineItem
import com.example.model.Invoice
import com.example.model.InvoiceLineItem
import com.example.model.PaymentStatus
import com.example.model.ShopSettings
import com.example.printer.EscPosReceiptFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillingCalculatorTest {

    @Test
    fun calculate_withCostingAndPartialAdvance_computesDueCorrectly() {
        val items = listOf(
            DraftLineItem(productName = "Cotton Shirt", quantity = 2, unitPrice = 450.0),
            DraftLineItem(productName = "Packaging Box", quantity = 1, unitPrice = 50.0)
        )
        val summary = BillingCalculator.calculate(
            items = items,
            costingCharge = 100.0,
            advanceAmount = 600.0
        )

        assertEquals(950.0, summary.subtotal, 0.001)
        assertEquals(100.0, summary.costingCharge, 0.001)
        assertEquals(1050.0, summary.totalAmount, 0.001)
        assertEquals(600.0, summary.advanceAmount, 0.001)
        assertEquals(450.0, summary.dueAmount, 0.001)
        assertEquals(0.0, summary.changeAmount, 0.001)
        assertEquals(PaymentStatus.PARTIAL, summary.paymentStatus)
    }

    @Test
    fun calculate_withOverpaymentAdvance_computesChangeReturnAndPaidStatus() {
        val items = listOf(
            DraftLineItem(productName = "Rice 5kg", quantity = 1, unitPrice = 380.0)
        )
        val summary = BillingCalculator.calculate(
            items = items,
            costingCharge = 20.0,
            advanceAmount = 500.0
        )

        assertEquals(400.0, summary.totalAmount, 0.001)
        assertEquals(0.0, summary.dueAmount, 0.001)
        assertEquals(100.0, summary.changeAmount, 0.001)
        assertEquals(PaymentStatus.PAID, summary.paymentStatus)
    }

    @Test
    fun calculate_withZeroAdvance_marksDue() {
        val items = listOf(
            DraftLineItem(productName = "Service", quantity = 1, unitPrice = 250.0)
        )
        val summary = BillingCalculator.calculate(
            items = items,
            costingCharge = 50.0,
            advanceAmount = 0.0
        )

        assertEquals(300.0, summary.totalAmount, 0.001)
        assertEquals(300.0, summary.dueAmount, 0.001)
        assertEquals(PaymentStatus.DUE, summary.paymentStatus)
    }

    @Test
    fun thermalPreview_staysWithin32ColumnsAndIncludesRequiredFields() {
        val invoice = Invoice(
            invoiceNumber = "INV-261211-120000",
            customerName = "Karim Enterprise",
            customerPhone = "01711223344",
            items = listOf(
                InvoiceLineItem("Super Premium Cotton Shirt XL", 2.0, 450.0, 900.0)
            ),
            subtotal = 900.0,
            costingCharge = 60.0,
            totalAmount = 960.0,
            advanceAmount = 500.0,
            dueAmount = 460.0,
            changeAmount = 0.0,
            paymentStatus = PaymentStatus.PARTIAL.name,
            notes = "Urgent"
        )
        val shop = ShopSettings(
            shopName = "Dhaka Mart",
            shopPhone = "01800000000",
            shopAddress = "Motijheel, Dhaka"
        )

        val preview = EscPosReceiptFormatter.formatThermalPreviewText(invoice, shop)
        val lines = preview.lines()
        assertTrue(lines.all { it.length <= EscPosReceiptFormatter.LINE_WIDTH })
        assertTrue(preview.contains("Karim Enterprise"))
        assertTrue(preview.contains("01711223344"))
        assertTrue(preview.contains("Costing Charge:"))
        assertTrue(preview.contains("TOTAL BILL:"))
        assertTrue(preview.contains("Advance Paid:"))
        assertTrue(preview.contains("DUE BALANCE:"))

        val escPosBytes = EscPosReceiptFormatter.buildEscPosBytes(invoice, shop)
        assertTrue(escPosBytes.isNotEmpty())
        assertEquals(0x1B.toByte(), escPosBytes[0])
        assertEquals(0x40.toByte(), escPosBytes[1])
    }
}
