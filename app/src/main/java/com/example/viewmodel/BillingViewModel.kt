package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BillingRepository
import com.example.model.BillingCalculator
import com.example.model.BillingSummary
import com.example.model.DraftLineItem
import com.example.model.Invoice
import com.example.model.ProductItem
import com.example.model.ShopSettings
import com.example.model.UiState
import com.example.printer.Bm58ePrinterManager
import com.example.printer.EscPosReceiptFormatter
import com.example.printer.PrinterDeviceInfo
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DraftBillUiState(
    val companyName: String = "",
    val companyPhone: String = "",
    val companyAddress: String = "",
    val isCompanySaved: Boolean = false,
    val isEditingCompany: Boolean = true,
    val customerName: String = "",
    val customerPhone: String = "",
    val productNameInput: String = "",
    val productQtyInput: String = "1",
    val productPriceInput: String = "",
    val saveToCatalog: Boolean = false,
    val items: List<DraftLineItem> = emptyList(),
    val costingChargeInput: String = "",
    val advanceAmountInput: String = "",
    val notesInput: String = "",
    val isSubmitting: Boolean = false
)

data class InvoicePreviewData(
    val invoice: Invoice,
    val company: ShopSettings
)

class BillingViewModel(
    private val repository: BillingRepository,
    val currentUserId: String
) : ViewModel() {

    val productsState: StateFlow<UiState<List<ProductItem>>> = repository.observeProducts()
        .map<List<ProductItem>, UiState<List<ProductItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing products", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load products"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val shopSettingsState: StateFlow<ShopSettings?> = repository.observeShopSettings()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing company settings", firestoreError ?: error)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    private val _draftBill = MutableStateFlow(DraftBillUiState())
    val draftBill: StateFlow<DraftBillUiState> = _draftBill.asStateFlow()

    init {
        viewModelScope.launch {
            shopSettingsState.collect { settings ->
                if (settings != null) {
                    val savedName = settings.shopName.takeIf { it.isNotBlank() && it != "My Shop" && it != "BillPrint POS" }
                    if (savedName != null) {
                        _draftBill.update { current ->
                            // Keep saved company details fixed unless the user explicitly clicked Edit
                            if (!current.isEditingCompany || current.companyName.isBlank()) {
                                current.copy(
                                    companyName = savedName,
                                    companyPhone = settings.shopPhone,
                                    companyAddress = settings.shopAddress,
                                    isCompanySaved = true,
                                    isEditingCompany = false
                                )
                            } else {
                                current.copy(isCompanySaved = true)
                            }
                        }
                    }
                }
            }
        }
    }

    val liveBillingSummary: StateFlow<BillingSummary> = _draftBill
        .map { draft ->
            BillingCalculator.calculate(
                items = draft.items,
                costingCharge = draft.costingChargeInput.toDoubleOrNull() ?: 0.0,
                advanceAmount = draft.advanceAmountInput.toDoubleOrNull() ?: 0.0
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = BillingCalculator.calculate(emptyList(), 0.0, 0.0)
        )

    private val _previewData = MutableStateFlow<InvoicePreviewData?>(null)
    val previewData: StateFlow<InvoicePreviewData?> = _previewData.asStateFlow()

    private val _pairedPrinters = MutableStateFlow<List<PrinterDeviceInfo>>(emptyList())
    val pairedPrinters: StateFlow<List<PrinterDeviceInfo>> = _pairedPrinters.asStateFlow()

    private val _isPrinting = MutableStateFlow(false)
    val isPrinting: StateFlow<Boolean> = _isPrinting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun closeInvoicePreview() {
        _previewData.value = null
    }

    fun startEditingCompany() {
        _draftBill.update { it.copy(isEditingCompany = true) }
    }

    fun updateCompanyName(value: String) {
        _draftBill.update { it.copy(companyName = value.take(80)) }
    }

    fun updateCompanyPhone(value: String) {
        _draftBill.update { it.copy(companyPhone = value.take(30)) }
    }

    fun updateCompanyAddress(value: String) {
        _draftBill.update { it.copy(companyAddress = value.take(160)) }
    }

    fun saveFixedCompanyInfo() {
        val state = _draftBill.value
        val cleanName = state.companyName.trim()
        if (cleanName.isEmpty()) {
            _statusMessage.value = "Enter your company name first."
            return
        }
        val current = shopSettingsState.value
        viewModelScope.launch {
            val result = repository.saveShopSettings(
                shopName = cleanName,
                shopPhone = state.companyPhone.trim(),
                shopAddress = state.companyAddress.trim(),
                receiptFooter = current?.receiptFooter?.ifBlank { "Thank you for your business!" }
                    ?: "Thank you for your business!",
                defaultPrinterName = current?.defaultPrinterName.orEmpty(),
                defaultPrinterAddress = current?.defaultPrinterAddress.orEmpty(),
                existsAlready = current != null
            )
            result.onSuccess {
                _draftBill.update {
                    it.copy(
                        companyName = cleanName,
                        companyPhone = state.companyPhone.trim(),
                        companyAddress = state.companyAddress.trim(),
                        isCompanySaved = true,
                        isEditingCompany = false
                    )
                }
                _statusMessage.value = "Company info fixed for all invoices!"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save company info"
            }
        }
    }

    fun updateCustomerName(value: String) {
        _draftBill.update { it.copy(customerName = value.take(100)) }
    }

    fun updateCustomerPhone(value: String) {
        _draftBill.update { it.copy(customerPhone = value.take(30)) }
    }

    fun updateProductNameInput(value: String) {
        _draftBill.update { it.copy(productNameInput = value.take(80)) }
    }

    fun updateProductQtyInput(value: String) {
        val filtered = value.filter { it.isDigit() }.take(4)
        _draftBill.update { it.copy(productQtyInput = filtered) }
    }

    fun stepProductQty(delta: Int) {
        _draftBill.update { state ->
            val current = state.productQtyInput.toIntOrNull() ?: 1
            val next = (current + delta).coerceIn(1, 999)
            state.copy(productQtyInput = next.toString())
        }
    }

    fun updateProductPriceInput(value: String) {
        _draftBill.update { it.copy(productPriceInput = sanitizeDecimalInput(value)) }
    }

    fun toggleSaveToCatalog(checked: Boolean) {
        _draftBill.update { it.copy(saveToCatalog = checked) }
    }

    fun updateCostingChargeInput(value: String) {
        _draftBill.update { it.copy(costingChargeInput = sanitizeDecimalInput(value)) }
    }

    fun updateAdvanceAmountInput(value: String) {
        _draftBill.update { it.copy(advanceAmountInput = sanitizeDecimalInput(value)) }
    }

    fun fillFullAdvance() {
        val currentTotal = liveBillingSummary.value.totalAmount
        if (currentTotal > 0.0) {
            _draftBill.update {
                it.copy(advanceAmountInput = BillingCalculator.formatCompactNumber(currentTotal))
            }
        }
    }

    fun updateNotesInput(value: String) {
        _draftBill.update { it.copy(notesInput = value.take(250)) }
    }

    fun addDraftItem() {
        val state = _draftBill.value
        val name = state.productNameInput.trim()
        val price = state.productPriceInput.toDoubleOrNull()
        val qty = (state.productQtyInput.toIntOrNull() ?: 1).coerceIn(1, 999)

        if (name.isEmpty()) {
            _statusMessage.value = "Enter a product name."
            return
        }
        if (price == null || price < 0.0) {
            _statusMessage.value = "Enter a valid product price."
            return
        }
        if (state.items.size >= 50) {
            _statusMessage.value = "Maximum 50 items allowed per bill."
            return
        }

        val newItem = DraftLineItem(
            productName = name,
            quantity = qty,
            unitPrice = BillingCalculator.roundMoney(price)
        )

        _draftBill.update {
            it.copy(
                items = it.items + newItem,
                productNameInput = "",
                productQtyInput = "1",
                productPriceInput = ""
            )
        }

        if (state.saveToCatalog) {
            viewModelScope.launch {
                repository.saveProduct(productId = null, name = name, unitPrice = price)
            }
        }
    }

    fun addCatalogProductToBill(product: ProductItem) {
        val currentItems = _draftBill.value.items
        if (currentItems.size >= 50) {
            _statusMessage.value = "Maximum 50 items allowed per bill."
            return
        }
        val existingIndex = currentItems.indexOfFirst {
            it.productName.equals(product.name, ignoreCase = true) &&
                it.unitPrice == product.unitPrice
        }
        if (existingIndex >= 0) {
            val updated = currentItems.toMutableList()
            val target = updated[existingIndex]
            updated[existingIndex] = target.copy(quantity = (target.quantity + 1).coerceAtMost(999))
            _draftBill.update { it.copy(items = updated) }
        } else {
            _draftBill.update {
                it.copy(
                    items = it.items + DraftLineItem(
                        productName = product.name,
                        quantity = 1,
                        unitPrice = product.unitPrice
                    )
                )
            }
        }
    }

    fun changeDraftItemQuantity(localId: String, delta: Int) {
        _draftBill.update { state ->
            val updated = state.items.mapNotNull { item ->
                if (item.localId == localId) {
                    val nextQty = item.quantity + delta
                    if (nextQty <= 0) null else item.copy(quantity = nextQty.coerceAtMost(999))
                } else {
                    item
                }
            }
            state.copy(items = updated)
        }
    }

    fun removeDraftItem(localId: String) {
        _draftBill.update { state ->
            state.copy(items = state.items.filterNot { it.localId == localId })
        }
    }

    fun clearDraftBill() {
        _draftBill.update { state ->
            DraftBillUiState(
                companyName = state.companyName,
                companyPhone = state.companyPhone,
                companyAddress = state.companyAddress,
                isCompanySaved = state.isCompanySaved,
                isEditingCompany = !state.isCompanySaved
            )
        }
    }

    fun submitAndShowInvoice(context: Context) {
        val state = _draftBill.value
        val customerName = state.customerName.trim()
        if (customerName.isEmpty()) {
            _statusMessage.value = "Please enter the customer name."
            return
        }

        // Auto-include typed product & price if user didn't tap Add Item first
        val finalItems = buildList {
            addAll(state.items)
            val pendingName = state.productNameInput.trim()
            val pendingPrice = state.productPriceInput.toDoubleOrNull()
            if (pendingName.isNotEmpty() && pendingPrice != null && pendingPrice >= 0.0 && size < 50) {
                add(
                    DraftLineItem(
                        productName = pendingName,
                        quantity = (state.productQtyInput.toIntOrNull() ?: 1).coerceIn(1, 999),
                        unitPrice = BillingCalculator.roundMoney(pendingPrice)
                    )
                )
            }
        }

        if (finalItems.isEmpty()) {
            _statusMessage.value = "Add at least one product and price."
            return
        }

        val costing = state.costingChargeInput.toDoubleOrNull() ?: 0.0
        val advance = state.advanceAmountInput.toDoubleOrNull() ?: 0.0
        val currentSettings = shopSettingsState.value
        val resolvedCompanyName = state.companyName.trim().ifEmpty {
            currentSettings?.shopName?.takeIf { it.isNotBlank() && it != "My Shop" } ?: "BillPrint POS"
        }
        val resolvedPhone = state.companyPhone.trim().ifEmpty { currentSettings?.shopPhone.orEmpty() }
        val resolvedAddress = state.companyAddress.trim().ifEmpty { currentSettings?.shopAddress.orEmpty() }
        val hasRealCompany = resolvedCompanyName != "BillPrint POS"

        val effectiveShop = ShopSettings(
            shopName = resolvedCompanyName,
            shopPhone = resolvedPhone,
            shopAddress = resolvedAddress,
            receiptFooter = currentSettings?.receiptFooter?.ifBlank { "Thank you for your business!" }
                ?: "Thank you for your business!",
            defaultPrinterName = currentSettings?.defaultPrinterName.orEmpty(),
            defaultPrinterAddress = currentSettings?.defaultPrinterAddress.orEmpty()
        )

        viewModelScope.launch {
            _draftBill.update { it.copy(isSubmitting = true) }

            // Save & fix company details once entered so they stay fixed for future bills
            if (state.isEditingCompany || currentSettings == null) {
                repository.saveShopSettings(
                    shopName = effectiveShop.shopName,
                    shopPhone = effectiveShop.shopPhone,
                    shopAddress = effectiveShop.shopAddress,
                    receiptFooter = effectiveShop.receiptFooter,
                    defaultPrinterName = effectiveShop.defaultPrinterName,
                    defaultPrinterAddress = effectiveShop.defaultPrinterAddress,
                    existsAlready = currentSettings != null
                )
            }

            val result = repository.createInvoice(
                customerName = customerName,
                customerPhone = state.customerPhone,
                items = finalItems,
                costingCharge = costing,
                advanceAmount = advance,
                notes = state.notesInput
            )

            result.onSuccess { createdInvoice ->
                // Reset bill fields while keeping the fixed company name, phone, and address intact
                _draftBill.value = DraftBillUiState(
                    companyName = if (hasRealCompany) resolvedCompanyName else "",
                    companyPhone = resolvedPhone,
                    companyAddress = resolvedAddress,
                    isCompanySaved = hasRealCompany,
                    isEditingCompany = !hasRealCompany
                )

                // Always display the generated invoice on Submit
                _previewData.value = InvoicePreviewData(
                    invoice = createdInvoice,
                    company = effectiveShop
                )

                // If BM58E is already paired & connected, also print immediately!
                val paired = if (Bm58ePrinterManager.hasBluetoothPermission(context)) {
                    Bm58ePrinterManager.getPairedPrinters(context)
                } else emptyList()
                val autoPrinter = paired.firstOrNull { it.isLikelyThermalPrinter }
                val targetAddress = effectiveShop.defaultPrinterAddress.ifBlank { autoPrinter?.address.orEmpty() }
                val targetName = effectiveShop.defaultPrinterName.ifBlank { autoPrinter?.name ?: "BM58E" }

                if (targetAddress.isNotBlank() &&
                    Bm58ePrinterManager.hasBluetoothPermission(context) &&
                    Bm58ePrinterManager.isBluetoothEnabled(context)
                ) {
                    _isPrinting.value = true
                    val escBytes = EscPosReceiptFormatter.buildEscPosBytes(createdInvoice, effectiveShop)
                    val printResult = Bm58ePrinterManager.sendBytesToPrinter(context, targetAddress, escBytes)
                    _isPrinting.value = false

                    printResult.onSuccess {
                        if (createdInvoice.id.isNotBlank()) {
                            repository.incrementPrintCount(createdInvoice.id)
                        }
                        _previewData.update { data ->
                            data?.copy(invoice = data.invoice.copy(printedCount = data.invoice.printedCount + 1))
                        }
                        _statusMessage.value = "Invoice ready & printed on $targetName!"
                    }.onFailure {
                        _statusMessage.value = "Invoice ready! Tap Print to retry BM58E."
                    }
                } else {
                    _statusMessage.value = "Invoice generated!"
                }
            }.onFailure { err ->
                _draftBill.update { it.copy(isSubmitting = false) }
                _statusMessage.value = err.localizedMessage ?: "Failed to create invoice"
            }
        }
    }

    fun updateInvoicePayment(invoice: Invoice, newAdvanceAmount: Double, newCostingCharge: Double) {
        viewModelScope.launch {
            val result = repository.updateInvoicePayment(
                invoice = invoice,
                newAdvanceAmount = newAdvanceAmount,
                newCostingCharge = newCostingCharge
            )
            result.onSuccess {
                val summary = BillingCalculator.calculateFromAmounts(
                    subtotal = invoice.subtotal,
                    costingCharge = newCostingCharge,
                    advanceAmount = newAdvanceAmount
                )
                _previewData.update { current ->
                    if (current?.invoice?.id == invoice.id) {
                        current.copy(
                            invoice = invoice.copy(
                                costingCharge = summary.costingCharge,
                                totalAmount = summary.totalAmount,
                                advanceAmount = summary.advanceAmount,
                                dueAmount = summary.dueAmount,
                                changeAmount = summary.changeAmount,
                                paymentStatus = summary.paymentStatus.name
                            )
                        )
                    } else current
                }
                _statusMessage.value = "Payment updated (${summary.paymentStatus.label})."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to update payment"
            }
        }
    }

    fun deleteInvoice(invoiceId: String) {
        viewModelScope.launch {
            val result = repository.deleteInvoice(invoiceId)
            result.onSuccess {
                if (_previewData.value?.invoice?.id == invoiceId) {
                    _previewData.value = null
                }
                _statusMessage.value = "Invoice deleted."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete invoice"
            }
        }
    }

    fun saveProduct(productId: String?, name: String, unitPrice: Double) {
        viewModelScope.launch {
            val result = repository.saveProduct(productId, name, unitPrice)
            result.onSuccess {
                _statusMessage.value = if (productId == null) "Product saved." else "Product updated."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save product"
            }
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            val result = repository.deleteProduct(productId)
            result.onSuccess {
                _statusMessage.value = "Product removed."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete product"
            }
        }
    }

    fun saveShopSettings(
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        receiptFooter: String,
        printerName: String? = null,
        printerAddress: String? = null
    ) {
        val current = shopSettingsState.value
        val existsAlready = current != null
        val cleanName = shopName.trim().ifEmpty { "BillPrint POS" }
        val hasRealName = cleanName != "BillPrint POS" && cleanName != "My Shop"
        viewModelScope.launch {
            val result = repository.saveShopSettings(
                shopName = cleanName,
                shopPhone = shopPhone.trim(),
                shopAddress = shopAddress.trim(),
                receiptFooter = receiptFooter.trim(),
                defaultPrinterName = printerName ?: current?.defaultPrinterName.orEmpty(),
                defaultPrinterAddress = printerAddress ?: current?.defaultPrinterAddress.orEmpty(),
                existsAlready = existsAlready
            )
            result.onSuccess {
                _draftBill.update {
                    it.copy(
                        companyName = if (hasRealName) cleanName else "",
                        companyPhone = shopPhone.trim(),
                        companyAddress = shopAddress.trim(),
                        isCompanySaved = hasRealName,
                        isEditingCompany = !hasRealName
                    )
                }
                _statusMessage.value = "Company & printer settings saved."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save settings"
            }
        }
    }

    fun selectDefaultPrinter(device: PrinterDeviceInfo) {
        val current = shopSettingsState.value
        val existsAlready = current != null
        viewModelScope.launch {
            val result = repository.saveShopSettings(
                shopName = current?.shopName?.ifBlank { "BillPrint POS" } ?: "BillPrint POS",
                shopPhone = current?.shopPhone.orEmpty(),
                shopAddress = current?.shopAddress.orEmpty(),
                receiptFooter = current?.receiptFooter?.ifBlank { "Thank you for your business!" }
                    ?: "Thank you for your business!",
                defaultPrinterName = device.name,
                defaultPrinterAddress = device.address,
                existsAlready = existsAlready
            )
            result.onSuccess {
                _statusMessage.value = "Selected ${device.name} for thermal printing."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save printer"
            }
        }
    }

    fun refreshPairedPrinters(context: Context) {
        _pairedPrinters.value = Bm58ePrinterManager.getPairedPrinters(context)
    }

    fun printInvoiceToBm58e(context: Context, invoice: Invoice, company: ShopSettings) {
        val address = company.defaultPrinterAddress.ifBlank {
            shopSettingsState.value?.defaultPrinterAddress.orEmpty()
        }
        if (address.isBlank()) {
            _statusMessage.value = "Select your BM58E printer in the Printer tab first."
            return
        }
        viewModelScope.launch {
            _isPrinting.value = true
            val payload = EscPosReceiptFormatter.buildEscPosBytes(invoice, company)
            val result = Bm58ePrinterManager.sendBytesToPrinter(context, address, payload)
            _isPrinting.value = false
            result.onSuccess {
                if (invoice.id.isNotBlank()) {
                    repository.incrementPrintCount(invoice.id)
                }
                _previewData.update { current ->
                    if (current?.invoice?.id == invoice.id) {
                        current.copy(invoice = current.invoice.copy(printedCount = current.invoice.printedCount + 1))
                    } else current
                }
                _statusMessage.value = "Printed to ${company.defaultPrinterName.ifBlank { "BM58E" }}!"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Bluetooth print failed"
            }
        }
    }

    fun testPrintBm58e(context: Context, printerAddress: String, printerName: String) {
        val shop = shopSettingsState.value ?: ShopSettings()
        viewModelScope.launch {
            _isPrinting.value = true
            val payload = EscPosReceiptFormatter.buildTestPrintBytes(shop, printerName)
            val result = Bm58ePrinterManager.sendBytesToPrinter(context, printerAddress, payload)
            _isPrinting.value = false
            result.onSuccess {
                _statusMessage.value = "BM58E test ticket printed successfully!"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Test print failed"
            }
        }
    }

    private fun sanitizeDecimalInput(raw: String): String {
        val builder = StringBuilder()
        var hasDot = false
        for (ch in raw) {
            if (ch.isDigit()) {
                builder.append(ch)
            } else if (ch == '.' && !hasDot) {
                hasDot = true
                if (builder.isEmpty()) builder.append('0')
                builder.append('.')
            }
        }
        return builder.toString().take(11)
    }

    private companion object {
        const val TAG = "BillingVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
