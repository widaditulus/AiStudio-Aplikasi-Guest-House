package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PropertyType {
    PENGINAPAN,
    KOS
}

enum class RoomStatus(val label: String) {
    SIAP_HUNI("Siap Huni"),
    TERISI_HARIAN("Terisi Harian"),
    TERISI_TRANSIT("Transit 6 Jam"),
    KOTOR("Kotor"),
    KOSONG("Kosong"),
    LUNAS("Lunas"),
    JATUH_TEMPO_H3("Jatuh Tempo H-3"),
    MENUNGGAK("Menunggak");

    companion object {
        fun fromRaw(raw: String?): RoomStatus =
            entries.firstOrNull { it.name == raw } ?: SIAP_HUNI
    }
}

enum class PackageType(val label: String) {
    HARIAN("Harian (Malam)"),
    TRANSIT_6H("Transit 6 Jam"),
    BULANAN("Sewa Bulanan"),
    MINGGUAN("Sewa Mingguan");

    companion object {
        fun fromRaw(raw: String?): PackageType =
            entries.firstOrNull { it.name == raw } ?: HARIAN
    }
}

enum class PaymentMethod(val label: String) {
    TUNAI("Tunai"),
    QRIS("QRIS"),
    TRANSFER("Transfer");

    companion object {
        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name == raw } ?: TUNAI
    }
}

enum class TxType(val label: String) {
    CHECK_IN("Check-In"),
    EXTEND("Perpanjang"),
    KOS_PAYMENT("Sewa Kos"),
    CHECK_OUT("Check-Out"),
    BOOKING_DP("DP Reservasi");

    companion object {
        fun fromRaw(raw: String?): TxType =
            entries.firstOrNull { it.name == raw } ?: CHECK_IN
    }
}

enum class BookingChannel(val label: String) {
    TELEPON("Telepon"),
    WHATSAPP("WhatsApp / Chat"),
    WALK_IN("Datang Langsung"),
    LAINNYA("Lainnya");

    companion object {
        fun fromRaw(raw: String?): BookingChannel =
            entries.firstOrNull { it.name == raw } ?: WHATSAPP
    }
}

enum class ReservationStatus(val label: String) {
    TERJADWAL("Terjadwal"),
    CHECKED_IN("Sudah Check-In"),
    DIBATALKAN("Dibatalkan"),
    NO_SHOW("Tidak Datang");

    companion object {
        fun fromRaw(raw: String?): ReservationStatus =
            entries.firstOrNull { it.name == raw } ?: TERJADWAL
    }
}

enum class PettyCashType(val label: String) {
    PETTY_CASH_OUT("Petty Cash Keluar"),
    SETORAN_KAS_KOS("Setoran Kas Kos");

    companion object {
        fun fromRaw(raw: String?): PettyCashType =
            entries.firstOrNull { it.name == raw } ?: PETTY_CASH_OUT
    }
}

data class PropertyBranch(
    val id: String,
    val name: String,
    val address: String,
    val type: PropertyType,
    val pb1Percent: Double,
    val totalRooms: Int
)

@Keep
@IgnoreExtraProperties
data class Workspace(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val ownerName: String = "",
    val ownerPin: String = "1234",
    val inviteCode: String = "",
    val lastJoinCode: String? = null,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomEntity(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val propertyId: String = "",
    val roomNumber: String = "",
    val roomType: String = "",
    val floorLabel: String = "",
    val nightlyOrMonthlyRate: Long = 0L,
    val transitOrWeeklyRate: Long = 0L,
    val status: String = RoomStatus.SIAP_HUNI.name,
    val currentGuestName: String = "",
    val currentGuestPhone: String = "",
    val currentPackageType: String = "",
    val checkInAtMillis: Long = 0L,
    val dueAtMillis: Long = 0L,
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val depositAmount: Long = 0L,
    val activeTransactionId: String = "",
    val ktpPhotoId: String = "",
    val ktpSyncStatus: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StaffMember(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val pinCode: String = "",
    val assignedPropertyId: String = "pulosari",
    val shiftName: String = "Shift Pagi",
    val active: Boolean = true,
    val resignedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomTransaction(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val receiptNumber: String = "",
    val propertyId: String = "",
    val roomId: String = "",
    val roomNumber: String = "",
    val roomType: String = "",
    val txType: String = TxType.CHECK_IN.name,
    val packageType: String = PackageType.HARIAN.name,
    val guestName: String = "",
    val guestPhone: String = "",
    val emergencyContactName: String = "",
    val emergencyContactPhone: String = "",
    val depositAmount: Long = 0L,
    val baseAmount: Long = 0L,
    val discountAmount: Long = 0L,
    val discountAuthorizedBy: String = "",
    val pb1TaxAmount: Long = 0L,
    val qrisMdrAmount: Long = 0L,
    val totalPaid: Long = 0L,
    val paymentMethod: String = PaymentMethod.TUNAI.name,
    val staffId: String = "",
    val staffName: String = "",
    val voided: Boolean = false,
    val voidReason: String = "",
    val voidAuthorizedBy: String = "",
    val ktpPhotoId: String = "",
    val ktpSyncStatus: String = "",
    val checkInAtMillis: Long = 0L,
    val dueAtMillis: Long = 0L,
    val clientCreatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SyncedTransaction(
    val transaction: RoomTransaction,
    val pendingServerWrite: Boolean
)

@Keep
@IgnoreExtraProperties
data class PettyCashEntry(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val propertyId: String = "",
    val entryType: String = PettyCashType.PETTY_CASH_OUT.name,
    val category: String = "",
    val description: String = "",
    val amount: Long = 0L,
    val staffId: String = "",
    val staffName: String = "",
    val clientCreatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogEntry(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val propertyId: String = "",
    val actionType: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val actorRole: String = "",
    val targetRef: String = "",
    val summary: String = "",
    val offlineQueued: Boolean = false,
    val clientTimestampMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShiftHandover(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val propertyId: String = "",
    val outgoingStaffId: String = "",
    val outgoingStaffName: String = "",
    val incomingStaffId: String = "",
    val incomingStaffName: String = "",
    val expectedCash: Long = 0L,
    val actualCash: Long = 0L,
    val discrepancy: Long = 0L,
    val notes: String = "",
    val clientCreatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomReservation(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    val reservationCode: String = "",
    val propertyId: String = "",
    val roomId: String = "",
    val roomNumber: String = "",
    val roomType: String = "",
    val packageType: String = PackageType.HARIAN.name,
    val durationCount: Int = 1,
    val bookingChannel: String = BookingChannel.WHATSAPP.name,
    val guestName: String = "",
    val guestPhone: String = "",
    val checkInDateMillis: Long = 0L,
    val checkOutDateMillis: Long = 0L,
    val estimatedTotal: Long = 0L,
    val downPaymentAmount: Long = 0L,
    val downPaymentMethod: String = PaymentMethod.TRANSFER.name,
    val status: String = ReservationStatus.TERJADWAL.name,
    val notes: String = "",
    val dpTransactionId: String = "",
    val checkInTransactionId: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val clientCreatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface ActiveRoleSession {
    data class Owner(val ownerName: String) : ActiveRoleSession
    data class Staff(val staff: StaffMember) : ActiveRoleSession
}

data class FinancialSummary(
    val grossRevenue: Long = 0L,
    val qrisMdrTotal: Long = 0L,
    val pb1TaxTotal: Long = 0L,
    val pettyCashTotal: Long = 0L,
    val kosDepositHandoverTotal: Long = 0L,
    val netProfitOwner: Long = 0L,
    val cashInStaffDrawer: Long = 0L,
    val qrisAndTransferInOwnerBank: Long = 0L,
    val activeDepositHeld: Long = 0L
)
