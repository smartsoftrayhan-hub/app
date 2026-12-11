package com.example.data

import android.content.Context
import com.example.R
import com.example.model.BillingCalculator
import com.example.model.DraftLineItem
import com.example.model.Invoice
import com.example.model.ProductItem
import com.example.model.ShopSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BillingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeInvoices(): Flow<List<Invoice>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/invoices"
        emitAll(
            db.collection("users").document(uid).collection("invoices")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Invoice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeProducts(): Flow<List<ProductItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/products"
        emitAll(
            db.collection("users").document(uid).collection("products")
                .orderBy("name", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ProductItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeShopSettings(): Flow<ShopSettings?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/shop_settings/$DEFAULT_SETTINGS_DOC_ID"
        emitAll(
            db.collection("users").document(uid)
                .collection("shop_settings").document(DEFAULT_SETTINGS_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            ShopSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createInvoice(
        customerName: String,
        customerPhone: String,
        items: List<DraftLineItem>,
        costingCharge: Double,
        advanceAmount: Double,
        notes: String
    ): Result<Invoice> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices"
        return try {
            val uid = requireUserId()
            val cleanName = customerName.trim().take(100)
            require(cleanName.isNotEmpty()) { "Customer name is required." }
            require(items.isNotEmpty() && items.size <= 50) { "Add between 1 and 50 product items." }

            val cleanPhone = customerPhone.trim().take(30)
            val cleanNotes = notes.trim().take(250)
            val summary = BillingCalculator.calculate(items, costingCharge, advanceAmount)
            val invoiceNumber = BillingCalculator.generateInvoiceNumber()

            val mappedItems = items.map { item ->
                val pName = item.productName.trim().ifEmpty { "Item" }.take(80)
                val qty = item.quantity.coerceAtLeast(1).toDouble()
                val price = item.unitPrice.coerceAtLeast(0.0)
                mapOf(
                    "productName" to pName,
                    "quantity" to qty,
                    "unitPrice" to BillingCalculator.roundMoney(price),
                    "lineTotal" to BillingCalculator.roundMoney(qty * price)
                )
            }

            val docRef = db.collection("users").document(uid).collection("invoices").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "invoiceNumber" to invoiceNumber,
                "customerName" to cleanName,
                "customerPhone" to cleanPhone,
                "items" to mappedItems,
                "subtotal" to summary.subtotal,
                "costingCharge" to summary.costingCharge,
                "totalAmount" to summary.totalAmount,
                "advanceAmount" to summary.advanceAmount,
                "dueAmount" to summary.dueAmount,
                "changeAmount" to summary.changeAmount,
                "paymentStatus" to summary.paymentStatus.name,
                "notes" to cleanNotes,
                "printedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(payload).await()

            val savedSnapshot = docRef.get().await()
            val savedInvoice = savedSnapshot.toObject(
                Invoice::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: Invoice(
                id = docRef.id,
                userId = uid,
                invoiceNumber = invoiceNumber,
                customerName = cleanName,
                customerPhone = cleanPhone,
                items = items.map {
                    com.example.model.InvoiceLineItem(
                        productName = it.productName.trim().ifEmpty { "Item" }.take(80),
                        quantity = it.quantity.coerceAtLeast(1).toDouble(),
                        unitPrice = BillingCalculator.roundMoney(it.unitPrice.coerceAtLeast(0.0)),
                        lineTotal = BillingCalculator.roundMoney(it.lineTotal)
                    )
                },
                subtotal = summary.subtotal,
                costingCharge = summary.costingCharge,
                totalAmount = summary.totalAmount,
                advanceAmount = summary.advanceAmount,
                dueAmount = summary.dueAmount,
                changeAmount = summary.changeAmount,
                paymentStatus = summary.paymentStatus.name,
                notes = cleanNotes,
                printedCount = 0L
            )
            Result.success(savedInvoice)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateInvoicePayment(
        invoice: Invoice,
        newAdvanceAmount: Double,
        newCostingCharge: Double = invoice.costingCharge
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices/${invoice.id}"
        return try {
            val uid = requireUserId()
            require(invoice.id.isNotBlank()) { "Invoice ID cannot be blank." }
            val summary = BillingCalculator.calculateFromAmounts(
                subtotal = invoice.subtotal,
                costingCharge = newCostingCharge,
                advanceAmount = newAdvanceAmount
            )
            val docRef = db.collection("users").document(uid)
                .collection("invoices").document(invoice.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "costingCharge" to summary.costingCharge,
                    "totalAmount" to summary.totalAmount,
                    "advanceAmount" to summary.advanceAmount,
                    "dueAmount" to summary.dueAmount,
                    "changeAmount" to summary.changeAmount,
                    "paymentStatus" to summary.paymentStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementPrintCount(invoiceId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices/$invoiceId"
        return try {
            val uid = requireUserId()
            require(invoiceId.isNotBlank()) { "Invoice ID cannot be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("invoices").document(invoiceId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "printedCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteInvoice(invoiceId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/invoices/$invoiceId"
        return try {
            val uid = requireUserId()
            require(invoiceId.isNotBlank()) { "Invoice ID cannot be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("invoices").document(invoiceId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveShopSettings(
        shopName: String,
        shopPhone: String,
        shopAddress: String,
        receiptFooter: String,
        defaultPrinterName: String,
        defaultPrinterAddress: String,
        existsAlready: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/shop_settings/$DEFAULT_SETTINGS_DOC_ID"
        return try {
            val uid = requireUserId()
            val cleanShopName = shopName.trim().ifEmpty { "My Shop" }.take(80)
            val cleanPhone = shopPhone.trim().take(30)
            val cleanAddress = shopAddress.trim().take(160)
            val cleanFooter = receiptFooter.trim().take(160)
            val cleanPrinterName = defaultPrinterName.trim().take(80)
            val cleanPrinterAddr = defaultPrinterAddress.trim().take(40)

            val docRef = db.collection("users").document(uid)
                .collection("shop_settings").document(DEFAULT_SETTINGS_DOC_ID)
            docPath = docRef.path

            if (existsAlready) {
                docRef.update(
                    mapOf(
                        "shopName" to cleanShopName,
                        "shopPhone" to cleanPhone,
                        "shopAddress" to cleanAddress,
                        "receiptFooter" to cleanFooter,
                        "defaultPrinterName" to cleanPrinterName,
                        "defaultPrinterAddress" to cleanPrinterAddr,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "shopName" to cleanShopName,
                        "shopPhone" to cleanPhone,
                        "shopAddress" to cleanAddress,
                        "receiptFooter" to cleanFooter,
                        "defaultPrinterName" to cleanPrinterName,
                        "defaultPrinterAddress" to cleanPrinterAddr,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveProduct(productId: String?, name: String, unitPrice: Double): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/products"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Product name is required." }
            val safePrice = BillingCalculator.roundMoney(unitPrice.coerceAtLeast(0.0))
            val colRef = db.collection("users").document(uid).collection("products")

            if (productId.isNullOrBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to cleanName,
                        "unitPrice" to safePrice,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val docRef = colRef.document(productId)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "unitPrice" to safePrice,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(productId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/products/$productId"
        return try {
            val uid = requireUserId()
            require(productId.isNotBlank()) { "Product ID cannot be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("products").document(productId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_SETTINGS_DOC_ID = "default"
    }
}
