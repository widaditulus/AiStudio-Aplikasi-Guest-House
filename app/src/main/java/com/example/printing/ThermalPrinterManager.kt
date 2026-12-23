package com.example.printing

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.model.PackageType
import com.example.data.model.PaymentMethod
import com.example.data.model.PropertyCatalog
import com.example.data.model.RoomTransaction
import com.example.data.model.TxType
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

data class BluetoothPrinterInfo(
    val name: String,
    val address: String
)

class ThermalPrinterManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("thermal_printer_prefs", Context.MODE_PRIVATE)

    fun getSavedPrinter(): BluetoothPrinterInfo? {
        val mac = prefs.getString(KEY_LAST_MAC, null) ?: return null
        val name = prefs.getString(KEY_LAST_NAME, "Printer Thermal 58mm") ?: "Printer Thermal 58mm"
        return BluetoothPrinterInfo(name = name, address = mac)
    }

    fun savePrinter(printer: BluetoothPrinterInfo) {
        prefs.edit()
            .putString(KEY_LAST_MAC, printer.address)
            .putString(KEY_LAST_NAME, printer.name)
            .apply()
    }

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(
                android.Manifest.permission.BLUETOOTH,
                android.Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(): Result<List<BluetoothPrinterInfo>> {
        if (!hasBluetoothPermissions()) {
            return Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = manager?.adapter
            ?: return Result.failure(IllegalStateException("Perangkat tidak mendukung Bluetooth."))
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Bluetooth nonaktif. Aktifkan Bluetooth terlebih dahulu."))
        }
        val bonded = adapter.bondedDevices.orEmpty().map { device ->
            BluetoothPrinterInfo(
                name = device.name?.takeIf { it.isNotBlank() } ?: "Printer (${device.address})",
                address = device.address
            )
        }.sortedBy { it.name }
        return Result.success(bonded)
    }

    @SuppressLint("MissingPermission")
    suspend fun printReceipt58mm(
        tx: RoomTransaction,
        printerAddress: String? = getSavedPrinter()?.address
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermissions()) {
            return@withContext Result.failure(SecurityException("Izin Bluetooth (BLUETOOTH_CONNECT) diperlukan untuk mencetak."))
        }
        val mac = printerAddress ?: return@withContext Result.failure(
            IllegalStateException("Belum ada printer thermal 58mm tersimpan. Pilih printer terlebih dahulu.")
        )
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
            ?: return@withContext Result.failure(IllegalStateException("Adapter Bluetooth tidak tersedia."))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Bluetooth sedang mati. Nyalakan Bluetooth terlebih dahulu."))
        }

        var socket: BluetoothSocket? = null
        try {
            val device: BluetoothDevice = adapter.getRemoteDevice(mac)
            try {
                adapter.cancelDiscovery()
            } catch (_: SecurityException) {
            }
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            val payload = buildEscPosBytes(tx)
            socket.outputStream.write(payload)
            socket.outputStream.flush()
            savePrinter(
                BluetoothPrinterInfo(
                    name = device.name?.takeIf { it.isNotBlank() } ?: "Printer 58mm",
                    address = mac
                )
            )
            Result.success("Struk berhasil dicetak ke ${device.name ?: mac}")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Gagal terhubung ke printer ($mac): ${e.localizedMessage ?: "Periksa daya printer"}"))
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    fun buildPreviewText(tx: RoomTransaction): String {
        val branch = PropertyCatalog.branchById(tx.propertyId)
        val pkg = PackageType.fromRaw(tx.packageType).label
        val payMethod = PaymentMethod.fromRaw(tx.paymentMethod).label
        val isBookingDp = tx.txType == TxType.BOOKING_DP.name
        val dueLabel = if (tx.propertyId == PropertyCatalog.PROPERTY_IJEN) "Jatuh Tempo" else "Batas Check-Out"
        return buildString {
            appendLine(branch.name.uppercase())
            appendLine(branch.address)
            appendLine("================================")
            appendLine("Nota    : ${tx.receiptNumber}")
            if (isBookingDp) appendLine("Jenis   : DP RESERVASI KAMAR")
            appendLine("Tanggal : ${Formatters.formatDateTime(tx.clientCreatedAtMillis)}")
            appendLine("Tamu    : ${tx.guestName}")
            if (tx.guestPhone.isNotBlank()) appendLine("WhatsApp: ${tx.guestPhone}")
            appendLine("Kamar   : ${tx.roomNumber} (${tx.roomType})")
            appendLine("Paket   : $pkg")
            if (isBookingDp) {
                appendLine("Tgl Masuk: ${Formatters.formatDateTime(tx.checkInAtMillis)}")
            }
            appendLine("$dueLabel: ${Formatters.formatDateTime(tx.dueAtMillis)}")
            appendLine("--------------------------------")
            appendLine(formatRow(if (isBookingDp) "DP Reservasi" else "Tarif Dasar", Formatters.rupiah(tx.baseAmount)))
            if (tx.discountAmount > 0L) {
                appendLine(formatRow("Diskon Manual", "-${Formatters.rupiah(tx.discountAmount)}"))
            }
            if (tx.depositAmount > 0L) {
                appendLine(formatRow("Uang Jaminan", Formatters.rupiah(tx.depositAmount)))
            }
            if (tx.pb1TaxAmount > 0L) {
                appendLine(formatRow("Alokasi PB1 10%", Formatters.rupiah(tx.pb1TaxAmount)))
            }
            appendLine("--------------------------------")
            appendLine(formatRow(if (isBookingDp) "TOTAL DP" else "TOTAL LUNAS", Formatters.rupiah(tx.totalPaid)))
            appendLine("Bayar   : $payMethod")
            appendLine("Petugas : ${tx.staffName}")
            appendLine("================================")
            appendLine("Terima kasih telah menginap!")
        }
    }

    private fun buildEscPosBytes(tx: RoomTransaction): ByteArray {
        val branch = PropertyCatalog.branchById(tx.propertyId)
        val pkg = PackageType.fromRaw(tx.packageType).label
        val payMethod = PaymentMethod.fromRaw(tx.paymentMethod).label
        val dueLabel = if (tx.propertyId == PropertyCatalog.PROPERTY_IJEN) "Jatuh Tempo" else "Batas Out  "

        val out = ByteArrayOutputStream()
        fun writeCmd(vararg bytes: Int) {
            bytes.forEach { out.write(it) }
        }
        fun writeLine(text: String) {
            out.write(text.toByteArray(Charsets.UTF_8))
            out.write(0x0A)
        }

        // ESC @ Initialize
        writeCmd(0x1B, 0x40)
        // Center + Bold + Double Height Header
        writeCmd(0x1B, 0x61, 0x01)
        writeCmd(0x1B, 0x45, 0x01)
        writeCmd(0x1D, 0x21, 0x01)
        writeLine(branch.name.uppercase())
        writeCmd(0x1D, 0x21, 0x00)
        writeCmd(0x1B, 0x45, 0x00)
        writeLine(branch.address)
        writeLine("================================")

        val isBookingDp = tx.txType == TxType.BOOKING_DP.name
        // Left align body (32 cols)
        writeCmd(0x1B, 0x61, 0x00)
        writeLine("Nota   : ${tx.receiptNumber}")
        if (isBookingDp) writeLine("Jenis  : DP RESERVASI KAMAR")
        writeLine("Tgl    : ${Formatters.formatDateTime(tx.clientCreatedAtMillis)}")
        writeLine("Tamu   : ${tx.guestName.take(23)}")
        writeLine("Kamar  : ${tx.roomNumber} (${tx.roomType.take(16)})")
        writeLine("Paket  : $pkg")
        if (isBookingDp) {
            writeLine("Masuk  : ${Formatters.formatDateTime(tx.checkInAtMillis)}")
        }
        writeLine("$dueLabel: ${Formatters.formatDateTime(tx.dueAtMillis)}")
        writeLine("--------------------------------")
        writeLine(formatRow(if (isBookingDp) "DP Booking" else "Tarif", Formatters.rupiah(tx.baseAmount)))
        if (tx.discountAmount > 0L) {
            writeLine(formatRow("Diskon", "-${Formatters.rupiah(tx.discountAmount)}"))
        }
        if (tx.depositAmount > 0L) {
            writeLine(formatRow("Deposit", Formatters.rupiah(tx.depositAmount)))
        }
        if (tx.pb1TaxAmount > 0L) {
            writeLine(formatRow("Termasuk PB1 10%", Formatters.rupiah(tx.pb1TaxAmount)))
        }
        writeLine("--------------------------------")
        writeCmd(0x1B, 0x45, 0x01)
        writeLine(formatRow(if (isBookingDp) "TOTAL DP" else "TOTAL LUNAS", Formatters.rupiah(tx.totalPaid)))
        writeCmd(0x1B, 0x45, 0x00)
        writeLine("Metode : $payMethod")
        writeLine("Petugas: ${tx.staffName.take(23)}")
        writeLine("================================")

        // Center footer
        writeCmd(0x1B, 0x61, 0x01)
        writeLine("Terima kasih!")
        writeLine("Simpan struk sebagai bukti sah")
        // Feed 4 lines + Partial cut
        writeCmd(0x1B, 0x64, 0x04)
        writeCmd(0x1D, 0x56, 0x01)
        return out.toByteArray()
    }

    private fun formatRow(left: String, right: String): String {
        val width = 32
        val space = (width - left.length - right.length).coerceAtLeast(1)
        return left + " ".repeat(space) + right
    }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val KEY_LAST_MAC = "last_printer_mac"
        const val KEY_LAST_NAME = "last_printer_name"
    }
}
