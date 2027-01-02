package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.KtpPhotoEntity
import com.example.data.model.ActiveRoleSession
import com.example.data.model.AuditLogEntry
import com.example.data.model.BookingChannel
import com.example.data.model.FinancialSummary
import com.example.data.model.PackageType
import com.example.data.model.PaymentMethod
import com.example.data.model.PettyCashEntry
import com.example.data.model.PettyCashType
import com.example.data.model.PropertyCatalog
import com.example.data.model.ReservationStatus
import com.example.data.model.RoomEntity
import com.example.data.model.RoomReservation
import com.example.data.model.RoomStatus
import com.example.data.model.RoomTransaction
import com.example.data.model.ShiftHandover
import com.example.data.model.StaffMember
import com.example.data.model.SyncedTransaction
import com.example.data.model.TxType
import com.example.data.model.Workspace
import com.example.data.repository.LivingOpsRepository
import com.example.data.sync.NetworkSyncMonitor
import com.example.util.Formatters
import com.example.util.KtpImageCompressor
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@OptIn(ExperimentalCoroutinesApi::class)
class LivingOpsViewModel(
    private val repository: LivingOpsRepository,
    private val networkSyncMonitor: NetworkSyncMonitor,
    private val currentUserId: String
) : ViewModel() {

    val isOnline: StateFlow<Boolean> = networkSyncMonitor.isOnline
    val isSyncingKtp: StateFlow<Boolean> = networkSyncMonitor.isSyncingKtp

    private val _selectedWorkspaceId = MutableStateFlow<String?>(null)
    val selectedWorkspaceId: StateFlow<String?> = _selectedWorkspaceId.asStateFlow()

    private val _roleSession = MutableStateFlow<ActiveRoleSession?>(null)
    val roleSession: StateFlow<ActiveRoleSession?> = _roleSession.asStateFlow()

    private val _forcedLogoutNotice = MutableStateFlow<String?>(null)
    val forcedLogoutNotice: StateFlow<String?> = _forcedLogoutNotice.asStateFlow()

    private val _lastCompletedTransaction = MutableStateFlow<RoomTransaction?>(null)
    val lastCompletedTransaction: StateFlow<RoomTransaction?> = _lastCompletedTransaction.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val workspacesState: StateFlow<UiState<List<Workspace>>> = repository.observeWorkspaces()
        .asUiState("Gagal memuat daftar workspace")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val activeWorkspace: StateFlow<Workspace?> = combine(
        workspacesState,
        selectedWorkspaceId
    ) { state, explicitId ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == explicitId } ?: list.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val roomsState: StateFlow<UiState<List<RoomEntity>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeRooms(ws.id).asUiState("Gagal memuat data kamar")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val staffState: StateFlow<UiState<List<StaffMember>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeStaff(ws.id).asUiState("Gagal memuat daftar staf")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val transactionsState: StateFlow<UiState<List<SyncedTransaction>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeTransactions(ws.id).asUiState("Gagal memuat riwayat transaksi")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val pettyCashState: StateFlow<UiState<List<PettyCashEntry>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observePettyCash(ws.id).asUiState("Gagal memuat catatan petty cash")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val auditLogsState: StateFlow<UiState<List<AuditLogEntry>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeAuditLogs(ws.id).asUiState("Gagal memuat audit log")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val shiftHandoversState: StateFlow<UiState<List<ShiftHandover>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeShiftHandovers(ws.id).asUiState("Gagal memuat catatan oper shift")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val reservationsState: StateFlow<UiState<List<RoomReservation>>> = activeWorkspace
        .flatMapLatest { ws ->
            if (ws == null) flowOf(UiState.Success(emptyList()))
            else repository.observeReservations(ws.id).asUiState("Gagal memuat daftar reservasi")
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val ktpQueue: StateFlow<List<KtpPhotoEntity>> = repository.observeKtpQueue(currentUserId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val pendingKtpCount: StateFlow<Int> = repository.observePendingKtpCount(currentUserId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = 0
        )

    val financialSummary: StateFlow<FinancialSummary> = combine(
        transactionsState,
        pettyCashState,
        roomsState
    ) { txUi, pettyUi, roomsUi ->
        val txList = (txUi as? UiState.Success)?.data.orEmpty().map { it.transaction }.filter { !it.voided }
        val pettyList = (pettyUi as? UiState.Success)?.data.orEmpty()
        val rooms = (roomsUi as? UiState.Success)?.data.orEmpty()

        val gross = txList.sumOf { it.totalPaid }
        val qrisMdr = txList.sumOf { it.qrisMdrAmount }
        val pb1 = txList.sumOf { it.pb1TaxAmount }
        val pettyOut = pettyList.filter { it.entryType == PettyCashType.PETTY_CASH_OUT.name }.sumOf { it.amount }
        val kosSetoran = pettyList.filter { it.entryType == PettyCashType.SETORAN_KAS_KOS.name }.sumOf { it.amount }
        val netProfit = gross - qrisMdr - pb1 - pettyOut

        val cashTx = txList.filter { it.paymentMethod == PaymentMethod.TUNAI.name }.sumOf { it.totalPaid }
        val cashInDrawer = (cashTx - pettyOut - kosSetoran).coerceAtLeast(0L)
        val bankTx = txList.filter { it.paymentMethod != PaymentMethod.TUNAI.name }.sumOf { it.totalPaid - it.qrisMdrAmount }
        val ownerBank = bankTx + kosSetoran
        val depositsHeld = rooms.filter { it.propertyId == PropertyCatalog.PROPERTY_IJEN }.sumOf { it.depositAmount }

        FinancialSummary(
            grossRevenue = gross,
            qrisMdrTotal = qrisMdr,
            pb1TaxTotal = pb1,
            pettyCashTotal = pettyOut,
            kosDepositHandoverTotal = kosSetoran,
            netProfitOwner = netProfit,
            cashInStaffDrawer = cashInDrawer,
            qrisAndTransferInOwnerBank = ownerBank,
            activeDepositHeld = depositsHeld
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = FinancialSummary()
    )

    init {
        // Real-time Force Logout listener when Owner deactivates a resigned staff member
        viewModelScope.launch {
            staffState.collect { state ->
                val activeStaffSession = _roleSession.value as? ActiveRoleSession.Staff ?: return@collect
                val staffList = (state as? UiState.Success)?.data ?: return@collect
                val updated = staffList.firstOrNull { it.id == activeStaffSession.staff.id }
                if (updated != null && !updated.active) {
                    _roleSession.value = null
                    _forcedLogoutNotice.value =
                        "Akun staf \"${updated.name}\" baru saja dinonaktifkan oleh Owner. Sesi dihentikan otomatis."
                } else if (updated != null && updated != activeStaffSession.staff) {
                    _roleSession.value = ActiveRoleSession.Staff(updated)
                }
            }
        }
    }

    fun selectWorkspace(workspaceId: String) {
        _selectedWorkspaceId.value = workspaceId
        _roleSession.value = null
    }

    fun createOwnerWorkspace(ownerName: String, ownerPin: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.createOwnerWorkspace(ownerName, ownerPin)
            _isBusy.value = false
            res.onSuccess { ws ->
                _selectedWorkspaceId.value = ws.id
                _roleSession.value = ActiveRoleSession.Owner(ws.ownerName)
                _uiMessage.value = "Workspace berhasil dibuat dengan 53 kamar & 3 akun staf cabang."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal membuat workspace."
            }
        }
    }

    fun joinWorkspace(inviteCode: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.joinWorkspaceByInviteCode(inviteCode)
            _isBusy.value = false
            res.onSuccess { wsId ->
                _selectedWorkspaceId.value = wsId
                _uiMessage.value = "Berhasil terhubung ke workspace cabang! Silakan pilih profil staf & PIN."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Kode undangan tidak ditemukan."
            }
        }
    }

    fun syncMemberAccessToAllDevices() {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.syncWorkspaceMemberAccessToChildren(ws)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Akses ${ws.memberUids.size} perangkat disinkronkan ke seluruh 53 kamar & data cabang."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal menyinkronkan akses perangkat."
            }
        }
    }

    // Async cutover entry points. Existing synchronous local-PIN methods remain for legacy builds.
    // Switch UI callers only after members/{uid} and pinCredentials migration is complete.
    fun loginAsOwnerWithCallable(pinInput: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.verifyPinCallable(ws.id, "owner", pinInput.trim())
            _isBusy.value = false
            result.onSuccess {
                _forcedLogoutNotice.value = null
                _roleSession.value = ActiveRoleSession.Owner(ws.ownerName)
            }.onFailure { error ->
                _uiMessage.value = error.localizedMessage ?: "Verifikasi PIN Owner gagal."
            }
        }
    }

    fun loginAsStaffWithCallable(staff: StaffMember, pinInput: String) {
        val ws = activeWorkspace.value ?: return
        if (!staff.active) {
            _uiMessage.value = "Akun staf ${staff.name} tidak aktif."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.verifyPinCallable(ws.id, currentUserId, pinInput.trim())
            _isBusy.value = false
            result.onSuccess {
                _forcedLogoutNotice.value = null
                _roleSession.value = ActiveRoleSession.Staff(staff)
            }.onFailure { error ->
                _uiMessage.value = error.localizedMessage ?: "Verifikasi PIN staf gagal."
            }
        }
    }
    fun loginAsOwner(pinInput: String): Boolean {
        val ws = activeWorkspace.value ?: return false
        return if (pinInput.trim() == ws.ownerPin) {
            _forcedLogoutNotice.value = null
            _roleSession.value = ActiveRoleSession.Owner(ws.ownerName)
            true
        } else {
            false
        }
    }

    fun loginAsStaff(staff: StaffMember, pinInput: String): String? {
        if (!staff.active) {
            return "Akun staf ${staff.name} sudah dinonaktifkan (resign) dan tidak dapat digunakan lagi."
        }
        return if (pinInput.trim() == staff.pinCode) {
            _forcedLogoutNotice.value = null
            _roleSession.value = ActiveRoleSession.Staff(staff)
            null
        } else {
            "PIN 4-digit tidak cocok untuk ${staff.name}."
        }
    }

    fun lockRoleSession() {
        _roleSession.value = null
    }

    fun dismissForcedLogoutNotice() {
        _forcedLogoutNotice.value = null
    }

    fun clearMessage() {
        _uiMessage.value = null
    }

    fun clearLastTransaction() {
        _lastCompletedTransaction.value = null
    }

    fun showTransactionReceipt(tx: RoomTransaction) {
        _lastCompletedTransaction.value = tx
    }

    fun verifyOwnerPin(pinInput: String): Boolean {
        val ws = activeWorkspace.value ?: return false
        return pinInput.trim() == ws.ownerPin
    }

    fun submitRoomTransaction(
        context: Context,
        room: RoomEntity,
        txType: TxType,
        packageType: PackageType,
        durationCount: Int,
        guestName: String,
        guestPhone: String,
        emergencyContactName: String,
        emergencyContactPhone: String,
        depositAmount: Long,
        discountAmount: Long,
        discountAuthorizedBy: String,
        paymentMethod: PaymentMethod,
        ktpImageUri: Uri?,
        linkedReservation: RoomReservation? = null
    ) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }

        viewModelScope.launch {
            _isBusy.value = true
            var ktpPath: String? = null
            var ktpSize = 0L
            var ktpPhotoId: String? = null

            if (ktpImageUri != null) {
                val photoId = "ktp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
                val compResult = KtpImageCompressor.compressUriToAppStorage(context, ktpImageUri, photoId)
                compResult.onSuccess { compressed ->
                    ktpPath = compressed.filePath
                    ktpSize = compressed.sizeBytes
                    ktpPhotoId = photoId
                }.onFailure { err ->
                    _uiMessage.value = "Foto KTP gagal dikompresi: ${err.localizedMessage}"
                }
            }

            val res = repository.recordRoomTransaction(
                workspace = ws,
                room = room,
                txType = txType,
                packageType = packageType,
                durationCount = durationCount,
                guestName = guestName,
                guestPhone = guestPhone,
                emergencyContactName = emergencyContactName,
                emergencyContactPhone = emergencyContactPhone,
                depositAmount = depositAmount,
                discountAmount = discountAmount,
                discountAuthorizedBy = discountAuthorizedBy,
                paymentMethod = paymentMethod,
                staffId = actorId,
                staffName = actorName,
                actorRole = actorRole,
                ktpLocalFilePath = ktpPath,
                ktpFileSizeBytes = ktpSize,
                ktpPhotoId = ktpPhotoId,
                linkedReservation = linkedReservation
            )
            _isBusy.value = false
            res.onSuccess { tx ->
                _lastCompletedTransaction.value = tx
                if (ktpPath != null) {
                    _uiMessage.value = "Transaksi dicatat. Foto KTP (${ktpSize / 1024} KB) masuk antrean sinkronisasi."
                } else if (linkedReservation != null) {
                    _uiMessage.value = "Check-In dari reservasi ${linkedReservation.reservationCode} selesai."
                }
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal menyimpan transaksi."
            }
        }
    }

    fun checkReservationConflict(
        room: RoomEntity,
        checkInDateMillis: Long,
        packageType: PackageType,
        durationCount: Int
    ): String? {
        val durationMillis = when (packageType) {
            PackageType.HARIAN -> durationCount * 24L * 60L * 60L * 1000L
            PackageType.TRANSIT_6H -> durationCount * 6L * 60L * 60L * 1000L
            PackageType.BULANAN -> durationCount * 30L * 24L * 60L * 60L * 1000L
            PackageType.MINGGUAN -> durationCount * 7L * 24L * 60L * 60L * 1000L
        }
        val checkOutDateMillis = checkInDateMillis + durationMillis

        // Check active stay conflict if room is currently occupied beyond requested check-in time
        if (room.currentGuestName.isNotBlank() && room.dueAtMillis > checkInDateMillis) {
            return "Kamar ${room.roomNumber} sedang terisi s/d ${Formatters.formatDateTime(room.dueAtMillis)}."
        }

        val allReservations = (reservationsState.value as? UiState.Success)?.data.orEmpty()
        val conflict = allReservations.firstOrNull { rsv ->
            rsv.roomId == room.id &&
                rsv.status == ReservationStatus.TERJADWAL.name &&
                checkInDateMillis < rsv.checkOutDateMillis &&
                checkOutDateMillis > rsv.checkInDateMillis
        }
        if (conflict != null) {
            return "Bentrok dengan booking ${conflict.guestName} (${Formatters.formatDateTime(conflict.checkInDateMillis)} - ${Formatters.formatDateTime(conflict.checkOutDateMillis)})."
        }
        return null
    }

    fun createReservation(
        room: RoomEntity,
        packageType: PackageType,
        durationCount: Int,
        bookingChannel: BookingChannel,
        guestName: String,
        guestPhone: String,
        checkInDateMillis: Long,
        downPaymentAmount: Long,
        downPaymentMethod: PaymentMethod,
        notes: String,
        onCreated: (RoomReservation) -> Unit = {}
    ) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val conflict = checkReservationConflict(room, checkInDateMillis, packageType, durationCount)
        if (conflict != null) {
            _uiMessage.value = conflict
            return
        }

        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }

        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.createReservation(
                workspace = ws,
                room = room,
                packageType = packageType,
                durationCount = durationCount,
                bookingChannel = bookingChannel,
                guestName = guestName,
                guestPhone = guestPhone,
                checkInDateMillis = checkInDateMillis,
                downPaymentAmount = downPaymentAmount,
                downPaymentMethod = downPaymentMethod,
                notes = notes,
                staffId = actorId,
                staffName = actorName,
                actorRole = actorRole
            )
            _isBusy.value = false
            res.onSuccess { (reservation, dpTx) ->
                if (dpTx != null) {
                    _lastCompletedTransaction.value = dpTx
                }
                _uiMessage.value = "Reservasi ${reservation.reservationCode} (Kamar ${room.roomNumber}) terjadwal untuk ${Formatters.formatDateTime(checkInDateMillis)}."
                onCreated(reservation)
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal mencatat reservasi."
            }
        }
    }

    fun updateReservationStatus(
        reservation: RoomReservation,
        newStatus: ReservationStatus,
        reasonNote: String = ""
    ) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateReservationStatus(
                workspace = ws,
                reservation = reservation,
                newStatus = newStatus,
                reasonNote = reasonNote,
                staffId = actorId,
                staffName = actorName,
                actorRole = actorRole
            )
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Status reservasi ${reservation.reservationCode} diubah menjadi ${newStatus.label}."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memperbarui status reservasi."
            }
        }
    }

    fun checkOutRoom(room: RoomEntity) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.checkOutRoom(ws, room, actorId, actorName, actorRole)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Kamar ${room.roomNumber} berhasil Check-Out."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memproses Check-Out."
            }
        }
    }

    fun markRoomStatus(room: RoomEntity, status: RoomStatus) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateRoomStatusOnly(ws, room, status, actorId, actorName, actorRole)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Status kamar ${room.roomNumber} diubah menjadi ${status.label}."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memperbarui status kamar."
            }
        }
    }

    fun voidTransaction(tx: RoomTransaction, reason: String) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.voidTransaction(
                workspace = ws,
                transaction = tx,
                reason = reason,
                authorizedBy = ws.ownerName,
                actorId = actorId,
                actorName = actorName,
                actorRole = actorRole
            )
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Nota ${tx.receiptNumber} berhasil di-VOID (riwayat tetap tersimpan untuk audit)."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal membatalkan transaksi."
            }
        }
    }

    fun addPettyCash(
        propertyId: String,
        entryType: PettyCashType,
        category: String,
        description: String,
        amount: Long
    ) {
        val ws = activeWorkspace.value ?: return
        val session = _roleSession.value ?: return
        val (actorId, actorName, actorRole) = when (session) {
            is ActiveRoleSession.Owner -> Triple(currentUserId, "${session.ownerName} (Owner)", "OWNER")
            is ActiveRoleSession.Staff -> Triple(session.staff.id, session.staff.name, "STAFF")
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.addPettyCashEntry(
                workspace = ws,
                propertyId = propertyId,
                entryType = entryType,
                category = category,
                description = description,
                amount = amount,
                staffId = actorId,
                staffName = actorName,
                actorRole = actorRole
            )
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "${entryType.label} sebesar ${Formatters.rupiah(amount)} tersimpan."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal menyimpan catatan kas."
            }
        }
    }

    fun updateSingleRoomRate(room: RoomEntity, primaryRate: Long, secondaryRate: Long) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateSingleRoomRates(ws, room, primaryRate, secondaryRate, ws.ownerName)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Tarif kamar ${room.roomNumber} diperbarui."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memperbarui tarif."
            }
        }
    }

    fun updateBulkRoomTypeRates(
        propertyId: String,
        roomType: String,
        primaryRate: Long,
        secondaryRate: Long
    ) {
        val ws = activeWorkspace.value ?: return
        val allRooms = (roomsState.value as? UiState.Success)?.data.orEmpty()
        val matching = allRooms.filter { it.propertyId == propertyId && it.roomType == roomType }
        if (matching.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateBulkRoomTypeRates(
                ws, matching, propertyId, roomType, primaryRate, secondaryRate, ws.ownerName
            )
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Tarif massal ${matching.size} kamar ($roomType) diperbarui."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memperbarui tarif massal."
            }
        }
    }

    fun addStaff(name: String, pinCode: String, propertyId: String, shiftName: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.addStaffMember(ws, name, pinCode, propertyId, shiftName, ws.ownerName)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Staf baru \"$name\" berhasil ditambahkan."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal menambah staf."
            }
        }
    }

    fun updateStaffProfile(
        staff: StaffMember,
        newName: String,
        newPinCode: String,
        newPropertyId: String,
        newShiftName: String
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateStaffProfile(ws, staff, newName, newPinCode, newPropertyId, newShiftName, ws.ownerName)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = "Profil staf \"$newName\" diperbarui."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal memperbarui staf."
            }
        }
    }

    fun setStaffActiveStatus(staff: StaffMember, active: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.setStaffActiveStatus(ws, staff, active, ws.ownerName)
            _isBusy.value = false
            res.onSuccess {
                _uiMessage.value = if (active) {
                    "Akun ${staff.name} diaktifkan kembali."
                } else {
                    "Akun ${staff.name} dinonaktifkan (Force Logout aktif; histori transaksi tetap utuh)."
                }
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal mengubah status staf."
            }
        }
    }

    fun performShiftHandover(
        incomingStaff: StaffMember,
        incomingPin: String,
        expectedCash: Long,
        actualCash: Long,
        notes: String
    ): String? {
        val ws = activeWorkspace.value ?: return "Workspace belum aktif."
        val session = _roleSession.value as? ActiveRoleSession.Staff ?: return "Hanya untuk sesi Staf."
        if (!incomingStaff.active) return "Akun staf pengganti tidak aktif."
        if (incomingPin.trim() != incomingStaff.pinCode) return "PIN staf pengganti tidak cocok."

        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.recordShiftHandover(
                workspace = ws,
                propertyId = session.staff.assignedPropertyId,
                outgoingStaff = session.staff,
                incomingStaff = incomingStaff,
                expectedCash = expectedCash,
                actualCash = actualCash,
                notes = notes
            )
            _isBusy.value = false
            res.onSuccess {
                _roleSession.value = ActiveRoleSession.Staff(incomingStaff)
                _uiMessage.value = "Oper shift selesai! Petugas aktif sekarang: ${incomingStaff.name}."
            }.onFailure { err ->
                _uiMessage.value = err.localizedMessage ?: "Gagal mencatat oper shift."
            }
        }
        return null
    }

    fun retryKtpSync() {
        networkSyncMonitor.triggerAutoSync()
    }

    private fun <T> Flow<T>.asUiState(fallbackMsg: String): Flow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackMsg, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackMsg))
            }

    private companion object {
        const val TAG = "LivingOpsVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
