package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bed
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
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
import com.example.ui.components.OwnerPinAuthDialog
import com.example.ui.components.roomStatusColors
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusPurple
import com.example.ui.theme.StatusPurpleContainer
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import com.example.util.Formatters
import java.io.File

@Composable
fun RoomBoardScreen(
    rooms: List<RoomEntity>,
    transactions: List<SyncedTransaction>,
    reservations: List<RoomReservation>,
    roleSession: ActiveRoleSession,
    onSubmitTransaction: (
        room: RoomEntity,
        txType: TxType,
        packageType: PackageType,
        durationCount: Int,
        guestName: String,
        guestPhone: String,
        emergencyName: String,
        emergencyPhone: String,
        depositAmount: Long,
        discountAmount: Long,
        discountAuthorizedBy: String,
        paymentMethod: PaymentMethod,
        ktpImageUri: Uri?
    ) -> Unit,
    onCheckOutRoom: (RoomEntity) -> Unit,
    onMarkRoomStatus: (RoomEntity, RoomStatus) -> Unit,
    onReprintTransaction: (RoomTransaction) -> Unit,
    onCheckReservationConflict: (RoomEntity, Long, PackageType, Int) -> String?,
    onCreateReservationForRoom: (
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
    onVerifyOwnerPin: (String) -> Boolean
) {
    val context = LocalContext.current
    val isOwner = roleSession is ActiveRoleSession.Owner
    val lockedBranchId = (roleSession as? ActiveRoleSession.Staff)?.staff?.assignedPropertyId

    var selectedPropertyFilter by remember(lockedBranchId) {
        mutableStateOf(lockedBranchId ?: "ALL")
    }
    var selectedStatusFilter by remember { mutableStateOf("ALL") }
    var selectedRoom by remember { mutableStateOf<RoomEntity?>(null) }
    var roomForNewReservation by remember { mutableStateOf<RoomEntity?>(null) }

    val activeReservationsByRoom = remember(reservations) {
        reservations
            .filter { it.status == ReservationStatus.TERJADWAL.name }
            .groupBy { it.roomId }
    }

    val branchFilteredRooms = remember(rooms, selectedPropertyFilter, lockedBranchId) {
        val effFilter = lockedBranchId ?: selectedPropertyFilter
        if (effFilter == "ALL") rooms else rooms.filter { it.propertyId == effFilter }
    }

    val visibleRooms = remember(branchFilteredRooms, selectedStatusFilter) {
        if (selectedStatusFilter == "ALL") branchFilteredRooms
        else branchFilteredRooms.filter { room ->
            val effStatus = Formatters.effectiveKosStatus(room)
            when (selectedStatusFilter) {
                "READY" -> effStatus == RoomStatus.SIAP_HUNI || effStatus == RoomStatus.KOSONG
                "OCCUPIED" -> effStatus == RoomStatus.TERISI_HARIAN || effStatus == RoomStatus.TERISI_TRANSIT || effStatus == RoomStatus.LUNAS
                "ALERT" -> effStatus == RoomStatus.KOTOR || effStatus == RoomStatus.JATUH_TEMPO_H3 || effStatus == RoomStatus.MENUNGGAK
                else -> true
            }
        }
    }

    val readyCount = branchFilteredRooms.count {
        val s = Formatters.effectiveKosStatus(it)
        s == RoomStatus.SIAP_HUNI || s == RoomStatus.KOSONG
    }
    val occupiedCount = branchFilteredRooms.count {
        val s = Formatters.effectiveKosStatus(it)
        s == RoomStatus.TERISI_HARIAN || s == RoomStatus.TERISI_TRANSIT || s == RoomStatus.LUNAS
    }
    val alertCount = branchFilteredRooms.count {
        val s = Formatters.effectiveKosStatus(it)
        s == RoomStatus.KOTOR || s == RoomStatus.JATUH_TEMPO_H3 || s == RoomStatus.MENUNGGAK
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Branch Header or Owner Filter Strip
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
                            selected = selectedPropertyFilter == "ALL",
                            onClick = { selectedPropertyFilter = "ALL" },
                            label = { Text("Semua (${rooms.size})") }
                        )
                    }
                    items(PropertyCatalog.branches) { branch ->
                        val count = rooms.count { it.propertyId == branch.id }
                        FilterChip(
                            selected = selectedPropertyFilter == branch.id,
                            onClick = { selectedPropertyFilter = branch.id },
                            label = { Text("${branch.name} ($count)") },
                            modifier = Modifier.testTag("filter_branch_${branch.id}")
                        )
                    }
                }
            } else {
                val branch = PropertyCatalog.branchById(lockedBranchId ?: PropertyCatalog.PROPERTY_PULOSARI)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(branch.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${branch.address} • ${branchFilteredRooms.size} Kamar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            if (branch.type == PropertyType.KOS) "Khusus Kos (PB1 0%)" else "Penginapan (PB1 10%)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Status summary & quick filter
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedStatusFilter == "ALL",
                        onClick = { selectedStatusFilter = "ALL" },
                        leadingIcon = { Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Semua (${branchFilteredRooms.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedStatusFilter == "READY",
                        onClick = { selectedStatusFilter = "READY" },
                        label = { Text("Kosong/Siap ($readyCount)") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedStatusFilter == "OCCUPIED",
                        onClick = { selectedStatusFilter = "OCCUPIED" },
                        label = { Text("Terisi ($occupiedCount)") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedStatusFilter == "ALERT",
                        onClick = { selectedStatusFilter = "ALERT" },
                        label = { Text("Kotor / Tempo ($alertCount)") }
                    )
                }
            }
        }

        if (visibleRooms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Filled.Bed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp)
                    )
                    Text("Tidak ada kamar pada filter ini", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 158.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(visibleRooms, key = { it.id }) { room ->
                    val nextRes = activeReservationsByRoom[room.id]?.minByOrNull { it.checkInDateMillis }
                    RoomCard(
                        room = room,
                        showBranchTag = isOwner && selectedPropertyFilter == "ALL",
                        nextReservation = nextRes,
                        onClick = { selectedRoom = room }
                    )
                }
            }
        }
    }

    selectedRoom?.let { activeRoom ->
        // Always grab latest snapshot of room so UI stays fresh after updates
        val liveRoom = rooms.firstOrNull { it.id == activeRoom.id } ?: activeRoom
        val linkedTx = transactions.firstOrNull { it.transaction.id == liveRoom.activeTransactionId }?.transaction
        val roomReservations = activeReservationsByRoom[liveRoom.id].orEmpty()
        RoomActionBottomSheet(
            room = liveRoom,
            linkedTransaction = linkedTx,
            upcomingReservations = roomReservations,
            roleSession = roleSession,
            onDismiss = { selectedRoom = null },
            onSubmitTransaction = { txType, pkg, count, name, phone, emName, emPhone, dep, disc, authBy, pay, ktpUri ->
                onSubmitTransaction(
                    liveRoom, txType, pkg, count, name, phone, emName, emPhone, dep, disc, authBy, pay, ktpUri
                )
                selectedRoom = null
            },
            onCheckOut = {
                onCheckOutRoom(liveRoom)
                selectedRoom = null
            },
            onMarkReady = {
                val ready = if (liveRoom.propertyId == PropertyCatalog.PROPERTY_IJEN) {
                    RoomStatus.KOSONG
                } else {
                    RoomStatus.SIAP_HUNI
                }
                onMarkRoomStatus(liveRoom, ready)
                selectedRoom = null
            },
            onReprintOrResendPdf = { tx ->
                onReprintTransaction(tx)
            },
            onSendKosWaReminder = {
                Formatters.openWhatsAppKosReminder(context, liveRoom)
            },
            onOpenNewReservation = {
                selectedRoom = null
                roomForNewReservation = liveRoom
            },
            onVerifyOwnerPin = onVerifyOwnerPin
        )
    }

    roomForNewReservation?.let { targetRoom ->
        CreateReservationBottomSheet(
            rooms = rooms,
            lockedBranchId = lockedBranchId,
            initialRoom = targetRoom,
            onCheckConflict = onCheckReservationConflict,
            onDismiss = { roomForNewReservation = null },
            onSubmit = { room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes ->
                onCreateReservationForRoom(
                    room, pkg, count, channel, name, phone, checkInMillis, dpAmt, dpMethod, notes
                )
                roomForNewReservation = null
            }
        )
    }
}

@Composable
private fun RoomCard(
    room: RoomEntity,
    showBranchTag: Boolean,
    nextReservation: RoomReservation?,
    onClick: () -> Unit
) {
    val effectiveStatus = Formatters.effectiveKosStatus(room)
    val colors = roomStatusColors(effectiveStatus)
    val branch = PropertyCatalog.branchById(room.propertyId)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.content.copy(alpha = 0.25f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("room_card_${room.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = room.roomNumber,
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = colors.container,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = effectiveStatus.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = if (showBranchTag) "${branch.name} • ${room.roomType}" else room.roomType,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (room.currentGuestName.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.content)
                    Text(
                        text = room.currentGuestName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (room.dueAtMillis > 0L) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            Icons.Filled.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (room.propertyId == PropertyCatalog.PROPERTY_IJEN) {
                                "Tempo: ${Formatters.formatShortDate(room.dueAtMillis)}"
                            } else {
                                "Out: ${Formatters.formatDateTime(room.dueAtMillis)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                val rateLabel = if (room.propertyId == PropertyCatalog.PROPERTY_IJEN) {
                    "${Formatters.rupiah(room.nightlyOrMonthlyRate)}/bln"
                } else {
                    "${Formatters.rupiah(room.nightlyOrMonthlyRate)}/mlm"
                }
                Text(
                    text = rateLabel,
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (nextReservation != null) {
                Surface(
                    color = StatusPurpleContainer,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.EventAvailable,
                            contentDescription = null,
                            tint = StatusPurple,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Booking ${Formatters.formatShortDate(nextReservation.checkInDateMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusPurple,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoomActionBottomSheet(
    room: RoomEntity,
    linkedTransaction: RoomTransaction?,
    upcomingReservations: List<RoomReservation>,
    roleSession: ActiveRoleSession,
    onDismiss: () -> Unit,
    onSubmitTransaction: (
        txType: TxType,
        packageType: PackageType,
        durationCount: Int,
        guestName: String,
        guestPhone: String,
        emergencyName: String,
        emergencyPhone: String,
        depositAmount: Long,
        discountAmount: Long,
        discountAuthorizedBy: String,
        paymentMethod: PaymentMethod,
        ktpImageUri: Uri?
    ) -> Unit,
    onCheckOut: () -> Unit,
    onMarkReady: () -> Unit,
    onReprintOrResendPdf: (RoomTransaction) -> Unit,
    onSendKosWaReminder: () -> Unit,
    onOpenNewReservation: () -> Unit,
    onVerifyOwnerPin: (String) -> Boolean
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val branch = PropertyCatalog.branchById(room.propertyId)
    val isKos = branch.type == PropertyType.KOS
    val effectiveStatus = Formatters.effectiveKosStatus(room)
    val isVacant = effectiveStatus == RoomStatus.SIAP_HUNI || effectiveStatus == RoomStatus.KOSONG
    val isDirty = effectiveStatus == RoomStatus.KOTOR

    var showExtendForm by remember { mutableStateOf(false) }

    var guestName by remember { mutableStateOf(room.currentGuestName) }
    var guestPhone by remember { mutableStateOf(room.currentGuestPhone) }
    var emergencyName by remember { mutableStateOf(room.emergencyContactName) }
    var emergencyPhone by remember { mutableStateOf(room.emergencyContactPhone) }
    var depositText by remember { mutableStateOf(if (room.depositAmount > 0L) room.depositAmount.toString() else "0") }
    var discountText by remember { mutableStateOf("0") }
    var selectedPackage by remember {
        mutableStateOf(
            if (isKos) PackageType.BULANAN else PackageType.HARIAN
        )
    }
    var durationCount by remember { mutableIntStateOf(1) }
    var paymentMethod by remember { mutableStateOf(PaymentMethod.TUNAI) }
    var ktpUri by remember { mutableStateOf<Uri?>(null) }
    var cameraTempUri by remember { mutableStateOf<Uri?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var showOwnerPinForDiscount by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) ktpUri = uri
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) ktpUri = cameraTempUri
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempKtpCameraUri(context)
            cameraTempUri = uri
            takePictureLauncher.launch(uri)
        } else {
            formError = "Izin kamera ditolak. Gunakan tombol Pilih Foto KTP."
        }
    }

    BackHandler(enabled = showExtendForm) {
        showExtendForm = false
    }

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
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (showExtendForm) {
                                showExtendForm = false
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("sheet_back_button")
                    ) {
                        Icon(
                            imageVector = if (showExtendForm) {
                                Icons.AutoMirrored.Filled.ArrowBack
                            } else {
                                Icons.Filled.Close
                            },
                            contentDescription = if (showExtendForm) "Kembali ke Detail Kamar" else "Tutup"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Kamar ${room.roomNumber} • ${room.roomType}",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "${branch.name} (${branch.address})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val colors = roomStatusColors(effectiveStatus)
                Surface(color = colors.container, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = effectiveStatus.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            HorizontalDivider()

            if (upcomingReservations.isNotEmpty()) {
                Surface(
                    color = StatusPurpleContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.EventAvailable, contentDescription = null, tint = StatusPurple, modifier = Modifier.size(16.dp))
                            Text(
                                "Reservasi Mendatang (${upcomingReservations.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = StatusPurple
                            )
                        }
                        upcomingReservations.take(2).forEach { rsv ->
                            Text(
                                "• ${rsv.guestName}: ${Formatters.formatDateTime(rsv.checkInDateMillis)} (${BookingChannel.fromRaw(rsv.bookingChannel).label})",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusPurple
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenNewReservation,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("room_sheet_new_reservation_button")
            ) {
                Icon(Icons.Filled.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reservasi Tanggal Lain (Tlp / WA)")
            }

            if (isDirty) {
                Surface(
                    color = StatusAmberContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null, tint = StatusAmber)
                        Text(
                            "Kamar ini berstatus Kotor setelah Check-Out. Ubah status menjadi Siap Huni setelah selesai dibersihkan.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(
                    onClick = onMarkReady,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("mark_room_ready_button")
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Tandai Siap Huni")
                }
                Spacer(modifier = Modifier.height(20.dp))
            } else if (!isVacant && !showExtendForm) {
                // Occupied room details + actions
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Penghuni / Tamu: ${room.currentGuestName}", style = MaterialTheme.typography.titleSmall)
                        if (room.currentGuestPhone.isNotBlank()) {
                            Text("WhatsApp: ${room.currentGuestPhone}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Paket: ${PackageType.fromRaw(room.currentPackageType).label}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = if (isKos) "Jatuh Tempo: ${Formatters.formatDateTime(room.dueAtMillis)}"
                            else "Batas Check-Out: ${Formatters.formatDateTime(room.dueAtMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (isKos) {
                            if (room.emergencyContactName.isNotBlank()) {
                                Text(
                                    "Kontak Darurat: ${room.emergencyContactName} (${room.emergencyContactPhone})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                "Uang Jaminan / Deposit: ${Formatters.rupiah(room.depositAmount)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily
                            )
                        }
                        if (room.ktpPhotoId.isNotBlank()) {
                            Text(
                                "Status Foto KTP: ${room.ktpSyncStatus.ifBlank { "PENDING" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Reprint / Resend PDF button
                Button(
                    onClick = {
                        val txToUse = linkedTransaction ?: buildFallbackReceiptTransaction(room)
                        onReprintOrResendPdf(txToUse)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reprint_resend_pdf_button")
                ) {
                    Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cetak Ulang / Kirim Ulang PDF")
                }

                OutlinedButton(
                    onClick = { showExtendForm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("extend_stay_button")
                ) {
                    Icon(Icons.Filled.Update, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isKos) "Perpanjang / Bayar Sewa Kos" else "Perpanjang Kamar (Extend)")
                }

                if (isKos) {
                    OutlinedButton(
                        onClick = onSendKosWaReminder,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusGreen),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("kos_wa_reminder_button")
                    ) {
                        Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Kirim Pengingat WhatsApp")
                    }
                }

                OutlinedButton(
                    onClick = onCheckOut,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("checkout_room_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isKos) "Kosongkan Kamar (Check-Out)" else "Check-Out -> Status Kotor")
                }

                Spacer(modifier = Modifier.height(20.dp))
            } else {
                // Check-In OR Extend Form
                val txType = when {
                    isVacant && isKos -> TxType.KOS_PAYMENT
                    isVacant -> TxType.CHECK_IN
                    isKos -> TxType.KOS_PAYMENT
                    else -> TxType.EXTEND
                }

                Text(
                    text = when {
                        isVacant && isKos -> "Check-In & Sewa Kos Ijen"
                        isVacant -> "Form Check-In Tamu"
                        isKos -> "Perpanjang / Bayar Sewa Kos (Tanpa Check-Out)"
                        else -> "Perpanjang Menginap (Extend)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = guestName,
                    onValueChange = { guestName = it; formError = null },
                    label = { Text(if (isKos) "Nama Penghuni Kos" else "Nama Tamu") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guest_name_input")
                )

                OutlinedTextField(
                    value = guestPhone,
                    onValueChange = { guestPhone = it },
                    label = { Text("No. WhatsApp Tamu (contoh: 0812xxx)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guest_phone_input")
                )

                if (isKos) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = emergencyName,
                            onValueChange = { emergencyName = it },
                            label = { Text("Kontak Darurat") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = emergencyPhone,
                            onValueChange = { emergencyPhone = it },
                            label = { Text("HP Darurat") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = depositText,
                        onValueChange = { if (it.all(Char::isDigit)) depositText = it },
                        label = { Text("Uang Jaminan / Deposit (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Pilih Paket", style = MaterialTheme.typography.labelLarge)
                val packageOptions = if (isKos) {
                    listOf(PackageType.BULANAN, PackageType.MINGGUAN)
                } else {
                    listOf(PackageType.HARIAN, PackageType.TRANSIT_6H)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    packageOptions.forEach { pkg ->
                        val rate = if (pkg == PackageType.HARIAN || pkg == PackageType.BULANAN) {
                            room.nightlyOrMonthlyRate
                        } else {
                            room.transitOrWeeklyRate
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
                            Icon(Icons.Filled.Remove, contentDescription = "Kurangi durasi")
                        }
                        Text(
                            text = durationCount.toString(),
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(onClick = { if (durationCount < 30) durationCount++ }) {
                            Icon(Icons.Filled.Add, contentDescription = "Tambah durasi")
                        }
                    }
                }

                Text("Metode Pembayaran", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentMethod.entries.forEach { method ->
                        FilterChip(
                            selected = paymentMethod == method,
                            onClick = { paymentMethod = method },
                            label = { Text(method.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = discountText,
                    onValueChange = { if (it.all(Char::isDigit)) discountText = it },
                    label = {
                        Text(
                            if (roleSession is ActiveRoleSession.Staff) {
                                "Diskon Manual (Rp) • Wajib PIN Owner"
                            } else {
                                "Diskon Manual (Rp)"
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // KTP Photo Attachment (<150 KB Offline Queue)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (ktpUri != null) "Ganti KTP" else "Pilih Foto KTP")
                    }
                    OutlinedButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                val uri = createTempKtpCameraUri(context)
                                cameraTempUri = uri
                                takePictureLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Kamera KTP")
                    }
                }
                if (ktpUri != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Foto KTP siap dikompresi <150 KB ke antrean sinkron.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusGreen
                        )
                        IconButton(onClick = { ktpUri = null }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus foto KTP")
                        }
                    }
                }

                // Price summary card
                val unitRate = if (selectedPackage == PackageType.HARIAN || selectedPackage == PackageType.BULANAN) {
                    room.nightlyOrMonthlyRate
                } else {
                    room.transitOrWeeklyRate
                }
                val baseTotal = unitRate * durationCount
                val discountVal = (discountText.toLongOrNull() ?: 0L).coerceIn(0L, baseTotal)
                val depositVal = if (isKos) (depositText.toLongOrNull() ?: 0L) else 0L
                val totalPay = (baseTotal - discountVal).coerceAtLeast(0L) + depositVal

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Total Tagihan Lunas", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = if (isKos) "Kos bebas Pajak PB1 (0%)" else "Termasuk alokasi PB1 10%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = Formatters.rupiah(totalPay),
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (formError != null) {
                    Surface(color = StatusRedContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusRed, modifier = Modifier.size(18.dp))
                            Text(formError!!, style = MaterialTheme.typography.bodySmall, color = StatusRed)
                        }
                    }
                }

                Button(
                    onClick = {
                        if (guestName.isBlank()) {
                            formError = "Nama tamu / penghuni wajib diisi."
                            return@Button
                        }
                        if (discountVal > 0L && roleSession is ActiveRoleSession.Staff) {
                            showOwnerPinForDiscount = true
                        } else {
                            onSubmitTransaction(
                                txType,
                                selectedPackage,
                                durationCount,
                                guestName,
                                guestPhone,
                                emergencyName,
                                emergencyPhone,
                                depositVal,
                                discountVal,
                                if (discountVal > 0L) "Owner" else "",
                                paymentMethod,
                                ktpUri
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("submit_room_transaction_button")
                ) {
                    Text(
                        when (txType) {
                            TxType.CHECK_IN -> "Simpan Check-In & Terbitkan Struk"
                            TxType.EXTEND -> "Simpan Perpanjangan & Struk"
                            TxType.KOS_PAYMENT -> "Simpan Sewa Kos & Struk"
                            TxType.BOOKING_DP -> "Simpan DP Reservasi"
                            TxType.CHECK_OUT -> "Selesai"
                        }
                    )
                }

                TextButton(
                    onClick = {
                        if (showExtendForm) {
                            showExtendForm = false
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sheet_bottom_back_button")
                ) {
                    Text(if (showExtendForm) "Kembali ke Detail Kamar" else "Batal / Kembali")
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showOwnerPinForDiscount) {
        val unitRate = if (selectedPackage == PackageType.HARIAN || selectedPackage == PackageType.BULANAN) {
            room.nightlyOrMonthlyRate
        } else {
            room.transitOrWeeklyRate
        }
        val baseTotal = unitRate * durationCount
        val discountVal = (discountText.toLongOrNull() ?: 0L).coerceIn(0L, baseTotal)
        val depositVal = if (isKos) (depositText.toLongOrNull() ?: 0L) else 0L
        val txType = when {
            isVacant && isKos -> TxType.KOS_PAYMENT
            isVacant -> TxType.CHECK_IN
            isKos -> TxType.KOS_PAYMENT
            else -> TxType.EXTEND
        }

        OwnerPinAuthDialog(
            title = "Otorisasi Diskon Manual",
            subtitle = "Pemberian diskon sebesar ${Formatters.rupiah(discountVal)} oleh Staf wajib disetujui dengan PIN Owner.",
            onVerifyPin = onVerifyOwnerPin,
            onAuthorized = {
                showOwnerPinForDiscount = false
                onSubmitTransaction(
                    txType,
                    selectedPackage,
                    durationCount,
                    guestName,
                    guestPhone,
                    emergencyName,
                    emergencyPhone,
                    depositVal,
                    discountVal,
                    "Owner (PIN ACC)",
                    paymentMethod,
                    ktpUri
                )
            },
            onDismiss = { showOwnerPinForDiscount = false }
        )
    }
}

private fun createTempKtpCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera_ktp").apply { mkdirs() }
    val file = File(dir, "ktp_cap_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun buildFallbackReceiptTransaction(room: RoomEntity): RoomTransaction {
    val pkg = PackageType.fromRaw(room.currentPackageType)
    val rate = if (pkg == PackageType.HARIAN || pkg == PackageType.BULANAN) {
        room.nightlyOrMonthlyRate
    } else {
        room.transitOrWeeklyRate
    }
    return RoomTransaction(
        id = room.activeTransactionId.ifBlank { "reprint_${room.id}" },
        receiptNumber = "INV-${room.roomNumber}",
        propertyId = room.propertyId,
        roomId = room.id,
        roomNumber = room.roomNumber,
        roomType = room.roomType,
        txType = if (room.propertyId == PropertyCatalog.PROPERTY_IJEN) TxType.KOS_PAYMENT.name else TxType.CHECK_IN.name,
        packageType = pkg.name,
        guestName = room.currentGuestName.ifBlank { "Tamu" },
        guestPhone = room.currentGuestPhone,
        depositAmount = room.depositAmount,
        baseAmount = rate,
        totalPaid = rate + room.depositAmount,
        paymentMethod = PaymentMethod.TUNAI.name,
        staffName = "Petugas Cabang",
        checkInAtMillis = room.checkInAtMillis,
        dueAtMillis = room.dueAtMillis,
        clientCreatedAtMillis = room.checkInAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
    )
}
