package com.example.data.repository

import com.example.BuildConfig

import com.example.data.local.KtpPhotoDao
import com.example.data.local.KtpPhotoEntity
import com.example.data.local.TransactionOutboxDao
import com.example.data.local.TransactionOutboxEntity
import com.example.data.model.AuditLogEntry
import com.example.data.model.BookingChannel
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
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.data.sync.NetworkSyncMonitor
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class LivingOpsRepository(
    private val db: FirebaseFirestore,
    private val ktpPhotoDao: KtpPhotoDao,
    private val networkSyncMonitor: NetworkSyncMonitor,
    private val auth: FirebaseAuth = Firebase.auth,
    private val transactionOutboxDao: TransactionOutboxDao? = null
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")

    fun observeWorkspaces(): Flow<List<Workspace>> = flow {
        val uid = requireUserId()
        val path = "workspaces"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeWorkspace(workspaceId: String): Flow<Workspace?> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId"
        emitAll(
            db.document(path)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error -> handleStreamError(error, OperationType.GET, path, uid) }
        )
    }

    fun observeRooms(workspaceId: String): Flow<List<RoomEntity>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/rooms"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("rooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomEntity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy({ it.propertyId }, { it.roomNumber }))
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeStaff(workspaceId: String): Flow<List<StaffMember>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/staff"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("staff")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(StaffMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.ROOT) }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeTransactions(workspaceId: String): Flow<List<SyncedTransaction>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/transactions"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("transactions")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        val tx = doc.toObject(RoomTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        tx?.let { SyncedTransaction(it, doc.metadata.hasPendingWrites()) }
                    }.sortedByDescending { it.transaction.clientCreatedAtMillis }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observePettyCash(workspaceId: String): Flow<List<PettyCashEntry>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/petty_cash"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("petty_cash")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PettyCashEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.clientCreatedAtMillis }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeAuditLogs(workspaceId: String): Flow<List<AuditLogEntry>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/audit_logs"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("audit_logs")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AuditLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.clientTimestampMillis }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeShiftHandovers(workspaceId: String): Flow<List<ShiftHandover>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/shift_handovers"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("shift_handovers")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ShiftHandover::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.clientCreatedAtMillis }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeReservations(workspaceId: String): Flow<List<RoomReservation>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/reservations"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("reservations")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RoomReservation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.checkInDateMillis }
                }
                .catch { error -> handleStreamError(error, OperationType.LIST, path, uid) }
        )
    }

    fun observeKtpQueue(ownerUid: String): Flow<List<KtpPhotoEntity>> =
        ktpPhotoDao.observeAll(ownerUid)

    fun observePendingKtpCount(ownerUid: String): Flow<Int> =
        ktpPhotoDao.observePendingCount(ownerUid)

    private suspend fun handleStreamError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    private suspend fun <T> commitOfflineFriendly(
        task: Task<T>,
        operationType: OperationType,
        path: String
    ) {
        task.addOnFailureListener { e ->
            handleFirestoreError(e, operationType, path)
        }
        if (networkSyncMonitor.isOnline.value) {
            withTimeoutOrNull(2500L) {
                task.await()
            }
        }
    }

    suspend fun createOwnerWorkspace(ownerName: String, ownerPin: String): Result<Workspace> {
        val workspaceId = "ws_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "workspaces/$workspaceId"
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Belum login Google")
            val uid = user.uid
            val email = user.email.orEmpty()
            val inviteCode = "LV-${UUID.randomUUID().toString().uppercase(Locale.ROOT).take(6)}"
            val cleanName = ownerName.trim().ifBlank { user.displayName ?: "Owner LivingOps" }.take(80)
            val cleanPin = ownerPin.filter { it.isDigit() }.take(6).ifBlank { "1234" }
            val memberUids = listOf(uid)

            val initBatch = db.batch()
            val wsRef = db.collection("workspaces").document(workspaceId)
            initBatch.set(
                wsRef,
                mapOf(
                    "ownerUid" to uid,
                    "ownerEmail" to email,
                    "ownerName" to cleanName,
                    "ownerPin" to cleanPin,
                    "inviteCode" to inviteCode,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val inviteRef = db.collection("workspace_invites").document(inviteCode)
            initBatch.set(
                inviteRef,
                mapOf(
                    "workspaceId" to workspaceId,
                    "ownerUid" to uid,
                    "inviteCode" to inviteCode,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            initBatch.commit().await()

            val batch = db.batch()
            // Seed all 53 rooms
            for (seed in PropertyCatalog.initial53Rooms()) {
                val roomRef = wsRef.collection("rooms").document(seed.id)
                batch.set(
                    roomRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "ownerUid" to uid,
                        "memberUids" to memberUids,
                        "propertyId" to seed.propertyId,
                        "roomNumber" to seed.roomNumber,
                        "roomType" to seed.roomType,
                        "floorLabel" to seed.floorLabel,
                        "nightlyOrMonthlyRate" to seed.nightlyOrMonthlyRate,
                        "transitOrWeeklyRate" to seed.transitOrWeeklyRate,
                        "status" to seed.initialStatus.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Seed 3 initial branch staff profiles (PIN: 1111, 2222, 3333)
            for (staff in PropertyCatalog.initialBranchStaff()) {
                val staffRef = wsRef.collection("staff").document(staff.id)
                batch.set(
                    staffRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "ownerUid" to uid,
                        "memberUids" to memberUids,
                        "name" to staff.name,
                        "pinCode" to staff.pinCode,
                        "assignedPropertyId" to staff.assignedPropertyId,
                        "shiftName" to staff.shiftName,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val logRef = wsRef.collection("audit_logs").document("log_init_${System.currentTimeMillis()}")
            batch.set(
                logRef,
                mapOf(
                    "workspaceId" to workspaceId,
                    "ownerUid" to uid,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "propertyId" to "all",
                    "actionType" to "WORKSPACE_INIT",
                    "actorId" to uid,
                    "actorName" to cleanName,
                    "actorRole" to "OWNER",
                    "targetRef" to workspaceId,
                    "summary" to "Inisialisasi 53 kamar (Pulosari Living, Studio Living, Kos Ijen) & 3 akun staf cabang.",
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to System.currentTimeMillis(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(
                Workspace(
                    id = workspaceId,
                    ownerUid = uid,
                    ownerEmail = email,
                    ownerName = cleanName,
                    ownerPin = cleanPin,
                    inviteCode = inviteCode,
                    memberUids = memberUids
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinWorkspaceByInviteCode(rawCode: String): Result<String> {
        val code = rawCode.trim().uppercase(Locale.ROOT)
        return try {
            val uid = requireUserId()
            require(code.isNotBlank()) { "Kode undangan tidak boleh kosong." }
            val inviteDoc = db.collection("workspace_invites").document(code).get().await()
            if (!inviteDoc.exists() || inviteDoc.getBoolean("active") != true) {
                return Result.failure(IllegalArgumentException("Kode undangan tidak valid atau sudah nonaktif."))
            }
            val workspaceId = inviteDoc.getString("workspaceId")
                ?: return Result.failure(IllegalStateException("Data workspace tidak ditemukan."))

            val wsRef = db.collection("workspaces").document(workspaceId)
            wsRef.update(
                mapOf(
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "lastJoinCode" to code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(workspaceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspace_invites/$code")
            Result.failure(e)
        }
    }

    suspend fun syncWorkspaceMemberAccessToChildren(workspace: Workspace): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (workspace.ownerUid != uid) return Result.success(Unit)
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()
            val members = workspace.memberUids

            val roomsSnap = wsRef.collection("rooms").whereArrayContains("memberUids", uid).get().await()
            roomsSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members, "updatedAt" to FieldValue.serverTimestamp()))
            }
            val staffSnap = wsRef.collection("staff").whereArrayContains("memberUids", uid).get().await()
            staffSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members, "updatedAt" to FieldValue.serverTimestamp()))
            }
            val txSnap = wsRef.collection("transactions").whereArrayContains("memberUids", uid).get().await()
            txSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members, "updatedAt" to FieldValue.serverTimestamp()))
            }
            val pettySnap = wsRef.collection("petty_cash").whereArrayContains("memberUids", uid).get().await()
            pettySnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members, "updatedAt" to FieldValue.serverTimestamp()))
            }
            val logSnap = wsRef.collection("audit_logs").whereArrayContains("memberUids", uid).get().await()
            logSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members))
            }
            val handoverSnap = wsRef.collection("shift_handovers").whereArrayContains("memberUids", uid).get().await()
            handoverSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members))
            }
            val reservationSnap = wsRef.collection("reservations").whereArrayContains("memberUids", uid).get().await()
            reservationSnap.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to members, "updatedAt" to FieldValue.serverTimestamp()))
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/${workspace.id}")
            Result.failure(e)
        }
    }

    suspend fun recordRoomTransaction(
        workspace: Workspace,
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
        staffId: String,
        staffName: String,
        actorRole: String,
        ktpLocalFilePath: String?,
        ktpFileSizeBytes: Long,
        ktpPhotoId: String?,
        linkedReservation: RoomReservation? = null
    ): Result<RoomTransaction> {
        val txId = "tx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val path = "workspaces/${workspace.id}/transactions/$txId"
        return try {
            val uid = requireUserId()
            val cleanGuest = guestName.trim()
            require(cleanGuest.isNotBlank()) { "Nama tamu wajib diisi." }
            val count = durationCount.coerceAtLeast(1)
            val branch = PropertyCatalog.branchById(room.propertyId)

            val unitRate = when (packageType) {
                PackageType.HARIAN, PackageType.BULANAN -> room.nightlyOrMonthlyRate
                PackageType.TRANSIT_6H, PackageType.MINGGUAN -> room.transitOrWeeklyRate
            }
            val baseAmount = unitRate * count
            val safeDiscount = discountAmount.coerceIn(0L, baseAmount)
            val roomSubtotal = (baseAmount - safeDiscount).coerceAtLeast(0L)
            val dpAlreadyPaid = if ((txType == TxType.CHECK_IN || txType == TxType.KOS_PAYMENT) && linkedReservation != null) {
                linkedReservation.downPaymentAmount.coerceIn(0L, roomSubtotal)
            } else {
                0L
            }
            val payableRoomCharge = (roomSubtotal - dpAlreadyPaid).coerceAtLeast(0L)
            val pb1TaxAmount = if (branch.pb1Percent > 0.0) {
                kotlin.math.round(payableRoomCharge * branch.pb1Percent).toLong()
            } else 0L
            val totalPaid = payableRoomCharge + depositAmount.coerceAtLeast(0L)
            val qrisMdrAmount = if (paymentMethod == PaymentMethod.QRIS) {
                kotlin.math.round(totalPaid * 0.007).toLong()
            } else 0L

            val now = System.currentTimeMillis()
            val baseStart = if (txType == TxType.EXTEND && room.dueAtMillis > now) room.dueAtMillis else now
            val durationMillis = when (packageType) {
                PackageType.HARIAN -> count * 24L * 60L * 60L * 1000L
                PackageType.TRANSIT_6H -> count * 6L * 60L * 60L * 1000L
                PackageType.BULANAN -> count * 30L * 24L * 60L * 60L * 1000L
                PackageType.MINGGUAN -> count * 7L * 24L * 60L * 60L * 1000L
            }
            val checkInMillis = if (txType == TxType.EXTEND && room.checkInAtMillis > 0L) room.checkInAtMillis else now
            val dueMillis = baseStart + durationMillis

            val newStatus = when (room.propertyId) {
                PropertyCatalog.PROPERTY_IJEN -> RoomStatus.LUNAS.name
                else -> if (packageType == PackageType.TRANSIT_6H) {
                    RoomStatus.TERISI_TRANSIT.name
                } else {
                    RoomStatus.TERISI_HARIAN.name
                }
            }

            val datePrefix = SimpleDateFormat("yyMMdd", Locale.US).format(Date(now))
            val receiptNumber = "INV-$datePrefix-${txId.takeLast(5).uppercase(Locale.ROOT)}"

            val effectiveKtpId = ktpPhotoId?.takeIf { it.isNotBlank() } ?: room.ktpPhotoId
            val ktpStatus = when {
                !ktpLocalFilePath.isNullOrBlank() -> "PENDING"
                room.ktpSyncStatus.isNotBlank() -> room.ktpSyncStatus
                else -> ""
            }

            // Enqueue compressed KTP in Room if provided
            if (!ktpLocalFilePath.isNullOrBlank() && !ktpPhotoId.isNullOrBlank()) {
                ktpPhotoDao.upsert(
                    KtpPhotoEntity(
                        id = ktpPhotoId,
                        ownerUid = uid,
                        workspaceId = workspace.id,
                        propertyId = room.propertyId,
                        roomId = room.id,
                        transactionId = txId,
                        guestName = cleanGuest,
                        localFilePath = ktpLocalFilePath,
                        fileSizeBytes = ktpFileSizeBytes,
                        syncStatus = "PENDING",
                        createdAtMillis = now
                    )
                )
            }

            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            val txRef = wsRef.collection("transactions").document(txId)
            val txMap = mapOf(
                "workspaceId" to workspace.id,
                "ownerUid" to workspace.ownerUid,
                "memberUids" to workspace.memberUids,
                "createdByUid" to uid,
                "receiptNumber" to receiptNumber,
                "propertyId" to room.propertyId,
                "roomId" to room.id,
                "roomNumber" to room.roomNumber,
                "roomType" to room.roomType,
                "txType" to txType.name,
                "packageType" to packageType.name,
                "guestName" to cleanGuest.take(100),
                "guestPhone" to guestPhone.trim().take(30),
                "emergencyContactName" to emergencyContactName.trim().take(100).ifBlank { null },
                "emergencyContactPhone" to emergencyContactPhone.trim().take(30).ifBlank { null },
                "depositAmount" to depositAmount.coerceAtLeast(0L),
                "baseAmount" to baseAmount,
                "discountAmount" to safeDiscount,
                "discountAuthorizedBy" to discountAuthorizedBy.trim().take(80).ifBlank { null },
                "pb1TaxAmount" to pb1TaxAmount,
                "qrisMdrAmount" to qrisMdrAmount,
                "totalPaid" to totalPaid,
                "paymentMethod" to paymentMethod.name,
                "staffId" to staffId,
                "staffName" to staffName.take(80),
                "voided" to false,
                "ktpPhotoId" to effectiveKtpId.takeIf { it.isNotBlank() },
                "ktpSyncStatus" to ktpStatus.takeIf { it.isNotBlank() },
                "checkInAtMillis" to checkInMillis,
                "dueAtMillis" to dueMillis,
                "clientCreatedAtMillis" to now,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            batch.set(txRef, txMap)

            val roomRef = wsRef.collection("rooms").document(room.id)
            val roomUpdateMap = mutableMapOf<String, Any>(
                "status" to newStatus,
                "currentGuestName" to cleanGuest.take(100),
                "currentGuestPhone" to guestPhone.trim().take(30),
                "currentPackageType" to packageType.name,
                "checkInAtMillis" to checkInMillis,
                "dueAtMillis" to dueMillis,
                "depositAmount" to (if (txType == TxType.EXTEND && depositAmount == 0L) room.depositAmount else depositAmount),
                "activeTransactionId" to txId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (emergencyContactName.isNotBlank()) {
                roomUpdateMap["emergencyContactName"] = emergencyContactName.trim().take(100)
            }
            if (emergencyContactPhone.isNotBlank()) {
                roomUpdateMap["emergencyContactPhone"] = emergencyContactPhone.trim().take(30)
            }
            if (effectiveKtpId.isNotBlank()) {
                roomUpdateMap["ktpPhotoId"] = effectiveKtpId
            }
            if (ktpStatus.isNotBlank()) {
                roomUpdateMap["ktpSyncStatus"] = ktpStatus
            }
            batch.update(roomRef, roomUpdateMap)

            if (linkedReservation != null) {
                batch.update(
                    wsRef.collection("reservations").document(linkedReservation.id),
                    mapOf(
                        "status" to ReservationStatus.CHECKED_IN.name,
                        "checkInTransactionId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            val actionType = if (safeDiscount > 0L) "MANUAL_DISCOUNT_${txType.name}" else txType.name
            val offline = !networkSyncMonitor.isOnline.value
            val summaryText = buildString {
                append("${txType.label} Kamar ${room.roomNumber} ($cleanGuest) • ${packageType.label} • Rp$totalPaid (${paymentMethod.label})")
                if (linkedReservation != null) append(" • Dari Booking ${linkedReservation.reservationCode}")
                if (dpAlreadyPaid > 0L) append(" (Potong DP Rp$dpAlreadyPaid)")
                if (safeDiscount > 0L) append(" • Diskon Rp$safeDiscount (ACC: $discountAuthorizedBy)")
                if (offline) append(" [Offline]")
            }.take(300)

            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to room.propertyId,
                    "actionType" to actionType,
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to "${room.propertyId}:${room.roomNumber}",
                    "summary" to summaryText,
                    "offlineQueued" to offline,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.WRITE, path)
            networkSyncMonitor.triggerAutoSync()

            Result.success(
                RoomTransaction(
                    id = txId,
                    workspaceId = workspace.id,
                    ownerUid = workspace.ownerUid,
                    memberUids = workspace.memberUids,
                    createdByUid = uid,
                    receiptNumber = receiptNumber,
                    propertyId = room.propertyId,
                    roomId = room.id,
                    roomNumber = room.roomNumber,
                    roomType = room.roomType,
                    txType = txType.name,
                    packageType = packageType.name,
                    guestName = cleanGuest,
                    guestPhone = guestPhone.trim(),
                    emergencyContactName = emergencyContactName.trim(),
                    emergencyContactPhone = emergencyContactPhone.trim(),
                    depositAmount = depositAmount,
                    baseAmount = baseAmount,
                    discountAmount = safeDiscount,
                    discountAuthorizedBy = discountAuthorizedBy,
                    pb1TaxAmount = pb1TaxAmount,
                    qrisMdrAmount = qrisMdrAmount,
                    totalPaid = totalPaid,
                    paymentMethod = paymentMethod.name,
                    staffId = staffId,
                    staffName = staffName,
                    voided = false,
                    ktpPhotoId = effectiveKtpId,
                    ktpSyncStatus = ktpStatus,
                    checkInAtMillis = checkInMillis,
                    dueAtMillis = dueMillis,
                    clientCreatedAtMillis = now
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun checkOutRoom(
        workspace: Workspace,
        room: RoomEntity,
        staffId: String,
        staffName: String,
        actorRole: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/rooms/${room.id}"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            val nextStatus = if (room.propertyId == PropertyCatalog.PROPERTY_IJEN) {
                RoomStatus.KOSONG.name
            } else {
                RoomStatus.KOTOR.name
            }

            batch.update(
                wsRef.collection("rooms").document(room.id),
                mapOf(
                    "status" to nextStatus,
                    "currentGuestName" to "",
                    "currentGuestPhone" to "",
                    "currentPackageType" to "",
                    "checkInAtMillis" to 0L,
                    "dueAtMillis" to 0L,
                    "emergencyContactName" to "",
                    "emergencyContactPhone" to "",
                    "depositAmount" to 0L,
                    "activeTransactionId" to "",
                    "ktpPhotoId" to "",
                    "ktpSyncStatus" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to room.propertyId,
                    "actionType" to "CHECK_OUT",
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to "${room.propertyId}:${room.roomNumber}",
                    "summary" to "Check-Out Kamar ${room.roomNumber} (${room.currentGuestName.ifBlank { "-" }}) -> Status $nextStatus",
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomStatusOnly(
        workspace: Workspace,
        room: RoomEntity,
        newStatus: RoomStatus,
        staffId: String,
        staffName: String,
        actorRole: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/rooms/${room.id}"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.update(
                wsRef.collection("rooms").document(room.id),
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to room.propertyId,
                    "actionType" to "ROOM_STATUS",
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to "${room.propertyId}:${room.roomNumber}",
                    "summary" to "Status Kamar ${room.roomNumber}: ${RoomStatus.fromRaw(room.status).label} -> ${newStatus.label}",
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private val callableFunctions: FirebaseFunctions by lazy {
        FirebaseFunctions.getInstance("asia-southeast1")
    }

    private val transactionOutboxCrypto: TransactionOutboxCrypto by lazy {
        TransactionOutboxCrypto()
    }

    private suspend fun persistCallableIntent(
        operation: String, workspaceId: String, key: String, payload: Map<String, Any?>
    ): Map<String, Any?> {
        val uid = requireUserId()
        val dao = transactionOutboxDao
            ?: throw IllegalStateException("Transaction outbox Room belum di-inject; callable ditolak fail-closed.")
        val encrypted = transactionOutboxCrypto.encrypt(uid, workspaceId, operation, key, payload)
        dao.insertIfAbsent(TransactionOutboxEntity(
            ownerUid = uid, workspaceId = workspaceId, operation = operation, idempotencyKey = key,
            snapshotCiphertext = encrypted.ciphertext, nonce = encrypted.nonce,
            payloadHash = encrypted.payloadHash, state = "PENDING",
            createdAtMillis = System.currentTimeMillis()
        ))
        val saved = dao.get(uid, workspaceId, operation, key)
            ?: throw IllegalStateException("Intent transaksi gagal dipersistenkan.")
        require(saved.payloadHash == encrypted.payloadHash) {
            "Idempotency key sudah terikat ke payload berbeda; transaksi diblokir."
        }
        // The persisted authenticated snapshot, not the caller's mutable map, is sent to Callable.
        transactionOutboxCrypto.decrypt(uid, workspaceId, operation, key,
            saved.snapshotCiphertext, saved.nonce, saved.payloadHash)
    }

    private suspend fun quarantineOutboxRow(
        dao: TransactionOutboxDao, uid: String, row: TransactionOutboxEntity, error: Throwable
    ) {
        dao.quarantine(uid, row.workspaceId, row.operation, row.idempotencyKey,
            (error.message ?: error.javaClass.simpleName).take(240))
    }

    private suspend fun markCallableIntentSucceeded(operation: String, workspaceId: String, key: String) {
        val uid = requireUserId()
        transactionOutboxDao?.markSucceeded(
            uid, workspaceId, operation, key, System.currentTimeMillis()
        )
    }

    suspend fun recoverPendingCallableIntents(): List<Pair<String, Map<String, Any?>>> {
        val uid = requireUserId()
        val dao = transactionOutboxDao
            ?: throw IllegalStateException("Transaction outbox Room belum di-inject.")
        val recovered = mutableListOf<Pair<String, Map<String, Any?>>>()
        for (row in dao.getPending(uid)) {
            try {
                require(row.ownerUid == uid && !row.quarantined) { "Outbox owner mismatch." }
                val payload = transactionOutboxCrypto.decrypt(uid, row.workspaceId, row.operation,
                    row.idempotencyKey, row.snapshotCiphertext, row.nonce, row.payloadHash)
                recovered += row.operation to payload
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (row.ownerUid == uid) quarantineOutboxRow(dao, uid, row, error)
            }
        }
        return recovered
    }

    suspend fun retryPendingCallableIntents(): List<Result<Map<String, Any?>>> {
        if (!BuildConfig.CALLABLE_P0_ENABLED) {
            throw IllegalStateException("Callable P0 belum diaktifkan pada build ini.")
        }
        val uid = requireUserId()
        val dao = transactionOutboxDao ?: throw IllegalStateException("Outbox DAO tidak tersedia.")
        val results = mutableListOf<Result<Map<String, Any?>>>()
        for (row in dao.getPending(uid)) {
            try {
                require(row.ownerUid == uid && !row.quarantined) { "Outbox owner mismatch." }
                val payload = transactionOutboxCrypto.decrypt(uid, row.workspaceId, row.operation,
                    row.idempotencyKey, row.snapshotCiphertext, row.nonce, row.payloadHash)
                require(payload["idempotencyKey"] == row.idempotencyKey) {
                    "Idempotency key snapshot mismatch."
                }
                val callable = when (row.operation) {
                    "voidTransaction" -> "voidTransaction"
                    "recordRoomTransaction" -> "recordRoomTransaction"
                    else -> throw IllegalArgumentException("Operasi outbox tidak diizinkan: ${row.operation}")
                }
                val result = invokeCallable(callable, payload)
                if (result.isSuccess) dao.markSucceeded(uid, row.workspaceId, row.operation,
                    row.idempotencyKey, System.currentTimeMillis())
                else dao.markError(uid, row.workspaceId, row.operation, row.idempotencyKey)
                results += result
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                quarantineOutboxRow(dao, uid, row, error)
                results += Result.failure(error)
            }
        }
        return results
    }

    private suspend fun invokeCallable(name: String, payload: Map<String, Any?>): Result<Map<String, Any?>> {
        return try {
            if (!BuildConfig.CALLABLE_P0_ENABLED) {
                throw IllegalStateException("Callable P0 belum diaktifkan pada build ini.")
            }
            val response = callableFunctions.getHttpsCallable(name).call(payload).await()
            val raw = response.data as? Map<*, *> ?: emptyMap<Any, Any>()
            Result.success(raw.entries.mapNotNull { (key, value) ->
                (key as? String)?.let { it to value }
            }.toMap())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyPinCallable(workspaceId: String, actorKey: String, pin: String): Result<Map<String, Any?>> =
        invokeCallable("verifyPin", mapOf("workspaceId" to workspaceId, "actorKey" to actorKey, "pin" to pin))

    suspend fun voidTransactionCallable(
        workspaceId: String, transactionId: String, reason: String, idempotencyKey: String
    ): Result<Map<String, Any?>> {
        val payload = mapOf("workspaceId" to workspaceId, "transactionId" to transactionId,
            "reason" to reason, "idempotencyKey" to idempotencyKey)
        val durablePayload = persistCallableIntent("voidTransaction", workspaceId, idempotencyKey, payload)
        val result = invokeCallable("voidTransaction", durablePayload)
        if (result.isSuccess) markCallableIntentSucceeded("voidTransaction", workspaceId, idempotencyKey)
        return result
    }

    suspend fun recordRoomTransactionCallable(payload: Map<String, Any?>): Result<Map<String, Any?>> {
        val workspaceId = payload["workspaceId"] as? String
            ?: throw IllegalArgumentException("workspaceId wajib tersedia.")
        val key = payload["idempotencyKey"] as? String
            ?: throw IllegalArgumentException("idempotencyKey wajib tersedia.")
        val durablePayload = persistCallableIntent("recordRoomTransaction", workspaceId, key, payload)
        val result = invokeCallable("recordRoomTransaction", durablePayload)
        if (result.isSuccess) markCallableIntentSucceeded("recordRoomTransaction", workspaceId, key)
        return result
    }
    suspend fun voidTransaction(
        workspace: Workspace,
        transaction: RoomTransaction,
        reason: String,
        authorizedBy: String,
        actorId: String,
        actorName: String,
        actorRole: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/transactions/${transaction.id}"
        return try {
            val uid = requireUserId()
            require(reason.isNotBlank()) { "Alasan pembatalan (Void) wajib diisi." }
            if (BuildConfig.CALLABLE_P0_ENABLED) {
                voidTransactionCallable(
                    workspaceId = workspace.id,
                    transactionId = transaction.id,
                    reason = reason.trim().take(200),
                    idempotencyKey = "void_${transaction.id}"
                ).getOrThrow()
                return Result.success(Unit)
            }
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.update(
                wsRef.collection("transactions").document(transaction.id),
                mapOf(
                    "voided" to true,
                    "voidReason" to reason.trim().take(200),
                    "voidAuthorizedBy" to authorizedBy.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to transaction.propertyId,
                    "actionType" to "VOID",
                    "actorId" to actorId,
                    "actorName" to actorName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to transaction.receiptNumber,
                    "summary" to "VOID ${transaction.receiptNumber} (Kamar ${transaction.roomNumber}, Rp${transaction.totalPaid}): $reason • ACC Owner: $authorizedBy".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addPettyCashEntry(
        workspace: Workspace,
        propertyId: String,
        entryType: PettyCashType,
        category: String,
        description: String,
        amount: Long,
        staffId: String,
        staffName: String,
        actorRole: String
    ): Result<Unit> {
        val entryId = "pc_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        val path = "workspaces/${workspace.id}/petty_cash/$entryId"
        return try {
            val uid = requireUserId()
            require(amount > 0L) { "Nominal harus lebih dari 0." }
            require(description.isNotBlank()) { "Keterangan wajib diisi." }
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.set(
                wsRef.collection("petty_cash").document(entryId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to propertyId,
                    "entryType" to entryType.name,
                    "category" to category.trim().ifBlank { "Operasional" }.take(60),
                    "description" to description.trim().take(200),
                    "amount" to amount,
                    "staffId" to staffId,
                    "staffName" to staffName.take(80),
                    "clientCreatedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to propertyId,
                    "actionType" to entryType.name,
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to propertyId,
                    "summary" to "${entryType.label}: $description (Rp$amount)".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.CREATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSingleRoomRates(
        workspace: Workspace,
        room: RoomEntity,
        primaryRate: Long,
        secondaryRate: Long,
        ownerName: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/rooms/${room.id}"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.update(
                wsRef.collection("rooms").document(room.id),
                mapOf(
                    "nightlyOrMonthlyRate" to primaryRate.coerceAtLeast(0L),
                    "transitOrWeeklyRate" to secondaryRate.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to room.propertyId,
                    "actionType" to "PRICE_CHANGE_SINGLE",
                    "actorId" to uid,
                    "actorName" to ownerName.take(80),
                    "actorRole" to "OWNER",
                    "targetRef" to "${room.propertyId}:${room.roomNumber}",
                    "summary" to "Ubah harga kamar ${room.roomNumber}: Utama Rp$primaryRate, Sekunder Rp$secondaryRate",
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBulkRoomTypeRates(
        workspace: Workspace,
        roomsToUpdate: List<RoomEntity>,
        propertyId: String,
        roomType: String,
        primaryRate: Long,
        secondaryRate: Long,
        ownerName: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/rooms"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            roomsToUpdate.forEach { room ->
                batch.update(
                    wsRef.collection("rooms").document(room.id),
                    mapOf(
                        "nightlyOrMonthlyRate" to primaryRate.coerceAtLeast(0L),
                        "transitOrWeeklyRate" to secondaryRate.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to propertyId,
                    "actionType" to "PRICE_CHANGE_BULK",
                    "actorId" to uid,
                    "actorName" to ownerName.take(80),
                    "actorRole" to "OWNER",
                    "targetRef" to "$propertyId:$roomType",
                    "summary" to "Ubah massal ${roomsToUpdate.size} kamar ($roomType): Utama Rp$primaryRate, Sekunder Rp$secondaryRate".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addStaffMember(
        workspace: Workspace,
        name: String,
        pinCode: String,
        assignedPropertyId: String,
        shiftName: String,
        ownerName: String
    ): Result<Unit> {
        val staffId = "staff_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val path = "workspaces/${workspace.id}/staff/$staffId"
        return try {
            val uid = requireUserId()
            require(name.isNotBlank()) { "Nama staf wajib diisi." }
            require(pinCode.length in 4..6 && pinCode.all { it.isDigit() }) { "PIN staf harus 4-6 digit angka." }
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.set(
                wsRef.collection("staff").document(staffId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "name" to name.trim().take(80),
                    "pinCode" to pinCode,
                    "assignedPropertyId" to assignedPropertyId,
                    "shiftName" to shiftName.trim().ifBlank { "Shift Umum" }.take(40),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to assignedPropertyId,
                    "actionType" to "STAFF_ADDED",
                    "actorId" to uid,
                    "actorName" to ownerName.take(80),
                    "actorRole" to "OWNER",
                    "targetRef" to staffId,
                    "summary" to "Tambah staf baru: ${name.trim()} di ${PropertyCatalog.branchById(assignedPropertyId).name} ($shiftName)".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.CREATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStaffProfile(
        workspace: Workspace,
        staff: StaffMember,
        newName: String,
        newPinCode: String,
        newPropertyId: String,
        newShiftName: String,
        ownerName: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/staff/${staff.id}"
        return try {
            val uid = requireUserId()
            require(newName.isNotBlank()) { "Nama staf wajib diisi." }
            require(newPinCode.length in 4..6 && newPinCode.all { it.isDigit() }) { "PIN harus 4-6 digit angka." }
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.update(
                wsRef.collection("staff").document(staff.id),
                mapOf(
                    "name" to newName.trim().take(80),
                    "pinCode" to newPinCode,
                    "assignedPropertyId" to newPropertyId,
                    "shiftName" to newShiftName.trim().ifBlank { "Shift Umum" }.take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to newPropertyId,
                    "actionType" to "STAFF_EDITED",
                    "actorId" to uid,
                    "actorName" to ownerName.take(80),
                    "actorRole" to "OWNER",
                    "targetRef" to staff.id,
                    "summary" to "Edit staf ${staff.name} -> ${newName.trim()} (${PropertyCatalog.branchById(newPropertyId).name}, $newShiftName)".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setStaffActiveStatus(
        workspace: Workspace,
        staff: StaffMember,
        active: Boolean,
        ownerName: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/staff/${staff.id}"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            val updatePayload = mutableMapOf<String, Any>(
                "active" to active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!active) {
                updatePayload["resignedAtMillis"] = now
            }

            batch.update(wsRef.collection("staff").document(staff.id), updatePayload)

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            val actionType = if (active) "STAFF_REACTIVATED" else "STAFF_DEACTIVATED_RESIGN"
            val summaryText = if (active) {
                "Aktifkan kembali akun staf ${staff.name}"
            } else {
                "Nonaktifkan staf resign: ${staff.name} (Force Logout aktif; riwayat transaksi tetap utuh)"
            }

            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to staff.assignedPropertyId,
                    "actionType" to actionType,
                    "actorId" to uid,
                    "actorName" to ownerName.take(80),
                    "actorRole" to "OWNER",
                    "targetRef" to staff.id,
                    "summary" to summaryText.take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordShiftHandover(
        workspace: Workspace,
        propertyId: String,
        outgoingStaff: StaffMember,
        incomingStaff: StaffMember,
        expectedCash: Long,
        actualCash: Long,
        notes: String
    ): Result<Unit> {
        val handoverId = "sh_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val path = "workspaces/${workspace.id}/shift_handovers/$handoverId"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val discrepancy = actualCash - expectedCash
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            batch.set(
                wsRef.collection("shift_handovers").document(handoverId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to propertyId,
                    "outgoingStaffId" to outgoingStaff.id,
                    "outgoingStaffName" to outgoingStaff.name.take(80),
                    "incomingStaffId" to incomingStaff.id,
                    "incomingStaffName" to incomingStaff.name.take(80),
                    "expectedCash" to expectedCash,
                    "actualCash" to actualCash.coerceAtLeast(0L),
                    "discrepancy" to discrepancy,
                    "notes" to notes.trim().take(300),
                    "clientCreatedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            val discrepancyLabel = when {
                discrepancy == 0L -> "Sesuai (Selisih Rp0)"
                discrepancy > 0L -> "Lebih +Rp$discrepancy"
                else -> "Kurang -Rp${kotlin.math.abs(discrepancy)}"
            }
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to propertyId,
                    "actionType" to "SHIFT_HANDOVER",
                    "actorId" to outgoingStaff.id,
                    "actorName" to outgoingStaff.name.take(80),
                    "actorRole" to "STAFF",
                    "targetRef" to incomingStaff.id,
                    "summary" to "Oper Shift: ${outgoingStaff.name} -> ${incomingStaff.name} | Kas Fisik Rp$actualCash vs Sistem Rp$expectedCash ($discrepancyLabel)".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.CREATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createReservation(
        workspace: Workspace,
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
        staffId: String,
        staffName: String,
        actorRole: String
    ): Result<Pair<RoomReservation, RoomTransaction?>> {
        val now = System.currentTimeMillis()
        val resId = "rsv_${now}_${UUID.randomUUID().toString().take(5)}"
        val path = "workspaces/${workspace.id}/reservations/$resId"
        return try {
            val uid = requireUserId()
            val cleanGuest = guestName.trim()
            require(cleanGuest.isNotBlank()) { "Nama pemesan wajib diisi." }
            val count = durationCount.coerceIn(1, 60)
            val branch = PropertyCatalog.branchById(room.propertyId)

            val unitRate = when (packageType) {
                PackageType.HARIAN, PackageType.BULANAN -> room.nightlyOrMonthlyRate
                PackageType.TRANSIT_6H, PackageType.MINGGUAN -> room.transitOrWeeklyRate
            }
            val estimatedTotal = unitRate * count
            val safeDp = downPaymentAmount.coerceIn(0L, estimatedTotal)

            val durationMillis = when (packageType) {
                PackageType.HARIAN -> count * 24L * 60L * 60L * 1000L
                PackageType.TRANSIT_6H -> count * 6L * 60L * 60L * 1000L
                PackageType.BULANAN -> count * 30L * 24L * 60L * 60L * 1000L
                PackageType.MINGGUAN -> count * 7L * 24L * 60L * 60L * 1000L
            }
            val checkOutDateMillis = checkInDateMillis + durationMillis

            val datePrefix = SimpleDateFormat("yyMMdd", Locale.US).format(Date(checkInDateMillis))
            val reservationCode = "RSV-$datePrefix-${resId.takeLast(4).uppercase(Locale.ROOT)}"

            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            var dpTx: RoomTransaction? = null
            var dpTxId = ""
            if (safeDp > 0L) {
                dpTxId = "tx_${now}_${UUID.randomUUID().toString().take(6)}"
                val receiptNumber = "DP-$datePrefix-${dpTxId.takeLast(5).uppercase(Locale.ROOT)}"
                val pb1TaxAmount = if (branch.pb1Percent > 0.0) {
                    kotlin.math.round(safeDp * branch.pb1Percent).toLong()
                } else 0L
                val qrisMdrAmount = if (downPaymentMethod == PaymentMethod.QRIS) {
                    kotlin.math.round(safeDp * 0.007).toLong()
                } else 0L

                val txMap = mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "receiptNumber" to receiptNumber,
                    "propertyId" to room.propertyId,
                    "roomId" to room.id,
                    "roomNumber" to room.roomNumber,
                    "roomType" to room.roomType,
                    "txType" to TxType.BOOKING_DP.name,
                    "packageType" to packageType.name,
                    "guestName" to cleanGuest.take(100),
                    "guestPhone" to guestPhone.trim().take(30),
                    "depositAmount" to 0L,
                    "baseAmount" to safeDp,
                    "discountAmount" to 0L,
                    "pb1TaxAmount" to pb1TaxAmount,
                    "qrisMdrAmount" to qrisMdrAmount,
                    "totalPaid" to safeDp,
                    "paymentMethod" to downPaymentMethod.name,
                    "staffId" to staffId,
                    "staffName" to staffName.take(80),
                    "voided" to false,
                    "checkInAtMillis" to checkInDateMillis,
                    "dueAtMillis" to checkOutDateMillis,
                    "clientCreatedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(wsRef.collection("transactions").document(dpTxId), txMap)

                dpTx = RoomTransaction(
                    id = dpTxId,
                    workspaceId = workspace.id,
                    ownerUid = workspace.ownerUid,
                    memberUids = workspace.memberUids,
                    createdByUid = uid,
                    receiptNumber = receiptNumber,
                    propertyId = room.propertyId,
                    roomId = room.id,
                    roomNumber = room.roomNumber,
                    roomType = room.roomType,
                    txType = TxType.BOOKING_DP.name,
                    packageType = packageType.name,
                    guestName = cleanGuest,
                    guestPhone = guestPhone.trim(),
                    depositAmount = 0L,
                    baseAmount = safeDp,
                    discountAmount = 0L,
                    pb1TaxAmount = pb1TaxAmount,
                    qrisMdrAmount = qrisMdrAmount,
                    totalPaid = safeDp,
                    paymentMethod = downPaymentMethod.name,
                    staffId = staffId,
                    staffName = staffName,
                    voided = false,
                    checkInAtMillis = checkInDateMillis,
                    dueAtMillis = checkOutDateMillis,
                    clientCreatedAtMillis = now
                )
            }

            val resMap = mutableMapOf<String, Any>(
                "workspaceId" to workspace.id,
                "ownerUid" to workspace.ownerUid,
                "memberUids" to workspace.memberUids,
                "createdByUid" to uid,
                "reservationCode" to reservationCode,
                "propertyId" to room.propertyId,
                "roomId" to room.id,
                "roomNumber" to room.roomNumber,
                "roomType" to room.roomType,
                "packageType" to packageType.name,
                "durationCount" to count,
                "bookingChannel" to bookingChannel.name,
                "guestName" to cleanGuest.take(100),
                "guestPhone" to guestPhone.trim().take(30),
                "checkInDateMillis" to checkInDateMillis,
                "checkOutDateMillis" to checkOutDateMillis,
                "estimatedTotal" to estimatedTotal,
                "downPaymentAmount" to safeDp,
                "downPaymentMethod" to downPaymentMethod.name,
                "status" to ReservationStatus.TERJADWAL.name,
                "notes" to notes.trim().take(300),
                "staffId" to staffId,
                "staffName" to staffName.take(80),
                "clientCreatedAtMillis" to now,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (dpTxId.isNotBlank()) {
                resMap["dpTransactionId"] = dpTxId
            }
            batch.set(wsRef.collection("reservations").document(resId), resMap)

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            val offline = !networkSyncMonitor.isOnline.value
            val dateLabel = SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag("id-ID")).format(Date(checkInDateMillis))
            val dpNote = if (safeDp > 0L) " • DP Rp$safeDp (${downPaymentMethod.label})" else " • Tanpa DP"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to room.propertyId,
                    "actionType" to "RESERVATION_CREATED",
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to reservationCode,
                    "summary" to "Booking ${bookingChannel.label} Kamar ${room.roomNumber} ($cleanGuest) tgl $dateLabel$dpNote".take(300),
                    "offlineQueued" to offline,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.CREATE, path)

            val reservation = RoomReservation(
                id = resId,
                workspaceId = workspace.id,
                ownerUid = workspace.ownerUid,
                memberUids = workspace.memberUids,
                createdByUid = uid,
                reservationCode = reservationCode,
                propertyId = room.propertyId,
                roomId = room.id,
                roomNumber = room.roomNumber,
                roomType = room.roomType,
                packageType = packageType.name,
                durationCount = count,
                bookingChannel = bookingChannel.name,
                guestName = cleanGuest,
                guestPhone = guestPhone.trim(),
                checkInDateMillis = checkInDateMillis,
                checkOutDateMillis = checkOutDateMillis,
                estimatedTotal = estimatedTotal,
                downPaymentAmount = safeDp,
                downPaymentMethod = downPaymentMethod.name,
                status = ReservationStatus.TERJADWAL.name,
                notes = notes.trim(),
                dpTransactionId = dpTxId,
                staffId = staffId,
                staffName = staffName,
                clientCreatedAtMillis = now
            )
            Result.success(reservation to dpTx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReservationStatus(
        workspace: Workspace,
        reservation: RoomReservation,
        newStatus: ReservationStatus,
        reasonNote: String,
        staffId: String,
        staffName: String,
        actorRole: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/reservations/${reservation.id}"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()

            val updatedNote = if (reasonNote.isNotBlank()) {
                listOf(reservation.notes, reasonNote.trim()).filter { it.isNotBlank() }.joinToString(" | ").take(300)
            } else {
                reservation.notes
            }

            batch.update(
                wsRef.collection("reservations").document(reservation.id),
                mapOf(
                    "status" to newStatus.name,
                    "notes" to updatedNote,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val logId = "log_${now}_${UUID.randomUUID().toString().take(5)}"
            batch.set(
                wsRef.collection("audit_logs").document(logId),
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberUids" to workspace.memberUids,
                    "createdByUid" to uid,
                    "propertyId" to reservation.propertyId,
                    "actionType" to "RESERVATION_${newStatus.name}",
                    "actorId" to staffId,
                    "actorName" to staffName.take(80),
                    "actorRole" to actorRole,
                    "targetRef" to reservation.reservationCode,
                    "summary" to "Reservasi ${reservation.reservationCode} (Kamar ${reservation.roomNumber}, ${reservation.guestName}) -> ${newStatus.label}${if (reasonNote.isNotBlank()) ": $reasonNote" else ""}".take(300),
                    "offlineQueued" to !networkSyncMonitor.isOnline.value,
                    "clientTimestampMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            commitOfflineFriendly(batch.commit(), OperationType.UPDATE, path)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
