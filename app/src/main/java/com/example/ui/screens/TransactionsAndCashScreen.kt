package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.ActiveRoleSession
import com.example.data.model.PaymentMethod
import com.example.data.model.PettyCashEntry
import com.example.data.model.PettyCashType
import com.example.data.model.PropertyCatalog
import com.example.data.model.RoomTransaction
import com.example.data.model.StaffMember
import com.example.data.model.SyncedTransaction
import com.example.data.model.TxType
import com.example.ui.components.OwnerPinAuthDialog
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import com.example.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionsAndCashScreen(
    transactions: List<SyncedTransaction>,
    pettyCash: List<PettyCashEntry>,
    staffList: List<StaffMember>,
    roleSession: ActiveRoleSession,
    onShowReceipt: (RoomTransaction) -> Unit,
    onVoidTransaction: (RoomTransaction, String) -> Unit,
    onAddPettyCash: (
        propertyId: String,
        entryType: PettyCashType,
        category: String,
        description: String,
        amount: Long
    ) -> Unit,
    onPerformShiftHandover: (
        incomingStaff: StaffMember,
        incomingPin: String,
        expectedCash: Long,
        actualCash: Long,
        notes: String
    ) -> String?,
    onVerifyOwnerPin: (String) -> Boolean
) {
    val isStaff = roleSession is ActiveRoleSession.Staff
    val lockedBranchId = (roleSession as? ActiveRoleSession.Staff)?.staff?.assignedPropertyId

    var subTab by remember { mutableIntStateOf(0) } // 0 = Transaksi, 1 = Kas/Petty Cash, 2 = Oper Shift (Staff)
    var txPendingVoid by remember { mutableStateOf<RoomTransaction?>(null) }
    var voidReason by remember { mutableStateOf("") }
    var showOwnerPinForVoid by remember { mutableStateOf(false) }

    val visibleTransactions = remember(transactions, lockedBranchId) {
        if (lockedBranchId == null) transactions
        else transactions.filter { it.transaction.propertyId == lockedBranchId }
    }

    val visiblePettyCash = remember(pettyCash, lockedBranchId) {
        if (lockedBranchId == null) pettyCash
        else pettyCash.filter { it.propertyId == lockedBranchId }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val tabCount = if (isStaff) 3 else 2
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, tabCount)
            ) {
                Text("Transaksi")
            }
            SegmentedButton(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, tabCount)
            ) {
                Text("Petty Cash")
            }
            if (isStaff) {
                SegmentedButton(
                    selected = subTab == 2,
                    onClick = { subTab = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, tabCount)
                ) {
                    Text("Oper Shift")
                }
            }
        }

        when (subTab) {
            0 -> {
                if (visibleTransactions.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Belum ada riwayat transaksi", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visibleTransactions, key = { it.transaction.id }) { item ->
                            val tx = item.transaction
                            val branch = PropertyCatalog.branchById(tx.propertyId)
                            val isPending = item.pendingServerWrite || tx.ktpSyncStatus == "PENDING"

                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (tx.voided) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${tx.receiptNumber} • Kamar ${tx.roomNumber}",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (tx.voided) {
                                                Surface(color = StatusRedContainer, shape = RoundedCornerShape(6.dp)) {
                                                    Text(
                                                        "VOID",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = StatusRed,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            Surface(
                                                color = if (isPending) StatusAmberContainer else StatusGreenContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isPending) Icons.Filled.CloudUpload else Icons.Filled.CloudDone,
                                                        contentDescription = null,
                                                        tint = if (isPending) StatusAmber else StatusGreen,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = if (isPending) "Antrean Lokal" else "Tersinkron",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isPending) StatusAmber else StatusGreen
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        text = "${branch.name} • ${TxType.fromRaw(tx.txType).label} • ${tx.guestName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${Formatters.formatDateTime(tx.clientCreatedAtMillis)} • Petugas: ${tx.staffName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (tx.voided && tx.voidReason.isNotBlank()) {
                                        Text(
                                            text = "Alasan Void: ${tx.voidReason} (ACC: ${tx.voidAuthorizedBy})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusRed
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = Formatters.rupiah(tx.totalPaid),
                                                fontFamily = MonoFontFamily,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (tx.voided) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = PaymentMethod.fromRaw(tx.paymentMethod).label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { onShowReceipt(tx) },
                                                modifier = Modifier.height(40.dp)
                                            ) {
                                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Struk/PDF")
                                            }
                                            // Staff CANNOT delete; only Void with Owner PIN!
                                            if (!tx.voided) {
                                                OutlinedButton(
                                                    onClick = {
                                                        txPendingVoid = tx
                                                        voidReason = ""
                                                    },
                                                    modifier = Modifier
                                                        .height(40.dp)
                                                        .testTag("void_tx_button_${tx.id}")
                                                ) {
                                                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusRed)
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Void", color = StatusRed)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                // Petty Cash & Setoran Kas Kos
                var selectedPropertyId by remember(lockedBranchId) {
                    mutableStateOf(lockedBranchId ?: PropertyCatalog.PROPERTY_PULOSARI)
                }
                var entryType by remember(selectedPropertyId) {
                    mutableStateOf(PettyCashType.PETTY_CASH_OUT)
                }
                var category by remember { mutableStateOf("Kebersihan & Operasional") }
                var description by remember { mutableStateOf("") }
                var amountText by remember { mutableStateOf("") }
                var formError by remember { mutableStateOf<String?>(null) }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Catat Petty Cash / Setoran Kas Kos", style = MaterialTheme.typography.titleMedium)
                                }

                                if (lockedBranchId == null) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PropertyCatalog.branches.forEach { branch ->
                                            FilterChip(
                                                selected = selectedPropertyId == branch.id,
                                                onClick = { selectedPropertyId = branch.id },
                                                label = { Text(branch.name) }
                                            )
                                        }
                                    }
                                }

                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = entryType == PettyCashType.PETTY_CASH_OUT,
                                        onClick = { entryType = PettyCashType.PETTY_CASH_OUT },
                                        label = { Text("Petty Cash Keluar") }
                                    )
                                    if (selectedPropertyId == PropertyCatalog.PROPERTY_IJEN || lockedBranchId == null) {
                                        FilterChip(
                                            selected = entryType == PettyCashType.SETORAN_KAS_KOS,
                                            onClick = {
                                                entryType = PettyCashType.SETORAN_KAS_KOS
                                                selectedPropertyId = PropertyCatalog.PROPERTY_IJEN
                                                category = "Setoran Kas Kos Ijen"
                                            },
                                            label = { Text("Setoran Kas Kos") }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = category,
                                    onValueChange = { category = it },
                                    label = { Text("Kategori") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = description,
                                    onValueChange = { description = it; formError = null },
                                    label = { Text("Keterangan (mis: Beli galon / Setor kas kos ke Owner)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = amountText,
                                    onValueChange = { if (it.all(Char::isDigit)) { amountText = it; formError = null } },
                                    label = { Text("Nominal (Rp)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (formError != null) {
                                    Text(formError!!, color = StatusRed, style = MaterialTheme.typography.bodySmall)
                                }

                                Button(
                                    onClick = {
                                        val amt = amountText.toLongOrNull() ?: 0L
                                        if (description.isBlank()) {
                                            formError = "Keterangan wajib diisi."
                                        } else if (amt <= 0L) {
                                            formError = "Nominal harus lebih dari 0."
                                        } else {
                                            onAddPettyCash(selectedPropertyId, entryType, category, description, amt)
                                            description = ""
                                            amountText = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("submit_petty_cash_button")
                                ) {
                                    Text("Simpan Catatan Kas")
                                }
                            }
                        }
                    }

                    items(visiblePettyCash, key = { it.id }) { entry ->
                        val branch = PropertyCatalog.branchById(entry.propertyId)
                        val isSetoran = entry.entryType == PettyCashType.SETORAN_KAS_KOS.name
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${branch.name} • ${PettyCashType.fromRaw(entry.entryType).label}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSetoran) StatusGreen else StatusAmber
                                    )
                                    Text(entry.description, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${Formatters.formatDateTime(entry.clientCreatedAtMillis)} • ${entry.staffName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = Formatters.rupiah(entry.amount),
                                    fontFamily = MonoFontFamily,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                // Oper Shift / Staf Pengganti (Staff only)
                val staffSession = roleSession as? ActiveRoleSession.Staff
                if (staffSession != null) {
                    val branchId = staffSession.staff.assignedPropertyId
                    val cashSales = visibleTransactions
                        .filter { !it.transaction.voided && it.transaction.paymentMethod == PaymentMethod.TUNAI.name }
                        .sumOf { it.transaction.totalPaid }
                    val cashOut = visiblePettyCash.sumOf { it.amount }
                    val expectedCash = (cashSales - cashOut).coerceAtLeast(0L)

                    val eligibleReplacements = staffList.filter {
                        it.active && it.id != staffSession.staff.id
                    }

                    var selectedReplacement by remember(eligibleReplacements) {
                        mutableStateOf(eligibleReplacements.firstOrNull())
                    }
                    var actualCashText by remember(expectedCash) { mutableStateOf(expectedCash.toString()) }
                    var incomingPin by remember { mutableStateOf("") }
                    var handoverNotes by remember { mutableStateOf("") }
                    var handoverError by remember { mutableStateOf<String?>(null) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Oper Shift / Staf Pengganti", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Petugas saat ini: ${staffSession.staff.name} (${PropertyCatalog.branchById(branchId).name}). Selisih uang tunai laci otomatis tercatat di Audit Log Owner.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Kas Sistem (Laci)", style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            Formatters.rupiah(expectedCash),
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = actualCashText,
                                    onValueChange = { if (it.all(Char::isDigit)) actualCashText = it },
                                    label = { Text("Uang Tunai Fisik di Laci (Rp)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text("Pilih Staf Pengganti / Shift Berikutnya:", style = MaterialTheme.typography.labelLarge)
                                if (eligibleReplacements.isEmpty()) {
                                    Text(
                                        "Belum ada akun staf aktif lain. Minta Owner menambahkan akun staf cadangan di menu Staf.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusAmber
                                    )
                                } else {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        eligibleReplacements.forEach { candidate ->
                                            FilterChip(
                                                selected = selectedReplacement?.id == candidate.id,
                                                onClick = { selectedReplacement = candidate; handoverError = null },
                                                label = { Text(candidate.name) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = incomingPin,
                                        onValueChange = {
                                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                                incomingPin = it
                                                handoverError = null
                                            }
                                        },
                                        label = { Text("PIN 4-Digit ${selectedReplacement?.name ?: "Pengganti"}") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                OutlinedTextField(
                                    value = handoverNotes,
                                    onValueChange = { handoverNotes = it },
                                    label = { Text("Catatan Serah Terima Shift") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (handoverError != null) {
                                    Text(handoverError!!, color = StatusRed, style = MaterialTheme.typography.bodySmall)
                                }

                                Button(
                                    onClick = {
                                        val target = selectedReplacement
                                        if (target == null) {
                                            handoverError = "Pilih staf pengganti terlebih dahulu."
                                            return@Button
                                        }
                                        val actual = actualCashText.toLongOrNull() ?: 0L
                                        val err = onPerformShiftHandover(target, incomingPin, expectedCash, actual, handoverNotes)
                                        if (err != null) {
                                            handoverError = err
                                        } else {
                                            incomingPin = ""
                                            handoverNotes = ""
                                        }
                                    },
                                    enabled = eligibleReplacements.isNotEmpty(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("submit_shift_handover_button")
                                ) {
                                    Text("Selesaikan Oper Shift")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Void Reason Dialog
    txPendingVoid?.let { targetTx ->
        AlertDialog(
            onDismissRequest = { txPendingVoid = null },
            title = { Text("Batalkan Transaksi (Void)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Nota ${targetTx.receiptNumber} (${Formatters.rupiah(targetTx.totalPaid)}) tidak akan dihapus dari database, melainkan ditandai VOID di Audit Log.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = voidReason,
                        onValueChange = { voidReason = it },
                        label = { Text("Alasan Void (wajib)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (voidReason.isBlank()) return@Button
                        if (roleSession is ActiveRoleSession.Staff) {
                            showOwnerPinForVoid = true
                        } else {
                            onVoidTransaction(targetTx, voidReason)
                            txPendingVoid = null
                        }
                    }
                ) {
                    Text(if (roleSession is ActiveRoleSession.Staff) "Lanjut Otorisasi Owner" else "Konfirmasi Void")
                }
            },
            dismissButton = {
                TextButton(onClick = { txPendingVoid = null }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showOwnerPinForVoid && txPendingVoid != null) {
        val targetTx = txPendingVoid!!
        OwnerPinAuthDialog(
            title = "PIN Owner untuk Void",
            subtitle = "Pembatalan nota ${targetTx.receiptNumber} oleh Staf wajib memasukkan PIN Owner.",
            onVerifyPin = onVerifyOwnerPin,
            onAuthorized = {
                showOwnerPinForVoid = false
                onVoidTransaction(targetTx, voidReason)
                txPendingVoid = null
            },
            onDismiss = { showOwnerPinForVoid = false }
        )
    }
}
