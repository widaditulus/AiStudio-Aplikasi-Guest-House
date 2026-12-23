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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PriceChange
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLogEntry
import com.example.data.model.FinancialSummary
import com.example.data.model.PettyCashEntry
import com.example.data.model.PropertyCatalog
import com.example.data.model.RoomEntity
import com.example.data.model.StaffMember
import com.example.data.model.SyncedTransaction
import com.example.data.model.Workspace
import com.example.printing.CsvExportManager
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusBlue
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import com.example.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnerManagementScreen(
    workspace: Workspace,
    rooms: List<RoomEntity>,
    staffList: List<StaffMember>,
    transactions: List<SyncedTransaction>,
    pettyCash: List<PettyCashEntry>,
    auditLogs: List<AuditLogEntry>,
    financialSummary: FinancialSummary,
    onSyncDeviceAccess: () -> Unit,
    onUpdateSingleRoomRate: (RoomEntity, Long, Long) -> Unit,
    onUpdateBulkRoomRate: (String, String, Long, Long) -> Unit,
    onAddStaff: (String, String, String, String) -> Unit,
    onEditStaff: (StaffMember, String, String, String, String) -> Unit,
    onSetStaffActive: (StaffMember, Boolean) -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Keuangan, 1=Harga, 2=Staf, 3=Audit Log
    var exportStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            listOf("Keuangan", "Harga", "Staf", "Audit").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 4)
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }

        when (activeTab) {
            0 -> {
                // Owner Financial Summary + CSV Export (no Google Drive!)
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "KEUNTUNGAN BERSIH OWNER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                )
                                Text(
                                    text = Formatters.rupiah(financialSummary.netProfitOwner),
                                    fontFamily = MonoFontFamily,
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Text(
                                    "Gross dikurangi QRIS MDR (0,7%), Pajak PB1 (10% Penginapan), dan Petty Cash.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Rincian Laba & Potongan", style = MaterialTheme.typography.titleMedium)
                                FinanceRow("Pendapatan Kotor (Gross)", financialSummary.grossRevenue, StatusBlue)
                                FinanceRow("Potongan QRIS MDR (0,7%)", -financialSummary.qrisMdrTotal, StatusAmber)
                                FinanceRow("Alokasi Pajak Hotel PB1 (10%)", -financialSummary.pb1TaxTotal, StatusAmber)
                                FinanceRow("Petty Cash Cabang", -financialSummary.pettyCashTotal, StatusRed)
                                HorizontalDivider()
                                FinanceRow("Keuntungan Bersih Owner", financialSummary.netProfitOwner, StatusGreen, bold = true)
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Pemisahan Posisi Kas & Rekening", style = MaterialTheme.typography.titleMedium)
                                FinanceRow("Uang Tunai di Laci Staf", financialSummary.cashInStaffDrawer, MaterialTheme.colorScheme.onSurface)
                                FinanceRow("QRIS & Transfer (+ Setoran Kas Kos)", financialSummary.qrisAndTransferInOwnerBank, StatusGreen)
                                FinanceRow("Setoran Kas Kos Ijen Terkumpul", financialSummary.kosDepositHandoverTotal, StatusBlue)
                                FinanceRow("Deposit Penghuni Kos Ditahan", financialSummary.activeDepositHeld, MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    item {
                        if (exportStatus != null) {
                            Text(exportStatus!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Button(
                            onClick = {
                                CsvExportManager.exportFinancialReportCsv(
                                    context = context,
                                    transactions = transactions,
                                    pettyCash = pettyCash,
                                    summary = financialSummary
                                ).onSuccess {
                                    exportStatus = "Laporan .CSV siap dibagikan."
                                }.onFailure { err ->
                                    exportStatus = "Gagal ekspor CSV: ${err.localizedMessage}"
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("export_csv_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Ekspor Laporan Keuangan (.CSV)")
                        }
                    }
                }
            }

            1 -> {
                // Room Pricing: Bulk by Type OR Single Room
                var pricingMode by remember { mutableIntStateOf(0) } // 0 = Massal, 1 = Satuan
                var editingRoom by remember { mutableStateOf<RoomEntity?>(null) }
                var editingBulkType by remember { mutableStateOf<Pair<String, String>?>(null) }

                val roomTypeGroups = remember(rooms) {
                    rooms.groupBy { it.propertyId to it.roomType }
                        .entries
                        .sortedBy { it.key.first }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = pricingMode == 0,
                                onClick = { pricingMode = 0 },
                                label = { Text("Ubah Massal per Tipe") }
                            )
                            FilterChip(
                                selected = pricingMode == 1,
                                onClick = { pricingMode = 1 },
                                label = { Text("Ubah Satuan (${rooms.size} Kamar)") }
                            )
                        }
                    }

                    if (pricingMode == 0) {
                        items(roomTypeGroups, key = { "${it.key.first}_${it.key.second}" }) { (keyPair, groupRooms) ->
                            val branch = PropertyCatalog.branchById(keyPair.first)
                            val sample = groupRooms.first()
                            val isKos = branch.id == PropertyCatalog.PROPERTY_IJEN

                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${branch.name} • ${keyPair.second}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${groupRooms.size} Kamar",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (isKos) {
                                                "Bulanan: ${Formatters.rupiah(sample.nightlyOrMonthlyRate)} • Mingguan: ${Formatters.rupiah(sample.transitOrWeeklyRate)}"
                                            } else {
                                                "Harian: ${Formatters.rupiah(sample.nightlyOrMonthlyRate)} • Transit 6J: ${Formatters.rupiah(sample.transitOrWeeklyRate)}"
                                            },
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    OutlinedButton(onClick = { editingBulkType = keyPair }) {
                                        Icon(Icons.Filled.PriceChange, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Ubah")
                                    }
                                }
                            }
                        }
                    } else {
                        items(rooms, key = { it.id }) { room ->
                            val branch = PropertyCatalog.branchById(room.propertyId)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${room.roomNumber} • ${branch.name} (${room.roomType})",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            "Utama: ${Formatters.rupiah(room.nightlyOrMonthlyRate)} | Sekunder: ${Formatters.rupiah(room.transitOrWeeklyRate)}",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    OutlinedButton(onClick = { editingRoom = room }) {
                                        Text("Edit")
                                    }
                                }
                            }
                        }
                    }
                }

                editingRoom?.let { room ->
                    RateEditDialog(
                        title = "Ubah Tarif Kamar ${room.roomNumber}",
                        isKos = room.propertyId == PropertyCatalog.PROPERTY_IJEN,
                        initialPrimary = room.nightlyOrMonthlyRate,
                        initialSecondary = room.transitOrWeeklyRate,
                        onConfirm = { p, s ->
                            onUpdateSingleRoomRate(room, p, s)
                            editingRoom = null
                        },
                        onDismiss = { editingRoom = null }
                    )
                }

                editingBulkType?.let { pair ->
                    val sample = rooms.firstOrNull { it.propertyId == pair.first && it.roomType == pair.second }
                    if (sample != null) {
                        RateEditDialog(
                            title = "Ubah Massal: ${pair.second}",
                            isKos = pair.first == PropertyCatalog.PROPERTY_IJEN,
                            initialPrimary = sample.nightlyOrMonthlyRate,
                            initialSecondary = sample.transitOrWeeklyRate,
                            onConfirm = { p, s ->
                                onUpdateBulkRoomRate(pair.first, pair.second, p, s)
                                editingBulkType = null
                            },
                            onDismiss = { editingBulkType = null }
                        )
                    }
                }
            }

            2 -> {
                // Staff Management + Resign Handling + Multi-Device Sync
                var showAddStaffDialog by remember { mutableStateOf(false) }
                var editingStaff by remember { mutableStateOf<StaffMember?>(null) }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Kode Undangan 3 HP Staf", style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            workspace.inviteCode,
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        "${workspace.memberUids.size} Perangkat",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                Text(
                                    "Jika HP Staf baru saja bergabung menggunakan kode undangan, ketuk Sinkronkan agar 53 kamar langsung muncul di perangkat tersebut.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedButton(
                                    onClick = onSyncDeviceAccess,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sinkronkan Akses Perangkat Cabang")
                                }
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = { showAddStaffDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("add_staff_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("+ Tambah Staf Baru / Pengganti")
                        }
                    }

                    items(staffList, key = { it.id }) { staff ->
                        val branch = PropertyCatalog.branchById(staff.assignedPropertyId)
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (staff.active) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                }
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(staff.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${branch.name} • ${staff.shiftName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "PIN: ${staff.pinCode}",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    Surface(
                                        color = if (staff.active) StatusGreenContainer else StatusRedContainer,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = if (staff.active) "Aktif" else "Nonaktif (Resign)",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (staff.active) StatusGreen else StatusRed,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { editingStaff = staff },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit / Reset PIN")
                                    }
                                    if (staff.active) {
                                        OutlinedButton(
                                            onClick = { onSetStaffActive(staff, false) },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRed),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("deactivate_staff_${staff.id}")
                                        ) {
                                            Icon(Icons.Filled.PersonOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Nonaktifkan")
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onSetStaffActive(staff, true) },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusGreen),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.PersonOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Aktifkan")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showAddStaffDialog) {
                    StaffEditorDialog(
                        title = "Tambah Staf Baru",
                        initialName = "",
                        initialPin = "",
                        initialPropertyId = PropertyCatalog.PROPERTY_PULOSARI,
                        initialShift = "Shift Pagi",
                        onConfirm = { name, pin, prop, shift ->
                            onAddStaff(name, pin, prop, shift)
                            showAddStaffDialog = false
                        },
                        onDismiss = { showAddStaffDialog = false }
                    )
                }

                editingStaff?.let { staff ->
                    StaffEditorDialog(
                        title = "Edit Profil Staf",
                        initialName = staff.name,
                        initialPin = staff.pinCode,
                        initialPropertyId = staff.assignedPropertyId,
                        initialShift = staff.shiftName,
                        onConfirm = { name, pin, prop, shift ->
                            onEditStaff(staff, name, pin, prop, shift)
                            editingStaff = null
                        },
                        onDismiss = { editingStaff = null }
                    )
                }
            }

            3 -> {
                // Exclusive Owner Audit Log
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(auditLogs, key = { it.id }) { log ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${log.actionType} • ${log.actorName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (log.offlineQueued) {
                                        Surface(color = StatusAmberContainer, shape = RoundedCornerShape(4.dp)) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(Icons.Filled.CloudOff, contentDescription = null, modifier = Modifier.size(11.dp), tint = StatusAmber)
                                                Text("Offline Sync", style = MaterialTheme.typography.labelSmall, color = StatusAmber)
                                            }
                                        }
                                    }
                                }
                                Text(log.summary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "${Formatters.formatDateTime(log.clientTimestampMillis)} • Target: ${log.targetRef}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceRow(
    label: String,
    amount: Long,
    valueColor: androidx.compose.ui.graphics.Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = Formatters.rupiah(amount),
            fontFamily = MonoFontFamily,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun RateEditDialog(
    title: String,
    isKos: Boolean,
    initialPrimary: Long,
    initialSecondary: Long,
    onConfirm: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var primaryText by remember { mutableStateOf(initialPrimary.toString()) }
    var secondaryText by remember { mutableStateOf(initialSecondary.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = primaryText,
                    onValueChange = { if (it.all(Char::isDigit)) primaryText = it },
                    label = { Text(if (isKos) "Tarif Bulanan (Rp)" else "Tarif Harian / Malam (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = secondaryText,
                    onValueChange = { if (it.all(Char::isDigit)) secondaryText = it },
                    label = { Text(if (isKos) "Tarif Mingguan (Rp)" else "Tarif Transit 6 Jam (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val p = primaryText.toLongOrNull() ?: initialPrimary
                val s = secondaryText.toLongOrNull() ?: initialSecondary
                onConfirm(p, s)
            }) {
                Text("Simpan Tarif")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffEditorDialog(
    title: String,
    initialName: String,
    initialPin: String,
    initialPropertyId: String,
    initialShift: String,
    onConfirm: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var pin by remember { mutableStateOf(initialPin) }
    var propId by remember { mutableStateOf(initialPropertyId) }
    var shift by remember { mutableStateOf(initialShift) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorText = null },
                    label = { Text("Nama Lengkap Staf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 6 && it.all(Char::isDigit)) {
                            pin = it
                            errorText = null
                        }
                    },
                    label = { Text("PIN 4-Digit") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Penempatan Cabang:", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PropertyCatalog.branches.forEach { branch ->
                        FilterChip(
                            selected = propId == branch.id,
                            onClick = { propId = branch.id },
                            label = { Text(branch.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = shift,
                    onValueChange = { shift = it },
                    label = { Text("Jadwal Shift") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText != null) {
                    Text(errorText!!, color = StatusRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    errorText = "Nama staf wajib diisi."
                } else if (pin.length < 4) {
                    errorText = "PIN minimal 4 digit angka."
                } else {
                    onConfirm(name, pin, propId, shift)
                }
            }) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
