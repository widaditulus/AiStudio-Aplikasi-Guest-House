package com.example.printing

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.FinancialSummary
import com.example.data.model.PettyCashEntry
import com.example.data.model.PropertyCatalog
import com.example.data.model.SyncedTransaction
import com.example.util.Formatters
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExportManager {
    fun exportFinancialReportCsv(
        context: Context,
        transactions: List<SyncedTransaction>,
        pettyCash: List<PettyCashEntry>,
        summary: FinancialSummary
    ): Result<Unit> {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val csvFile = File(dir, "laporan_keuangan_livingops_$stamp.csv")

            val sb = StringBuilder()
            sb.appendLine("RINGKASAN KEUANGAN LIVINGOPS")
            sb.appendLine("Gross Revenue,${summary.grossRevenue}")
            sb.appendLine("Potongan QRIS MDR (0.7%),${summary.qrisMdrTotal}")
            sb.appendLine("Alokasi Pajak Hotel PB1 (10%),${summary.pb1TaxTotal}")
            sb.appendLine("Petty Cash Keluar,${summary.pettyCashTotal}")
            sb.appendLine("Setoran Kas Kos Ijen,${summary.kosDepositHandoverTotal}")
            sb.appendLine("Keuntungan Bersih Owner,${summary.netProfitOwner}")
            sb.appendLine("Tunai di Laci Staf,${summary.cashInStaffDrawer}")
            sb.appendLine("QRIS & Transfer di Rekening Owner,${summary.qrisAndTransferInOwnerBank}")
            sb.appendLine()

            sb.appendLine("RIWAYAT TRANSAKSI KAMAR")
            sb.appendLine("No Nota,Tanggal,Cabang,Kamar,Tipe,Jenis,Paket,Tamu,Metode,Tarif Dasar,Diskon,PB1,QRIS MDR,Deposit,Total Lunas,Petugas,Status Void,Status Sinkron")
            transactions.forEach { item ->
                val tx = item.transaction
                val branch = PropertyCatalog.branchById(tx.propertyId).name
                val syncLabel = if (item.pendingServerWrite) "Antrean Lokal" else "Tersinkron"
                sb.appendLine(
                    listOf(
                        tx.receiptNumber,
                        Formatters.formatDateTime(tx.clientCreatedAtMillis),
                        branch,
                        tx.roomNumber,
                        tx.roomType,
                        tx.txType,
                        tx.packageType,
                        escapeCsv(tx.guestName),
                        tx.paymentMethod,
                        tx.baseAmount,
                        tx.discountAmount,
                        tx.pb1TaxAmount,
                        tx.qrisMdrAmount,
                        tx.depositAmount,
                        tx.totalPaid,
                        escapeCsv(tx.staffName),
                        if (tx.voided) "VOID" else "AKTIF",
                        syncLabel
                    ).joinToString(",")
                )
            }
            sb.appendLine()

            sb.appendLine("PETTY CASH & SETORAN KAS KOS")
            sb.appendLine("Tanggal,Cabang,Jenis,Kategori,Keterangan,Nominal,Petugas")
            pettyCash.forEach { entry ->
                val branch = PropertyCatalog.branchById(entry.propertyId).name
                sb.appendLine(
                    listOf(
                        Formatters.formatDateTime(entry.clientCreatedAtMillis),
                        branch,
                        entry.entryType,
                        escapeCsv(entry.category),
                        escapeCsv(entry.description),
                        entry.amount,
                        escapeCsv(entry.staffName)
                    ).joinToString(",")
                )
            }

            csvFile.writeText(sb.toString(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                csvFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Keuangan LivingOps $stamp")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Bagikan Laporan Keuangan (.CSV)").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\"", "\"\"").replace("\n", " ")
        return "\"$clean\""
    }
}
