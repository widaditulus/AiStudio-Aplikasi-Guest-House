package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.RoomStatus
import com.example.data.model.RoomTransaction
import com.example.printing.BluetoothPrinterInfo
import com.example.printing.ReceiptPdfGenerator
import com.example.printing.ThermalPrinterManager
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusBlue
import com.example.ui.theme.StatusBlueContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusPurple
import com.example.ui.theme.StatusPurpleContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import kotlinx.coroutines.launch

@Composable
fun NetworkStatusBadge(
    isOnline: Boolean,
    pendingKtpCount: Int,
    isSyncingKtp: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isOnline) StatusGreenContainer else StatusAmberContainer
    val fgColor = if (isOnline) StatusGreen else StatusAmber
    val label = when {
        !isOnline && pendingKtpCount > 0 -> "Mode Offline • Antrean ($pendingKtpCount)"
        !isOnline -> "Mode Offline • Antrean Lokal"
        isSyncingKtp -> "Online • Sinkron KTP..."
        pendingKtpCount > 0 -> "Online • Antrean KTP ($pendingKtpCount)"
        else -> "Online"
    }

    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(50),
        modifier = modifier.testTag("network_status_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(fgColor)
            )
            Icon(
                imageVector = if (isOnline) Icons.Filled.CloudQueue else Icons.Filled.CloudOff,
                contentDescription = label,
                tint = fgColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fgColor
            )
        }
    }
}

data class StatusColors(
    val container: Color,
    val content: Color
)

fun roomStatusColors(status: RoomStatus): StatusColors = when (status) {
    RoomStatus.SIAP_HUNI, RoomStatus.KOSONG -> StatusColors(StatusGreenContainer, StatusGreen)
    RoomStatus.TERISI_HARIAN, RoomStatus.LUNAS -> StatusColors(StatusBlueContainer, StatusBlue)
    RoomStatus.TERISI_TRANSIT -> StatusColors(StatusPurpleContainer, StatusPurple)
    RoomStatus.KOTOR, RoomStatus.JATUH_TEMPO_H3 -> StatusColors(StatusAmberContainer, StatusAmber)
    RoomStatus.MENUNGGAK -> StatusColors(StatusRedContainer, StatusRed)
}

@Composable
fun OwnerPinAuthDialog(
    title: String,
    subtitle: String,
    onVerifyPin: (String) -> Boolean,
    onAuthorized: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 6 && it.all(Char::isDigit)) {
                            pin = it
                            errorText = null
                        }
                    },
                    label = { Text("PIN Otorisasi Owner") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_pin_auth_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onVerifyPin(pin)) {
                        onAuthorized()
                    } else {
                        errorText = "PIN Owner salah. Otorisasi ditolak."
                    }
                },
                modifier = Modifier.testTag("owner_pin_confirm_button")
            ) {
                Text("Otorisasi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun TransactionReceiptDialog(
    transaction: RoomTransaction,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val printerManager = remember(context) { ThermalPrinterManager(context) }

    var savedPrinter by remember { mutableStateOf(printerManager.getSavedPrinter()) }
    var showPrinterPicker by remember { mutableStateOf(false) }
    var pairedPrinters by remember { mutableStateOf<List<BluetoothPrinterInfo>>(emptyList()) }
    var printStatus by remember { mutableStateOf<String?>(null) }
    var isPrinting by remember { mutableStateOf(false) }

    val previewText = remember(transaction) { printerManager.buildPreviewText(transaction) }

    fun loadAndOpenPrinterPicker() {
        printerManager.getPairedPrinters()
            .onSuccess { list ->
                pairedPrinters = list
                showPrinterPicker = true
                if (list.isEmpty()) {
                    printStatus = "Belum ada printer Bluetooth ter-pair di Pengaturan Android."
                }
            }
            .onFailure { err ->
                printStatus = err.localizedMessage
            }
    }

    fun executePrint(address: String?) {
        scope.launch {
            isPrinting = true
            printStatus = "Menghubungkan ke printer thermal 58mm..."
            val result = printerManager.printReceipt58mm(transaction, address)
            isPrinting = false
            result.onSuccess { msg ->
                savedPrinter = printerManager.getSavedPrinter()
                printStatus = msg
            }.onFailure { err ->
                printStatus = err.localizedMessage
            }
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) {
            val saved = printerManager.getSavedPrinter()
            if (saved != null) executePrint(saved.address) else loadAndOpenPrinterPicker()
        } else {
            printStatus = "Izin Bluetooth diperlukan untuk mencetak ke printer thermal 58mm."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = StatusGreen,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = "Bukti Transaksi",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
                ) {
                    Text(
                        text = previewText,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (savedPrinter != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bluetooth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Printer: ${savedPrinter!!.name}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        TextButton(onClick = {
                            if (printerManager.hasBluetoothPermissions()) {
                                loadAndOpenPrinterPicker()
                            } else {
                                btPermissionLauncher.launch(printerManager.requiredPermissions())
                            }
                        }) {
                            Text("Ganti")
                        }
                    }
                }

                if (!printStatus.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.extraSmall,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = printStatus!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // 2 Primary Actions: 1) Thermal 58mm Print, 2) WhatsApp PDF Send
                Button(
                    onClick = {
                        if (!printerManager.hasBluetoothPermissions()) {
                            btPermissionLauncher.launch(printerManager.requiredPermissions())
                        } else if (savedPrinter != null) {
                            executePrint(savedPrinter!!.address)
                        } else {
                            loadAndOpenPrinterPicker()
                        }
                    },
                    enabled = !isPrinting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("print_58mm_button")
                ) {
                    if (isPrinting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cetak Struk 58mm")
                    }
                }

                OutlinedButton(
                    onClick = {
                        val res = ReceiptPdfGenerator.sendReceiptPdfToWhatsApp(context, transaction)
                        res.onFailure { err ->
                            printStatus = "Gagal membuat PDF: ${err.localizedMessage}"
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = StatusGreen
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("send_whatsapp_pdf_button")
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Kirim Struk PDF ke WA Tamu")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_receipt_dialog_button")
            ) {
                Text("Selesai")
            }
        }
    )

    if (showPrinterPicker) {
        AlertDialog(
            onDismissRequest = { showPrinterPicker = false },
            title = { Text("Pilih Printer Bluetooth 58mm") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pairedPrinters.isEmpty()) {
                        Text(
                            text = "Tidak ada perangkat Bluetooth ter-pair. Pasangkan printer Eppos/Panda/Iware/VSC di Pengaturan Bluetooth HP terlebih dahulu.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        pairedPrinters.forEach { printer ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        printerManager.savePrinter(printer)
                                        savedPrinter = printer
                                        showPrinterPicker = false
                                        executePrint(printer.address)
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(printer.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        printer.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = MonoFontFamily
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrinterPicker = false }) {
                    Text("Tutup")
                }
            }
        )
    }
}
