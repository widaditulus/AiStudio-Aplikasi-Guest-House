package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.BookingChannel
import com.example.data.model.PackageType
import com.example.data.model.PropertyCatalog
import com.example.data.model.RoomEntity
import com.example.data.model.RoomReservation
import com.example.data.model.RoomStatus
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Formatters {
    private val idLocale = Locale.forLanguageTag("id-ID")

    private val idrFormat = NumberFormat.getCurrencyInstance(idLocale).apply {
        maximumFractionDigits = 0
    }

    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
    private val shortDateFormat = SimpleDateFormat("dd MMM yyyy", idLocale)
    private val timeOnlyFormat = SimpleDateFormat("HH:mm", idLocale)

    fun rupiah(amount: Long): String {
        val formatted = idrFormat.format(amount)
        return formatted.replace("Rp", "Rp ").replace("  ", " ")
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "-"
        return dateTimeFormat.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        if (millis <= 0L) return "-"
        return shortDateFormat.format(Date(millis))
    }

    fun formatTime(millis: Long): String {
        if (millis <= 0L) return "-"
        return timeOnlyFormat.format(Date(millis))
    }

    /**
     * Converts Indonesian local numbers (08xxx / +628xxx / 8xxx) into 628xxx format.
     */
    fun normalizeIndonesiaPhone(rawPhone: String): String {
        val digits = rawPhone.filter { it.isDigit() }
        if (digits.isBlank()) return ""
        return when {
            digits.startsWith("62") -> digits
            digits.startsWith("0") -> "62" + digits.drop(1)
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
    }

    fun effectiveKosStatus(room: RoomEntity, nowMillis: Long = System.currentTimeMillis()): RoomStatus {
        val base = RoomStatus.fromRaw(room.status)
        if (room.propertyId != PropertyCatalog.PROPERTY_IJEN) return base
        if (base == RoomStatus.KOSONG || room.currentGuestName.isBlank()) return RoomStatus.KOSONG
        if (room.dueAtMillis <= 0L) return base
        val diffDays = (room.dueAtMillis - nowMillis) / (24L * 60L * 60L * 1000L)
        return when {
            nowMillis > room.dueAtMillis -> RoomStatus.MENUNGGAK
            diffDays <= 3L -> RoomStatus.JATUH_TEMPO_H3
            else -> RoomStatus.LUNAS
        }
    }

    fun openWhatsAppKosReminder(context: Context, room: RoomEntity) {
        val phone62 = normalizeIndonesiaPhone(room.currentGuestPhone)
        val status = effectiveKosStatus(room)
        val dueText = formatShortDate(room.dueAtMillis)
        val msg = buildString {
            append("Halo Kak ${room.currentGuestName}, pengingat sewa Kos Ijen kamar ${room.roomNumber} (${room.roomType}). ")
            if (status == RoomStatus.MENUNGGAK) {
                append("Masa sewa telah melewati jatuh tempo ($dueText). ")
            } else {
                append("Jatuh tempo sewa pada $dueText. ")
            }
            append("Tarif ${rupiah(room.nightlyOrMonthlyRate)}/bulan. Mohon konfirmasi pembayaran atau perpanjangan. Terima kasih.")
        }
        val uri = if (phone62.isNotBlank()) {
            Uri.parse("https://wa.me/$phone62?text=${Uri.encode(msg)}")
        } else {
            Uri.parse("https://wa.me/?text=${Uri.encode(msg)}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Kirim Pengingat WhatsApp"))
    }

    fun startOfLocalDayMillis(millis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfLocalDayMillis(millis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun combineUtcDateWithLocalHour(utcDateMillis: Long, hourOfDay: Int, minute: Int = 0): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcDateMillis
        }
        val localCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun localDateToUtcMidnight(localMillis: Long): Long {
        val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, localCal.get(Calendar.YEAR))
            set(Calendar.MONTH, localCal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, localCal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return utcCal.timeInMillis
    }

    fun openWhatsAppReservationConfirmation(context: Context, reservation: RoomReservation) {
        val branch = PropertyCatalog.branchById(reservation.propertyId)
        val phone62 = normalizeIndonesiaPhone(reservation.guestPhone)
        val remaining = (reservation.estimatedTotal - reservation.downPaymentAmount).coerceAtLeast(0L)
        val pkgLabel = PackageType.fromRaw(reservation.packageType).label
        val channelLabel = BookingChannel.fromRaw(reservation.bookingChannel).label
        val msg = buildString {
            append("Halo Kak ${reservation.guestName}, konfirmasi reservasi kamar di ${branch.name} (${branch.address}):\n")
            append("• Kode Booking: ${reservation.reservationCode}\n")
            append("• Kamar: ${reservation.roomNumber} (${reservation.roomType})\n")
            append("• Paket: $pkgLabel (${reservation.durationCount}x)\n")
            append("• Check-In: ${formatDateTime(reservation.checkInDateMillis)}\n")
            append("• Check-Out: ${formatDateTime(reservation.checkOutDateMillis)}\n")
            append("• Total Tarif: ${rupiah(reservation.estimatedTotal)}\n")
            if (reservation.downPaymentAmount > 0L) {
                append("• DP Diterima: ${rupiah(reservation.downPaymentAmount)}\n")
                append("• Sisa Pelunasan saat Check-In: ${rupiah(remaining)}\n")
            } else {
                append("• Pembayaran saat Check-In: ${rupiah(remaining)}\n")
            }
            if (reservation.notes.isNotBlank()) {
                append("• Catatan ($channelLabel): ${reservation.notes}\n")
            }
            append("Mohon tunjukkan pesan ini saat tiba di lokasi. Terima kasih!")
        }
        val uri = if (phone62.isNotBlank()) {
            Uri.parse("https://wa.me/$phone62?text=${Uri.encode(msg)}")
        } else {
            Uri.parse("https://wa.me/?text=${Uri.encode(msg)}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Kirim Konfirmasi Reservasi WhatsApp"))
    }
}
