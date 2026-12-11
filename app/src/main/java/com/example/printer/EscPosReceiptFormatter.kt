package com.example.printer

import com.example.model.BillingCalculator
import com.example.model.Invoice
import com.example.model.PaymentStatus
import com.example.model.ShopSettings
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats 58mm (32-column Font A) ESC/POS thermal receipt payloads tailored for the
 * BM58E Portable Bluetooth Thermal POS Printer, plus clean HTML & plain-text exports.
 */
object EscPosReceiptFormatter {

    const val LINE_WIDTH = 32

    private val ESC_INIT = byteArrayOf(0x1B, 0x40)
    private val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    private val BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    private val BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    private val SIZE_NORMAL = byteArrayOf(0x1D, 0x21, 0x00)
    private val SIZE_DOUBLE = byteArrayOf(0x1D, 0x21, 0x11)
    private val SIZE_TALL = byteArrayOf(0x1D, 0x21, 0x01)
    private val FEED_4_LINES = byteArrayOf(0x1B, 0x64, 0x04)

    fun buildEscPosBytes(invoice: Invoice, shop: ShopSettings): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeBytes(bytes: ByteArray) = out.write(bytes)
        fun writeLine(text: String = "") {
            val ascii = toPrinterAscii(text)
            out.write(ascii.toByteArray(Charsets.US_ASCII))
            out.write('\n'.code)
        }

        val shopTitle = shop.shopName.ifBlank { "BillPrint POS" }
        val dateText = formatDateTime(invoice.createdAt?.toDate() ?: Date())

        writeBytes(ESC_INIT)

        // Shop Header
        writeBytes(ALIGN_CENTER)
        writeBytes(BOLD_ON)
        writeBytes(SIZE_DOUBLE)
        wrapText(shopTitle, 16).forEach { writeLine(it) }
        writeBytes(SIZE_NORMAL)
        writeBytes(BOLD_OFF)

        if (shop.shopPhone.isNotBlank()) {
            writeLine("Tel: ${shop.shopPhone}")
        }
        if (shop.shopAddress.isNotBlank()) {
            wrapText(shop.shopAddress, LINE_WIDTH).forEach { writeLine(it) }
        }
        writeBytes(BOLD_ON)
        writeLine("--- SALES INVOICE ---")
        writeBytes(BOLD_OFF)

        writeBytes(ALIGN_LEFT)
        writeLine("=".repeat(LINE_WIDTH))

        // Invoice & Customer Info
        writeLine("Inv : ${invoice.invoiceNumber}")
        writeLine("Date: $dateText")
        writeLine("Cust: ${invoice.customerName}")
        if (invoice.customerPhone.isNotBlank()) {
            writeLine("Mob : ${invoice.customerPhone}")
        }
        writeLine("-".repeat(LINE_WIDTH))

        // Column header
        writeBytes(BOLD_ON)
        writeLine(leftRight("Item (Qty x Rate)", "Amount"))
        writeBytes(BOLD_OFF)
        writeLine("-".repeat(LINE_WIDTH))

        // Line items (numbered 58mm clean two-line wrap so item names never collide with price)
        invoice.items.forEachIndexed { index, item ->
            val numberedName = "${index + 1}. ${item.productName}"
            wrapText(numberedName, LINE_WIDTH).forEach { writeLine(it) }
            val qtyStr = BillingCalculator.formatCompactNumber(item.quantity)
            val rateStr = BillingCalculator.formatReceiptAmount(item.unitPrice)
            val totalStr = BillingCalculator.formatReceiptAmount(item.lineTotal)
            writeLine(leftRight("   $qtyStr x Tk $rateStr", "Tk $totalStr"))
        }

        writeLine("-".repeat(LINE_WIDTH))

        // Totals Breakdown
        writeLine(leftRight("Subtotal:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.subtotal)}"))
        if (invoice.costingCharge > 0.0) {
            writeLine(leftRight("Costing Charge:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.costingCharge)}"))
        }
        writeLine("=".repeat(LINE_WIDTH))

        writeBytes(BOLD_ON)
        writeBytes(SIZE_TALL)
        writeLine(leftRight("TOTAL BILL:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.totalAmount)}"))
        writeBytes(SIZE_NORMAL)
        writeBytes(BOLD_OFF)

        writeLine(leftRight("Advance Paid:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.advanceAmount)}"))
        writeLine("-".repeat(LINE_WIDTH))

        writeBytes(BOLD_ON)
        if (invoice.changeAmount > 0.009) {
            writeLine(leftRight("CHANGE RETURN:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.changeAmount)}"))
        } else {
            writeLine(leftRight("DUE BALANCE:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.dueAmount)}"))
        }
        writeBytes(BOLD_OFF)

        val status = PaymentStatus.fromRaw(invoice.paymentStatus)
        writeLine(leftRight("Status:", "[${status.label.uppercase(Locale.US)}]"))

        if (invoice.notes.isNotBlank()) {
            writeLine("-".repeat(LINE_WIDTH))
            wrapText("Note: ${invoice.notes}", LINE_WIDTH).forEach { writeLine(it) }
        }

        writeLine("=".repeat(LINE_WIDTH))
        writeBytes(ALIGN_CENTER)
        val footer = shop.receiptFooter.ifBlank { "Thank you for your business!" }
        wrapText(footer, LINE_WIDTH).forEach { writeLine(it) }
        writeLine("** Have a nice day! **")

        writeBytes(FEED_4_LINES)
        return out.toByteArray()
    }

    fun buildTestPrintBytes(shop: ShopSettings, printerName: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeLine(text: String = "") {
            out.write(toPrinterAscii(text).toByteArray(Charsets.US_ASCII))
            out.write('\n'.code)
        }
        out.write(ESC_INIT)
        out.write(ALIGN_CENTER)
        out.write(BOLD_ON)
        out.write(SIZE_DOUBLE)
        writeLine("BM58E TEST OK")
        out.write(SIZE_NORMAL)
        out.write(BOLD_OFF)
        writeLine(shop.shopName.ifBlank { "BillPrint POS" })
        out.write(ALIGN_LEFT)
        writeLine("=".repeat(LINE_WIDTH))
        writeLine("Printer: ${printerName.ifBlank { "BM58E" }}")
        writeLine("Paper  : 58mm (32 Columns)")
        writeLine("Time   : ${formatDateTime(Date())}")
        writeLine("-".repeat(LINE_WIDTH))
        writeLine("12345678901234567890123456789012")
        writeLine("=".repeat(LINE_WIDTH))
        out.write(ALIGN_CENTER)
        writeLine("Connection Verified!")
        out.write(FEED_4_LINES)
        return out.toByteArray()
    }

    fun formatThermalPreviewText(invoice: Invoice, shop: ShopSettings): String {
        val sb = StringBuilder()
        val shopTitle = shop.shopName.ifBlank { "BillPrint POS" }
        val dateText = formatDateTime(invoice.createdAt?.toDate() ?: Date())

        wrapText(shopTitle.uppercase(Locale.US), LINE_WIDTH).forEach {
            sb.appendLine(centerText(it, LINE_WIDTH))
        }
        if (shop.shopPhone.isNotBlank()) {
            sb.appendLine(centerText("Tel: ${shop.shopPhone}", LINE_WIDTH))
        }
        if (shop.shopAddress.isNotBlank()) {
            wrapText(shop.shopAddress, LINE_WIDTH).forEach {
                sb.appendLine(centerText(it, LINE_WIDTH))
            }
        }
        sb.appendLine(centerText("--- SALES INVOICE ---", LINE_WIDTH))
        sb.appendLine("=".repeat(LINE_WIDTH))
        sb.appendLine("Inv : ${invoice.invoiceNumber}")
        sb.appendLine("Date: $dateText")
        sb.appendLine("Cust: ${invoice.customerName}")
        if (invoice.customerPhone.isNotBlank()) {
            sb.appendLine("Mob : ${invoice.customerPhone}")
        }
        sb.appendLine("-".repeat(LINE_WIDTH))
        sb.appendLine(leftRight("Item (Qty x Rate)", "Amount"))
        sb.appendLine("-".repeat(LINE_WIDTH))
        invoice.items.forEachIndexed { index, item ->
            wrapText("${index + 1}. ${item.productName}", LINE_WIDTH).forEach { sb.appendLine(it) }
            val qtyStr = BillingCalculator.formatCompactNumber(item.quantity)
            val rateStr = BillingCalculator.formatReceiptAmount(item.unitPrice)
            val totalStr = BillingCalculator.formatReceiptAmount(item.lineTotal)
            sb.appendLine(leftRight("   $qtyStr x Tk $rateStr", "Tk $totalStr"))
        }
        sb.appendLine("-".repeat(LINE_WIDTH))
        sb.appendLine(leftRight("Subtotal:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.subtotal)}"))
        if (invoice.costingCharge > 0.0) {
            sb.appendLine(leftRight("Costing Charge:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.costingCharge)}"))
        }
        sb.appendLine("=".repeat(LINE_WIDTH))
        sb.appendLine(leftRight("TOTAL BILL:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.totalAmount)}"))
        sb.appendLine(leftRight("Advance Paid:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.advanceAmount)}"))
        sb.appendLine("-".repeat(LINE_WIDTH))
        if (invoice.changeAmount > 0.009) {
            sb.appendLine(leftRight("CHANGE RETURN:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.changeAmount)}"))
        } else {
            sb.appendLine(leftRight("DUE BALANCE:", "Tk ${BillingCalculator.formatReceiptAmount(invoice.dueAmount)}"))
        }
        val status = PaymentStatus.fromRaw(invoice.paymentStatus)
        sb.appendLine(leftRight("Status:", "[${status.label.uppercase(Locale.US)}]"))
        if (invoice.notes.isNotBlank()) {
            sb.appendLine("-".repeat(LINE_WIDTH))
            wrapText("Note: ${invoice.notes}", LINE_WIDTH).forEach { sb.appendLine(it) }
        }
        sb.appendLine("=".repeat(LINE_WIDTH))
        val footer = shop.receiptFooter.ifBlank { "Thank you for your business!" }
        wrapText(footer, LINE_WIDTH).forEach { sb.appendLine(centerText(it, LINE_WIDTH)) }
        return sb.toString().trimEnd()
    }

    fun buildShareText(invoice: Invoice, shop: ShopSettings): String {
        val sb = StringBuilder()
        sb.appendLine("*${shop.shopName.ifBlank { "BillPrint POS" }}*")
        if (shop.shopPhone.isNotBlank()) sb.appendLine("Tel: ${shop.shopPhone}")
        sb.appendLine("Invoice: ${invoice.invoiceNumber}")
        sb.appendLine("Customer: ${invoice.customerName}")
        if (invoice.customerPhone.isNotBlank()) sb.appendLine("Phone: ${invoice.customerPhone}")
        sb.appendLine("------------------")
        invoice.items.forEach { item ->
            val qtyStr = BillingCalculator.formatCompactNumber(item.quantity)
            sb.appendLine("${item.productName} ($qtyStr x ${BillingCalculator.formatTaka(item.unitPrice)}) = ${BillingCalculator.formatTaka(item.lineTotal)}")
        }
        sb.appendLine("------------------")
        sb.appendLine("Subtotal: ${BillingCalculator.formatTaka(invoice.subtotal)}")
        if (invoice.costingCharge > 0.0) {
            sb.appendLine("Costing Charge: ${BillingCalculator.formatTaka(invoice.costingCharge)}")
        }
        sb.appendLine("Total Bill: ${BillingCalculator.formatTaka(invoice.totalAmount)}")
        sb.appendLine("Advance Paid: ${BillingCalculator.formatTaka(invoice.advanceAmount)}")
        if (invoice.changeAmount > 0.009) {
            sb.appendLine("Change Return: ${BillingCalculator.formatTaka(invoice.changeAmount)}")
        } else {
            sb.appendLine("Due Balance: ${BillingCalculator.formatTaka(invoice.dueAmount)}")
        }
        sb.appendLine("Status: ${PaymentStatus.fromRaw(invoice.paymentStatus).label}")
        if (invoice.notes.isNotBlank()) sb.appendLine("Note: ${invoice.notes}")
        return sb.toString().trimEnd()
    }

    fun buildPrintableHtml(invoice: Invoice, shop: ShopSettings): String {
        val dateText = formatDateTime(invoice.createdAt?.toDate() ?: Date())
        val status = PaymentStatus.fromRaw(invoice.paymentStatus)
        val statusClass = when (status) {
            PaymentStatus.PAID -> "status-paid"
            PaymentStatus.PARTIAL -> "status-partial"
            PaymentStatus.DUE -> "status-due"
        }

        val itemsHtml = invoice.items.mapIndexed { idx, item ->
            val qty = BillingCalculator.formatCompactNumber(item.quantity)
            val rate = BillingCalculator.formatTaka(item.unitPrice)
            val total = BillingCalculator.formatTaka(item.lineTotal)
            """
            <tr>
              <td class="num center">${idx + 1}</td>
              <td><div class="item-name">${escapeHtml(item.productName)}</div></td>
              <td class="center mono">$qty</td>
              <td class="right mono">$rate</td>
              <td class="right mono bold">$total</td>
            </tr>
            """.trimIndent()
        }.joinToString("\n")

        val balanceRow = if (invoice.changeAmount > 0.009) {
            """<tr class="balance-row"><td>Change Return</td><td class="right mono">${BillingCalculator.formatTaka(invoice.changeAmount)}</td></tr>"""
        } else {
            """<tr class="balance-row"><td>Due Balance</td><td class="right mono">${BillingCalculator.formatTaka(invoice.dueAmount)}</td></tr>"""
        }

        val costingRow = if (invoice.costingCharge > 0.0) {
            """<tr><td>Costing Charge</td><td class="right mono">${BillingCalculator.formatTaka(invoice.costingCharge)}</td></tr>"""
        } else ""

        val noteBlock = if (invoice.notes.isNotBlank()) {
            """
            <div class="notes-box">
              <div class="notes-label">Remarks / Notes</div>
              <div>${escapeHtml(invoice.notes)}</div>
            </div>
            """.trimIndent()
        } else ""

        val companyName = escapeHtml(shop.shopName.ifBlank { "BillPrint POS" })
        val companyPhone = if (shop.shopPhone.isNotBlank()) "<div>Phone: ${escapeHtml(shop.shopPhone)}</div>" else ""
        val companyAddress = if (shop.shopAddress.isNotBlank()) "<div>${escapeHtml(shop.shopAddress)}</div>" else ""
        val customerPhone = if (invoice.customerPhone.isNotBlank()) "<div>Phone: ${escapeHtml(invoice.customerPhone)}</div>" else ""

        return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <style>
            @page { margin: 10mm; }
            * { box-sizing: border-box; }
            body {
              font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;
              color: #0F172A;
              margin: 0;
              padding: 0;
              background: #FFFFFF;
              font-size: 13px;
              line-height: 1.45;
            }
            .invoice-wrap {
              width: 100%;
              max-width: 175mm;
              margin: 0 auto;
              border: 1.5px solid #CBD5E1;
              border-radius: 10px;
              overflow: hidden;
            }
            .top-banner {
              background: #064E3B;
              color: #FFFFFF;
              padding: 18px 20px;
              display: flex;
              justify-content: space-between;
              align-items: flex-start;
              gap: 16px;
            }
            .company-title {
              font-size: 22px;
              font-weight: 800;
              letter-spacing: 0.4px;
              text-transform: uppercase;
              margin: 0 0 4px 0;
            }
            .company-meta {
              font-size: 12px;
              color: #D1FAE5;
              line-height: 1.4;
            }
            .invoice-badge-box {
              text-align: right;
              flex-shrink: 0;
            }
            .invoice-tag {
              display: inline-block;
              background: #10B981;
              color: #022C22;
              font-weight: 800;
              font-size: 12px;
              letter-spacing: 1.2px;
              padding: 4px 10px;
              border-radius: 6px;
              margin-bottom: 6px;
            }
            .inv-meta {
              font-size: 12px;
              color: #ECFDF5;
            }
            .inv-meta strong {
              color: #FFFFFF;
            }
            .body-pad {
              padding: 16px 20px 20px 20px;
            }
            .bill-to-card {
              background: #F8FAFC;
              border: 1px solid #E2E8F0;
              border-radius: 8px;
              padding: 12px 14px;
              margin-bottom: 16px;
              display: flex;
              justify-content: space-between;
              align-items: center;
              gap: 12px;
            }
            .bill-to-label {
              font-size: 10px;
              font-weight: 700;
              text-transform: uppercase;
              letter-spacing: 0.9px;
              color: #64748B;
              margin-bottom: 2px;
            }
            .customer-name {
              font-size: 15px;
              font-weight: 700;
              color: #0F172A;
            }
            .customer-phone {
              font-size: 12px;
              color: #475569;
              margin-top: 2px;
            }
            .status-pill {
              display: inline-block;
              padding: 5px 12px;
              border-radius: 999px;
              font-size: 11px;
              font-weight: 800;
              letter-spacing: 0.8px;
              text-transform: uppercase;
            }
            .status-paid { background: #DCFCE7; color: #166534; border: 1px solid #86EFAC; }
            .status-partial { background: #FEF3C7; color: #92400E; border: 1px solid #FCD34D; }
            .status-due { background: #FEE2E2; color: #991B1B; border: 1px solid #FCA5A5; }
            table.items-table {
              width: 100%;
              border-collapse: collapse;
              margin-bottom: 16px;
            }
            table.items-table th {
              background: #ECFDF5;
              color: #064E3B;
              font-size: 11px;
              font-weight: 700;
              text-transform: uppercase;
              letter-spacing: 0.6px;
              padding: 9px 10px;
              border-top: 1.5px solid #065F46;
              border-bottom: 1.5px solid #065F46;
              text-align: left;
            }
            table.items-table td {
              padding: 9px 10px;
              border-bottom: 1px solid #E2E8F0;
              vertical-align: middle;
            }
            table.items-table tr:nth-child(even) td {
              background: #FAFAFA;
            }
            .item-name { font-weight: 600; color: #0F172A; }
            .num { width: 32px; color: #64748B; font-size: 12px; }
            .center { text-align: center !important; }
            .right { text-align: right !important; white-space: nowrap; }
            .bold { font-weight: 700; }
            .mono { font-variant-numeric: tabular-nums; }
            .summary-wrap {
              display: flex;
              justify-content: flex-end;
              margin-top: 6px;
            }
            table.summary-table {
              width: 100%;
              max-width: 280px;
              border-collapse: collapse;
              background: #F8FAFC;
              border: 1px solid #E2E8F0;
              border-radius: 8px;
              overflow: hidden;
            }
            table.summary-table td {
              padding: 7px 12px;
              font-size: 13px;
              border-bottom: 1px solid #E2E8F0;
            }
            table.summary-table tr.total-row td {
              background: #064E3B;
              color: #FFFFFF;
              font-size: 15px;
              font-weight: 800;
              padding: 10px 12px;
              border-bottom: none;
            }
            table.summary-table tr.balance-row td {
              font-size: 14px;
              font-weight: 800;
              color: #0F172A;
              background: #F1F5F9;
              border-bottom: none;
            }
            .notes-box {
              margin-top: 14px;
              padding: 10px 12px;
              background: #FFFBEB;
              border: 1px solid #FDE68A;
              border-radius: 6px;
              font-size: 12px;
              color: #78350F;
            }
            .notes-label {
              font-weight: 700;
              font-size: 10px;
              text-transform: uppercase;
              letter-spacing: 0.6px;
              margin-bottom: 2px;
            }
            .footer-area {
              margin-top: 22px;
              padding-top: 12px;
              border-top: 1px dashed #CBD5E1;
              display: flex;
              justify-content: space-between;
              align-items: flex-end;
              font-size: 11px;
              color: #64748B;
            }
            .sign-line {
              width: 130px;
              border-top: 1px solid #94A3B8;
              padding-top: 4px;
              text-align: center;
              font-size: 11px;
              color: #475569;
            }
          </style>
        </head>
        <body>
          <div class="invoice-wrap">
            <div class="top-banner">
              <div>
                <div class="company-title">$companyName</div>
                <div class="company-meta">
                  $companyPhone
                  $companyAddress
                </div>
              </div>
              <div class="invoice-badge-box">
                <div class="invoice-tag">INVOICE</div>
                <div class="inv-meta">No: <strong>${escapeHtml(invoice.invoiceNumber)}</strong></div>
                <div class="inv-meta">$dateText</div>
              </div>
            </div>

            <div class="body-pad">
              <div class="bill-to-card">
                <div>
                  <div class="bill-to-label">Billed To</div>
                  <div class="customer-name">${escapeHtml(invoice.customerName)}</div>
                  <div class="customer-phone">$customerPhone</div>
                </div>
                <div>
                  <span class="status-pill $statusClass">${status.label}</span>
                </div>
              </div>

              <table class="items-table">
                <thead>
                  <tr>
                    <th class="center">#</th>
                    <th>Product</th>
                    <th class="center">Qty</th>
                    <th class="right">Rate</th>
                    <th class="right">Total</th>
                  </tr>
                </thead>
                <tbody>
                  $itemsHtml
                </tbody>
              </table>

              <div class="summary-wrap">
                <table class="summary-table">
                  <tr>
                    <td>Subtotal</td>
                    <td class="right mono">${BillingCalculator.formatTaka(invoice.subtotal)}</td>
                  </tr>
                  $costingRow
                  <tr class="total-row">
                    <td>TOTAL BILL</td>
                    <td class="right mono">${BillingCalculator.formatTaka(invoice.totalAmount)}</td>
                  </tr>
                  <tr>
                    <td>Advance Paid</td>
                    <td class="right mono">${BillingCalculator.formatTaka(invoice.advanceAmount)}</td>
                  </tr>
                  $balanceRow
                </table>
              </div>

              $noteBlock

              <div class="footer-area">
                <div>
                  <strong>${escapeHtml(shop.receiptFooter.ifBlank { "Thank you for your business!" })}</strong>
                </div>
                <div class="sign-line">Authorized Signature</div>
              </div>
            </div>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun leftRight(left: String, right: String, width: Int = LINE_WIDTH): String {
        val cleanLeft = toPrinterAscii(left)
        val cleanRight = toPrinterAscii(right)
        val spaces = width - cleanLeft.length - cleanRight.length
        return if (spaces >= 1) {
            cleanLeft + " ".repeat(spaces) + cleanRight
        } else {
            val trimmedLeft = cleanLeft.take((width - cleanRight.length - 1).coerceAtLeast(0))
            val gap = (width - trimmedLeft.length - cleanRight.length).coerceAtLeast(1)
            trimmedLeft + " ".repeat(gap) + cleanRight
        }
    }

    private fun centerText(text: String, width: Int): String {
        val trimmed = text.take(width)
        val pad = ((width - trimmed.length) / 2).coerceAtLeast(0)
        return " ".repeat(pad) + trimmed
    }

    private fun wrapText(text: String, maxWidth: Int): List<String> {
        val cleaned = toPrinterAscii(text).trim()
        if (cleaned.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in cleaned.split(Regex("\\s+"))) {
            if (current.isEmpty()) {
                if (word.length <= maxWidth) {
                    current.append(word)
                } else {
                    word.chunked(maxWidth).forEachIndexed { index, chunk ->
                        if (index == 0) lines.add(chunk) else if (chunk.length == maxWidth) lines.add(chunk) else current.append(chunk)
                    }
                }
            } else if (current.length + 1 + word.length <= maxWidth) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current = StringBuilder()
                if (word.length <= maxWidth) {
                    current.append(word)
                } else {
                    word.chunked(maxWidth).forEach { chunk ->
                        if (chunk.length == maxWidth) lines.add(chunk) else current.append(chunk)
                    }
                }
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun toPrinterAscii(input: String): String {
        return input
            .replace("৳", "Tk ")
            .map { ch -> if (ch.code in 32..126) ch else '?' }
            .joinToString("")
    }

    private fun formatDateTime(date: Date): String {
        return SimpleDateFormat("dd MMM yy hh:mm a", Locale.US).format(date)
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
