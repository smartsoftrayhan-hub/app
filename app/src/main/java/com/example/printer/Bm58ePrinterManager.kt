package com.example.printer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import com.example.model.Invoice
import com.example.model.ShopSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class PrinterDeviceInfo(
    val name: String,
    val address: String,
    val isLikelyThermalPrinter: Boolean
)

object Bm58ePrinterManager {

    // Standard Serial Port Profile (SPP) UUID used by BM58E and 58mm thermal POS printers
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val thermalNameHints = listOf(
        "BM58", "BM-", "POS", "PRINTER", "MTP", "RPP", "XP-", "XPRINTER", "THERMAL", "58MM", "PT-"
    )

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            emptyArray()
        }
    }

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isBluetoothAvailable(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter != null
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(context: Context): List<PrinterDeviceInfo> {
        if (!hasBluetoothPermission(context)) return emptyList()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter ?: return emptyList()
        return try {
            adapter.bondedDevices.orEmpty()
                .map { device ->
                    val name = device.name?.trim().orEmpty().ifEmpty { "Bluetooth Device" }
                    val upper = name.uppercase()
                    val isThermal = thermalNameHints.any { hint -> upper.contains(hint) }
                    PrinterDeviceInfo(
                        name = name,
                        address = device.address,
                        isLikelyThermalPrinter = isThermal
                    )
                }
                .sortedWith(
                    compareByDescending<PrinterDeviceInfo> { it.isLikelyThermalPrinter }
                        .thenBy { it.name }
                )
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendBytesToPrinter(
        context: Context,
        printerAddress: String,
        payload: ByteArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (printerAddress.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No BM58E printer selected. Pair and select your printer in Printer Settings.")
            )
        }
        if (!hasBluetoothPermission(context)) {
            return@withContext Result.failure(
                SecurityException("Bluetooth permission is required to connect to your BM58E printer.")
            )
        }

        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = manager?.adapter
            ?: return@withContext Result.failure(
                IllegalStateException("Bluetooth hardware is not available on this device.")
            )

        if (!adapter.isEnabled) {
            return@withContext Result.failure(
                IllegalStateException("Please turn on Bluetooth to print on your BM58E printer.")
            )
        }

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(printerAddress)
        } catch (_: IllegalArgumentException) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid Bluetooth printer address: $printerAddress")
            )
        }

        var socket: BluetoothSocket? = null
        try {
            try {
                adapter.cancelDiscovery()
            } catch (_: SecurityException) {
                // Ignore if SCAN permission is not granted; BLUETOOTH_CONNECT is sufficient for SPP connect
            }

            socket = connectWithFallback(device)
            val outputStream = socket.outputStream

            // Write in small chunks to prevent buffer overflow on portable 58mm printer UARTs
            val chunkSize = 512
            var offset = 0
            while (offset < payload.size) {
                val len = minOf(chunkSize, payload.size - offset)
                outputStream.write(payload, offset, len)
                offset += len
                delay(20)
            }
            outputStream.flush()
            delay(350)
            Result.success(Unit)
        } catch (e: IOException) {
            Result.failure(
                IOException("Could not reach BM58E printer ($printerAddress). Ensure printer is powered on and nearby.", e)
            )
        } catch (e: SecurityException) {
            Result.failure(e)
        } finally {
            try {
                socket?.close()
            } catch (_: IOException) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectWithFallback(device: BluetoothDevice): BluetoothSocket {
        return try {
            val primary = device.createRfcommSocketToServiceRecord(SPP_UUID)
            primary.connect()
            primary
        } catch (primaryException: IOException) {
            // Fallback to direct RFCOMM channel 1 used by many BM58E / portable 58mm printers
            try {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                val fallback = method.invoke(device, 1) as BluetoothSocket
                fallback.connect()
                fallback
            } catch (_: Exception) {
                throw primaryException
            }
        }
    }

    fun printViaAndroidPrintManager(
        context: Context,
        invoice: Invoice,
        shop: ShopSettings
    ) {
        val html = EscPosReceiptFormatter.buildPrintableHtml(invoice, shop)
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    ?: return
                val jobName = "BillPrint_${invoice.invoiceNumber}"
                val adapter = view.createPrintDocumentAdapter(jobName)
                printManager.print(
                    jobName,
                    adapter,
                    PrintAttributes.Builder().build()
                )
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    fun shareReceiptText(
        context: Context,
        invoice: Invoice,
        shop: ShopSettings
    ) {
        val text = EscPosReceiptFormatter.buildShareText(invoice, shop)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Invoice ${invoice.invoiceNumber}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share Bill Receipt"))
    }
}
