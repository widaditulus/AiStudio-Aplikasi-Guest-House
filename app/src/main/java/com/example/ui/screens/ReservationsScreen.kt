package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ActiveRoleSession
import com.example.data.model.BookingChannel
import com.example.data.model.PackageType
import com.example.data.model.PaymentMethod
import com.example.data.model.PropertyCatalog
import com.example.data.model.PropertyType
import com.example.data.model.ReservationStatus
import com.example.data.model.RoomEntity
import com.example.data.model.RoomReservation
import com.example.data.model.RoomStatus
import com.example.data.model.RoomTransaction
import com.example.data.model.SyncedTransaction
import com.example.data.model.TxType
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
import com.example.util.Formatters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationsScreen(
    reservations: List<RoomReservation>,
    rooms: List<RoomEntity>,
    transactions: List<SyncedTransaction>,
    roleSession: ActiveRoleSession,
    onCheckConflict: (RoomEntity, Long, PackageType, Int) -> String?,
    onCreateReservation: (
        room: RoomEntity,
        packageType: PackageType,
        durationCount: Int,
        bookingChannel: BookingChannel,
        guestName: String,
        guestPhone: String,
        checkInDateMillis: Long,
        downPaymentAmount: Long,
        downPaymentMethod: PaymentMethod,
        notes: String
    ) -> Unit,
    onCheckInFromReservation: (
        room: RoomEntity,
        reservation: RoomReservation,
        paymentMethod: PaymentMethod,
        ktpUri: Uri?
    ) -> Unit,
    onUpdateReservationStatus: (RoomReservation, ReservationStatus, String) -> Unit,
    onShowDpReceipt: (RoomTransaction) -> Unit
) {
    val context = LocalContext.current
    val isOwner = roleSession is ActiveRoleSession.Owner
    val lockedBranchId = (roleSession as? ActiveRoleSession.Staff)?.staff?.assignedPropertyId

    var selectedBranchFilter by remember(lockedBranchId) {
        mutableStateOf(lockedBranchId ?: "ALL")
    }
    var statusFilter by remember { mutableStateOf("ACTIVE") } // ACTIVE, TODAY, UPCOMING, HISTORY
    var showCreateSheet by remember { mutableStateOf(false) }
    var reservationForCheckIn by remember { mutableStateOf<RoomReservation?>(null) }
    var reservationPendingCancel by remember { mutableStateOf<RoomReservation?>(null) }

    val branchScoped = remember(reservations, selectedBranchFilter, lockedBranchId) {
        val eff = lockedBranchId ?: selectedBranchFilter
        if (eff == "ALL") reservations else reservations.filter { it.propertyId == eff }
    }

    val endToday = remember { Formatters.endOfLocalDayMillis() }
    val activeList = remember(branchScoped) {
        branchScoped.filter { it.status == ReservationStatus.TERJADWAL.name }
    }
    val todayCount = remember(activeList, endToday) {
        activeList.count { it.checkInDateMillis <= endToday }
    }
    val upcomingCount = remember(activeList, endToday) {
        activeList.count { it.checkInDateMillis > endToday }
    }

    val visibleReservations = remember(branchScoped, statusFilter, endToday) {
        when (statusFilter) {
            "TODAY" -> branchScoped.filter {
                it.status == ReservationStatus.TERJADWAL.name && it.checkInDateMillis <= endToday
            }
            "UPCOMING" -> branchScoped.filter {
                it.status == ReservationStatus.TERJADWAL.name && it.checkInDateMillis > endToday
            }
            "HISTORY" -> branchScoped.filter {
                it.status != ReservationStatus.TERJADWAL.name
            }.sortedByDescending { it.checkInDateMillis }
            else -> branchScoped.filter { it.status == ReservationStatus.TERJADWAL.name }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isOwner) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedBranchFilter == "ALL",
                                onClick = { selectedBranchFilter = "ALL" },
                                label = { Text("Semua Cabang (${reservations.count { it.status == ReservationStatus.TERJADWAL.name }})") }
                            )
                        }
                        items(PropertyCatalog.branches) { branch ->
                            val cnt = reservations.count {
                                it.propertyId == branch.id && it.status == ReservationStatus.TERJADWAL.name
                            }
                            FilterChip(
                                selected = selectedBranchFilter == branch.id,
                                onClick = { selectedBranchFilter = branch.id },
                                label = { Text("${branch.name} ($cnt)") }
                            )
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = statusFilter == "ACTIVE",
                            onClick = { statusFilter = "ACTIVE" },
                            label = { Text("Terjadwal (${activeList.size})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = statusFilter == "TODAY",
                            onClick = { statusFilter = "TODAY" },
                            label = { Text("Masuk Hari Ini ($todayCount)") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = statusFilter == "UPCOMING",
                            onClick = { statusFilter = "UPCOMING" },
                            label = { Text("Tanggal Mendatang ($upcomingCount)") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = statusFilter == "HISTORY",
                            onClick = { statusFilter = "HISTORY" },
                            label = { Text("Riwayat / Batal") }
                        )
                    }
                }
            }

            if (visibleReservations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.EventAvailable,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            "Belum ada reservasi pada filter ini",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Catat booking tamu dari telepon atau WhatsApp untuk tanggal tertentu agar kamar aman dari double-booking.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { showCreateSheet = true },
                            modifier = Modifier.testTag("empty_add_reservation_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Catat Reservasi Baru")
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleReservations, key = { it.id }) { reservation ->
                        val dpTx = transactions.firstOrNull { it.transaction.id == reservation.dpTransactionId }?.transaction
                        val targetRoom = rooms.firstOrNull { it.id == reservation.roomId }
                        ReservationCard(
                            reservation = reservation,
                            room = targetRoom,
                            isDueToday = reservation.status == ReservationStatus.TERJADWAL.name &&
                                reservation.checkInDateMillis <= endToday,
                            onCheckIn = { reservationForCheckIn = reservation },
                            onSendWaConfirmation = {
                                Formatters.openWhatsAppReservationConfirmation(context, reservation)
                            },
                            onShowDpReceipt = dpTx?.let { tx -> { onShowDpReceipt(tx) } },
                            onCancelOrNoShow = { reservationPendingCancel = reservation }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_reservation_fab")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Catat Reservasi")
                Text("Reservasi", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showCreateSheet) {
        CreateReservationBottomSheet(
            rooms = rooms,
            lockedBranchId = lockedBranchId,
            initialRoom = null,
            onCheckConflict = onCheckConflict,
            onDismiss = { showCreateSheet = false },
            onSubmit = { room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes ->
                onCreateReservation(
                    room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes
                )
                showCreateSheet = false
            }
        )
    }

    reservationForCheckIn?.let { rsv ->
        val room = rooms.firstOrNull { it.id == rsv.roomId }
        if (room != null) {
            ReservationCheckInDialog(
                reservation = rsv,
                room = room,
                onDismiss = { reservationForCheckIn = null },
                onConfirm = { payMethod, ktpUri ->
                    onCheckInFromReservation(room, rsv, payMethod, ktpUri)
                    reservationForCheckIn = null
                }
            )
        }
    }

    reservationPendingCancel?.let { rsv ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reservationPendingCancel = null },
            title = { Text("Ubah Status Reservasi ${rsv.reservationCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Tamu: ${rsv.guestName} • Kamar ${rsv.roomNumber}. Pilih status pembatalan di bawah ini (riwayat tercatat di Audit Log Owner).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan / Catatan (opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        onUpdateReservationStatus(rsv, ReservationStatus.NO_SHOW, reason)
                        reservationPendingCancel = null
                    }) {
                        Text("Tidak Datang", color = StatusAmber)
                    }
                    Button(
                        onClick = {
                            onUpdateReservationStatus(rsv, ReservationStatus.DIBATALKAN, reason)
                            reservationPendingCancel = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                    ) {
                        Text("Batalkan")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { reservationPendingCancel = null }) {
                    Text("Kembali")
                }
            }
        )
    }
}

@Composable
private fun ReservationCard(
    reservation: RoomReservation,
    room: RoomEntity?,
    isDueToday: Boolean,
    onCheckIn: () -> Unit,
    onSendWaConfirmation: () -> Unit,
    onShowDpReceipt: (() -> Unit)?,
    onCancelOrNoShow: () -> Unit
) {
    val branch = PropertyCatalog.branchById(reservation.propertyId)
    val channel = BookingChannel.fromRaw(reservation.bookingChannel)
    val status = ReservationStatus.fromRaw(reservation.status)
    val remaining = (reservation.estimatedTotal - reservation.downPaymentAmount).coerceAtLeast(0L)

    val (statusBg, statusFg) = when (status) {
        ReservationStatus.TERJADWAL -> if (isDueToday) StatusAmberContainer to StatusAmber else StatusPurpleContainer to StatusPurple
        ReservationStatus.CHECKED_IN -> StatusGreenContainer to StatusGreen
        ReservationStatus.DIBATALKAN -> StatusRedContainer to StatusRed
        ReservationStatus.NO_SHOW -> StatusAmberContainer to StatusAmber
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            1.dp,
            if (isDueToday) StatusAmber.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = reservation.reservationCode,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = StatusBlueContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (channel == BookingChannel.TELEPON) Icons.Filled.Call else Icons.Filled.Chat,
                                contentDescription = null,
                                tint = StatusBlue,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = channel.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = if (isDueToday) "Masuk Hari Ini" else status.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${reservation.guestName} • Kamar ${reservation.roomNumber} (${branch.name})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${reservation.roomType} • ${PackageType.fromRaw(reservation.packageType).label} (${reservation.durationCount}x)${if (reservation.guestPhone.isNotBlank()) " • ${reservation.guestPhone}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Jadwal Check-In", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Formatters.formatDateTime(reservation.checkInDateMillis),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Rencana Check-Out", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            Formatters.formatDateTime(reservation.checkOutDateMillis),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (reservation.downPaymentAmount > 0L) {
                                "DP: ${Formatters.rupiah(reservation.downPaymentAmount)}"
                            } else {
                                "Belum DP (Bayar di Lokasi)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (reservation.downPaymentAmount > 0L) StatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Sisa: ${Formatters.rupiah(remaining)}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (reservation.notes.isNotBlank()) {
                Text(
                    text = "Catatan: ${reservation.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (status == ReservationStatus.TERJADWAL) {
                val roomOccupiedNow = room != null &&
                    room.currentGuestName.isNotBlank() &&
                    room.status != RoomStatus.KOTOR.name
                val roomDirtyNow = room?.status == RoomStatus.KOTOR.name

                if (roomDirtyNow || roomOccupiedNow) {
                    Text(
                        text = if (roomDirtyNow) "Kamar ${reservation.roomNumber} berstatus Kotor — tandai Siap Huni di Papan Kamar sebelum Check-In."
                        else "Kamar ${reservation.roomNumber} masih ditempati ${room?.currentGuestName} — Check-Out dulu sebelum tamu ini masuk.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusAmber
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCheckIn,
                        enabled = !roomOccupiedNow && !roomDirtyNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("checkin_reservation_${reservation.id}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Check-In")
                    }
                    OutlinedButton(
                        onClick = onSendWaConfirmation,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusGreen),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kirim WA")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onShowDpReceipt != null) {
                        OutlinedButton(
                            onClick = onShowDpReceipt,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Struk DP")
                        }
                    }
                    TextButton(
                        onClick = onCancelOrNoShow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusRed)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Batalkan / No-Show", color = StatusRed)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateReservationBottomSheet(
    rooms: List<RoomEntity>,
    lockedBranchId: String?,
    initialRoom: RoomEntity?,
    onCheckConflict: (RoomEntity, Long, PackageType, Int) -> String?,
    onDismiss: () -> Unit,
    onSubmit: (
        room: RoomEntity,
        packageType: PackageType,
        durationCount: Int,
        bookingChannel: BookingChannel,
        guestName: String,
        guestPhone: String,
        checkInDateMillis: Long,
        downPaymentAmount: Long,
        downPaymentMethod: PaymentMethod,
        notes: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedPropertyId by remember(initialRoom, lockedBranchId) {
        mutableStateOf(initialRoom?.propertyId ?: lockedBranchId ?: PropertyCatalog.PROPERTY_PULOSARI)
    }
    val branchRooms = remember(rooms, selectedPropertyId) {
        rooms.filter { it.propertyId == selectedPropertyId }
    }
    var selectedRoomId by remember(initialRoom, branchRooms) {
        mutableStateOf(initialRoom?.id ?: branchRooms.firstOrNull()?.id.orEmpty())
    }
    val selectedRoom = remember(branchRooms, selectedRoomId, initialRoom) {
        branchRooms.firstOrNull { it.id == selectedRoomId } ?: initialRoom ?: branchRooms.firstOrNull()
    }

    val isKos = selectedPropertyId == PropertyCatalog.PROPERTY_IJEN
    var selectedPackage by remember(selectedPropertyId) {
        mutableStateOf(if (isKos) PackageType.BULANAN else PackageType.HARIAN)
    }
    var durationCount by remember { mutableIntStateOf(1) }

    // Default date: tomorrow 14:00 local
    val defaultTomorrowUtc = remember {
        Formatters.localDateToUtcMidnight(System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
    }
    var selectedUtcDateMillis by remember { mutableLongStateOf(defaultTomorrowUtc) }
    var checkInHour by remember { mutableIntStateOf(14) }
    var showDatePicker by remember { mutableStateOf(false) }

    val checkInDateMillis = remember(selectedUtcDateMillis, checkInHour) {
        Formatters.combineUtcDateWithLocalHour(selectedUtcDateMillis, checkInHour, 0)
    }

    var bookingChannel by remember { mutableStateOf(BookingChannel.WHATSAPP) }
    var guestName by remember { mutableStateOf("") }
    var guestPhone by remember { mutableStateOf("") }
    var downPaymentText by remember { mutableStateOf("0") }
    var downPaymentMethod by remember { mutableStateOf(PaymentMethod.TRANSFER) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val conflictMessage = remember(selectedRoom, checkInDateMillis, selectedPackage, durationCount) {
        selectedRoom?.let { onCheckConflict(it, checkInDateMillis, selectedPackage, durationCount) }
    }

    BackHandler { onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_reservation_sheet_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup")
                    }
                    Column {
                        Text("Catat Reservasi (Tlp / Pesan)", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Booking kamar untuk tanggal tertentu",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider()

            // Sumber Booking
            Text("Sumber Reservasi", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BookingChannel.entries.forEach { channel ->
                    FilterChip(
                        selected = bookingChannel == channel,
                        onClick = { bookingChannel = channel },
                        label = { Text(channel.label) }
                    )
                }
            }

            // Tanggal & Jam Check-In
            Text("Tanggal & Jam Rencana Check-In", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val todayUtc = Formatters.localDateToUtcMidnight(System.currentTimeMillis())
                val tomorrowUtc = Formatters.localDateToUtcMidnight(System.currentTimeMillis() + 86400000L)
                val dayAfterUtc = Formatters.localDateToUtcMidnight(System.currentTimeMillis() + 2 * 86400000L)
                FilterChip(
                    selected = selectedUtcDateMillis == todayUtc,
                    onClick = { selectedUtcDateMillis = todayUtc },
                    label = { Text("Hari Ini") }
                )
                FilterChip(
                    selected = selectedUtcDateMillis == tomorrowUtc,
                    onClick = { selectedUtcDateMillis = tomorrowUtc },
                    label = { Text("Besok") }
                )
                FilterChip(
                    selected = selectedUtcDateMillis == dayAfterUtc,
                    onClick = { selectedUtcDateMillis = dayAfterUtc },
                    label = { Text("Lusa") }
                )
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.testTag("pick_reservation_date_button")
                ) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(Formatters.formatShortDate(checkInDateMillis))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Jam:", style = MaterialTheme.typography.labelMedium)
                listOf(10, 14, 18, 20).forEach { hr ->
                    FilterChip(
                        selected = checkInHour == hr,
                        onClick = { checkInHour = hr },
                        label = { Text(String.format(Locale.US, "%02d:00", hr)) }
                    )
                }
            }

            // Cabang & Kamar (if not locked to initialRoom)
            if (initialRoom == null) {
                if (lockedBranchId == null) {
                    Text("Pilih Properti", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PropertyCatalog.branches.forEach { branch ->
                            FilterChip(
                                selected = selectedPropertyId == branch.id,
                                onClick = {
                                    selectedPropertyId = branch.id
                                    selectedRoomId = rooms.firstOrNull { it.propertyId == branch.id }?.id.orEmpty()
                                },
                                label = { Text(branch.name) }
                            )
                        }
                    }
                }

                Text("Pilih Kamar (${PropertyCatalog.branchById(selectedPropertyId).name})", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(branchRooms, key = { it.id }) { room ->
                        val hasConflict = onCheckConflict(room, checkInDateMillis, selectedPackage, durationCount) != null
                        val isSelected = selectedRoom?.id == room.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedRoomId = room.id; formError = null },
                            label = {
                                Text(
                                    if (hasConflict) "${room.roomNumber} (Bentrok)" else room.roomNumber
                                )
                            }
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Kamar dipilih: ${initialRoom.roomNumber} (${initialRoom.roomType}) • ${PropertyCatalog.branchById(initialRoom.propertyId).name}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (conflictMessage != null) {
                Surface(
                    color = StatusRedContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusRed, modifier = Modifier.size(18.dp))
                        Text(conflictMessage, style = MaterialTheme.typography.bodySmall, color = StatusRed)
                    }
                }
            }

            // Paket & Durasi
            val pkgOptions = if (isKos) listOf(PackageType.BULANAN, PackageType.MINGGUAN)
            else listOf(PackageType.HARIAN, PackageType.TRANSIT_6H)

            if (selectedRoom != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pkgOptions.forEach { pkg ->
                        val rate = if (pkg == PackageType.HARIAN || pkg == PackageType.BULANAN) {
                            selectedRoom.nightlyOrMonthlyRate
                        } else {
                            selectedRoom.transitOrWeeklyRate
                        }
                        FilterChip(
                            selected = selectedPackage == pkg,
                            onClick = { selectedPackage = pkg },
                            label = { Text("${pkg.label} (${Formatters.rupiah(rate)})") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (selectedPackage) {
                            PackageType.HARIAN -> "Jumlah Malam"
                            PackageType.TRANSIT_6H -> "Jumlah Sesi (6 Jam)"
                            PackageType.BULANAN -> "Jumlah Bulan"
                            PackageType.MINGGUAN -> "Jumlah Minggu"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (durationCount > 1) durationCount-- }) {
                            Icon(Icons.Filled.Remove, contentDescription = "Kurangi")
                        }
                        Text(
                            text = durationCount.toString(),
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(onClick = { if (durationCount < 30) durationCount++ }) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = guestName,
                onValueChange = { guestName = it; formError = null },
                label = { Text("Nama Pemesan") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reservation_guest_name_input")
            )
            OutlinedTextField(
                value = guestPhone,
                onValueChange = { guestPhone = it },
                label = { Text("No. Telepon / WhatsApp (contoh: 0812xxx)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reservation_guest_phone_input")
            )

            OutlinedTextField(
                value = downPaymentText,
                onValueChange = { if (it.all(Char::isDigit)) downPaymentText = it },
                label = { Text("Uang Muka / DP (Rp, isi 0 jika bayar di tempat)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            val dpAmount = downPaymentText.toLongOrNull() ?: 0L
            if (dpAmount > 0L) {
                Text("Metode Pembayaran DP", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentMethod.entries.forEach { method ->
                        FilterChip(
                            selected = downPaymentMethod == method,
                            onClick = { downPaymentMethod = method },
                            label = { Text(method.label) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Catatan Permintaan (mis: minta lantai 1, tiba jam 17.00)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (selectedRoom != null) {
                val unitRate = if (selectedPackage == PackageType.HARIAN || selectedPackage == PackageType.BULANAN) {
                    selectedRoom.nightlyOrMonthlyRate
                } else {
                    selectedRoom.transitOrWeeklyRate
                }
                val estTotal = unitRate * durationCount
                val safeDp = dpAmount.coerceIn(0L, estTotal)
                val remaining = (estTotal - safeDp).coerceAtLeast(0L)

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Estimasi Total (${durationCount}x)", style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.rupiah(estTotal), fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold)
                        }
                        if (safeDp > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("DP Diterima (${downPaymentMethod.label})", style = MaterialTheme.typography.bodySmall, color = StatusGreen)
                                Text("-${Formatters.rupiah(safeDp)}", fontFamily = MonoFontFamily, color = StatusGreen, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Sisa Pelunasan Check-In", style = MaterialTheme.typography.titleSmall)
                            Text(
                                Formatters.rupiah(remaining),
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (formError != null) {
                Text(formError!!, color = StatusRed, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val room = selectedRoom
                    if (room == null) {
                        formError = "Pilih kamar terlebih dahulu."
                        return@Button
                    }
                    if (guestName.isBlank()) {
                        formError = "Nama pemesan wajib diisi."
                        return@Button
                    }
                    if (conflictMessage != null) {
                        formError = conflictMessage
                        return@Button
                    }
                    onSubmit(
                        room,
                        selectedPackage,
                        durationCount,
                        bookingChannel,
                        guestName,
                        guestPhone,
                        checkInDateMillis,
                        dpAmount,
                        downPaymentMethod,
                        notes
                    )
                },
                enabled = conflictMessage == null && selectedRoom != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_reservation_button")
            ) {
                Text(if (dpAmount > 0L) "Simpan Reservasi & Struk DP" else "Simpan Jadwal Reservasi")
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Batal / Kembali")
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = selectedUtcDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { selectedUtcDateMillis = it }
                    showDatePicker = false
                }) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReservationCheckInDialog(
    reservation: RoomReservation,
    room: RoomEntity,
    onDismiss: () -> Unit,
    onConfirm: (PaymentMethod, Uri?) -> Unit
) {
    var paymentMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var ktpUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) ktpUri = uri }

    val remaining = (reservation.estimatedTotal - reservation.downPaymentAmount).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        title = { Text("Check-In dari Reservasi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${reservation.guestName} • Kamar ${room.roomNumber} (${room.roomType})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Total: ${Formatters.rupiah(reservation.estimatedTotal)} • DP: ${Formatters.rupiah(reservation.downPaymentAmount)}\nSisa Pelunasan: ${Formatters.rupiah(remaining)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = MonoFontFamily
                )
                if (remaining > 0L) {
                    Text("Metode Pelunasan:", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentMethod.entries.forEach { method ->
                            FilterChip(
                                selected = paymentMethod == method,
                                onClick = { paymentMethod = method },
                                label = { Text(method.label) }
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (ktpUri != null) "Foto KTP Terlampir" else "Lampirkan Foto KTP (Opsional)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(paymentMethod, ktpUri) },
                modifier = Modifier.testTag("confirm_reservation_checkin_button")
            ) {
                Text("Check-In & Cetak Struk")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
