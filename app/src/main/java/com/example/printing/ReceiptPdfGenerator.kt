package com.example.printing

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.PackageType
import com.example.data.model.PaymentMethod
import com.example.data.model.PropertyCatalog
import com.example.data.model.RoomTransaction
import com.example.data.model.TxType
import com.example.util.Formatters
import java.io.File
import java.io.FileOutputStream

object ReceiptPdfGenerator {

    fun generatePdfReceipt(context: Context, tx: RoomTransaction): Result<File> {
        return try {
            val branch = PropertyCatalog.branchById(tx.propertyId)
            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(420, 640, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            val bgPaint = Paint().apply { color = Color.parseColor("#FAF8F4") }
            canvas.drawRect(0f, 0f, 420f, 640f, bgPaint)

            val headerPaint = Paint().apply { color = Color.parseColor("#0F3D3E") }
            canvas.drawRect(0f, 0f, 420f, 108f, headerPaint)

            val titlePaint = Paint().apply {
                color = Color.WHITE
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }
            val subHeaderPaint = Paint().apply {
                color = Color.parseColor("#D2ECEB")
                textSize = 12f
                isAntiAlias = true
            }
            val badgePaint = Paint().apply {
                color = Color.parseColor("#1B8A5A")
                isAntiAlias = true
            }
            val labelPaint = Paint().apply {
                color = Color.parseColor("#5C6666")
                textSize = 11.5f
                isAntiAlias = true
            }
            val valuePaint = Paint().apply {
                color = Color.parseColor("#171E1E")
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#DAD4C8")
                strokeWidth = 1.2f
            }
            val totalPaint = Paint().apply {
                color = Color.parseColor("#0F3D3E")
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }

            val isBookingDp = tx.txType == TxType.BOOKING_DP.name
            canvas.drawText(branch.name, 28f, 44f, titlePaint)
            canvas.drawText(branch.address, 28f, 66f, subHeaderPaint)
            canvas.drawText(if (isBookingDp) "BUKTI DP RESERVASI" else "BUKTI TRANSAKSI RESMI", 28f, 88f, subHeaderPaint)

            // LUNAS / DP stamp pill
            canvas.drawRoundRect(300f, 34f, 394f, 62f, 8f, 8f, badgePaint)
            val lunasPaint = Paint().apply {
                color = Color.WHITE
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
            }
            val badgeText = when {
                tx.voided -> "VOID"
                isBookingDp -> "DP BOOKING"
                else -> "LUNAS"
            }
            canvas.drawText(badgeText, 347f, 53f, lunasPaint)

            var y = 142f
            fun drawPair(label: String, value: String) {
                canvas.drawText(label, 28f, y, labelPaint)
                canvas.drawText(value, 165f, y, valuePaint)
                y += 26f
            }

            drawPair("Nomor Nota", tx.receiptNumber)
            drawPair("Tanggal & Jam", Formatters.formatDateTime(tx.clientCreatedAtMillis))
            drawPair("Nama Tamu", tx.guestName)
            if (tx.guestPhone.isNotBlank()) {
                drawPair("No. WhatsApp", Formatters.normalizeIndonesiaPhone(tx.guestPhone))
            }
            drawPair("Kamar / Tipe", "${tx.roomNumber} • ${tx.roomType}")
            drawPair("Paket Sewa", PackageType.fromRaw(tx.packageType).label)
            if (isBookingDp) {
                drawPair("Jadwal Check-In", Formatters.formatDateTime(tx.checkInAtMillis))
            }
            val dueLabel = if (tx.propertyId == PropertyCatalog.PROPERTY_IJEN) "Jatuh Tempo" else "Batas Check-Out"
            drawPair(dueLabel, Formatters.formatDateTime(tx.dueAtMillis))
            drawPair("Metode Bayar", PaymentMethod.fromRaw(tx.paymentMethod).label)
            drawPair("Petugas", tx.staffName)

            y += 6f
            canvas.drawLine(28f, y, 392f, y, linePaint)
            y += 28f

            fun drawMoneyRow(label: String, amountText: String) {
                canvas.drawText(label, 28f, y, labelPaint)
                val rightPaint = Paint(valuePaint).apply { textAlign = Paint.Align.RIGHT }
                canvas.drawText(amountText, 392f, y, rightPaint)
                y += 24f
            }

            drawMoneyRow(if (isBookingDp) "Uang Muka (DP) Reservasi" else "Tarif Kamar", Formatters.rupiah(tx.baseAmount))
            if (tx.discountAmount > 0L) {
                drawMoneyRow("Diskon Manual", "-${Formatters.rupiah(tx.discountAmount)}")
            }
            if (tx.depositAmount > 0L) {
                drawMoneyRow("Uang Jaminan / Deposit", Formatters.rupiah(tx.depositAmount))
            }
            if (tx.pb1TaxAmount > 0L) {
                drawMoneyRow("Alokasi Pajak Hotel PB1 (10%)", Formatters.rupiah(tx.pb1TaxAmount))
            }

            y += 6f
            canvas.drawLine(28f, y, 392f, y, linePaint)
            y += 34f

            canvas.drawText("TOTAL DIBAYAR", 28f, y, valuePaint)
            val totalRightPaint = Paint(totalPaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText(Formatters.rupiah(tx.totalPaid), 392f, y, totalRightPaint)

            y += 50f
            val footerPaint = Paint(labelPaint).apply {
                textAlign = Paint.Align.CENTER
                textSize = 10.5f
            }
            canvas.drawText("Dokumen ini dicetak secara offline-first oleh LivingOps.", 210f, y, footerPaint)
            canvas.drawText("Terima kasih atas kepercayaan Anda menginap di ${branch.name}.", 210f, y + 16f, footerPaint)

            doc.finishPage(page)

            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val pdfFile = File(dir, "struk_${tx.receiptNumber}.pdf")
            FileOutputStream(pdfFile).use { fos ->
                doc.writeTo(fos)
            }
            doc.close()
            Result.success(pdfFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sendReceiptPdfToWhatsApp(
        context: Context,
        tx: RoomTransaction,
        overridePhone: String? = null
    ): Result<Unit> {
        val pdfResult = generatePdfReceipt(context, tx)
        val pdfFile = pdfResult.getOrElse { return Result.failure(it) }
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val branch = PropertyCatalog.branchById(tx.propertyId)
        val normalizedPhone = Formatters.normalizeIndonesiaPhone(overridePhone ?: tx.guestPhone)
        val caption = "Halo ${tx.guestName}, berikut struk resmi ${branch.name} (${tx.receiptNumber}) " +
            "untuk kamar ${tx.roomNumber}. Total lunas ${Formatters.rupiah(tx.totalPaid)}."

        val pm = context.packageManager
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            if (normalizedPhone.isNotBlank()) {
                putExtra("jid", "$normalizedPhone@s.whatsapp.net")
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val whatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in whatsappPackages) {
            val targeted = Intent(baseIntent).setPackage(pkg)
            if (targeted.resolveActivity(pm) != null) {
                context.startActivity(targeted)
                return Result.success(Unit)
            }
        }

        // Fallback to system share chooser if WhatsApp is not installed (e.g. emulator)
        val chooser = Intent.createChooser(baseIntent, "Kirim Struk PDF ke WhatsApp Tamu").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return Result.success(Unit)
    }
}
