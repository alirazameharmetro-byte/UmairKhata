package com.umairenterprises.khata

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.umairenterprises.khata.databinding.ActivityPartyLedgerBinding
import java.util.Calendar

class PartyLedgerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPartyLedgerBinding
    private lateinit var db: DatabaseHelper
    private lateinit var prefs: AppPrefs
    private lateinit var adapter: LedgerAdapter

    private var partyId: Long = -1
    private var currentSummary: PartySummary? = null
    private var currentRows: List<LedgerRow> = emptyList()
    private var filterMode = 0 // 0 = All, 1 = This Month, 2 = Last 7 Days

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPartyLedgerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = DatabaseHelper.getInstance(this)
        prefs = AppPrefs(this)
        partyId = intent.getLongExtra(EXTRA_PARTY_ID, -1L)
        if (partyId <= 0) {
            finish()
            return
        }

        adapter = LedgerAdapter { row ->
            val tx = row.transaction ?: return@LedgerAdapter
            KhataDialogs.showTransactionDialog(
                context = this,
                db = db,
                prefs = prefs,
                type = tx.type,
                preselectedPartyId = partyId,
                existingTx = tx,
                onSaved = { _, _, _ -> refreshLedger() },
                onDeleted = { refreshLedger() }
            )
        }
        binding.rvLedger.layoutManager = LinearLayoutManager(this)
        binding.rvLedger.adapter = adapter

        binding.btnBackLedger.setOnClickListener { finish() }

        binding.btnEditParty.setOnClickListener {
            val party = currentSummary?.party ?: return@setOnClickListener
            KhataDialogs.showPartyDialog(
                context = this,
                db = db,
                existing = party,
                onSaved = { refreshLedger() },
                onDeleted = { finish() }
            )
        }

        binding.btnLedAddOrder.setOnClickListener {
            KhataDialogs.showTransactionDialog(
                context = this,
                db = db,
                prefs = prefs,
                type = KhataConstants.TX_ORDER,
                preselectedPartyId = partyId,
                onSaved = { _, _, _ -> refreshLedger() }
            )
        }

        binding.btnLedAddPayment.setOnClickListener {
            KhataDialogs.showTransactionDialog(
                context = this,
                db = db,
                prefs = prefs,
                type = KhataConstants.TX_PAYMENT,
                preselectedPartyId = partyId,
                onSaved = { _, _, _ -> refreshLedger() }
            )
        }

        binding.btnLedPdf.setOnClickListener { sharePdfLedger() }
        binding.btnLedWhatsApp.setOnClickListener {
            val s = currentSummary ?: return@setOnClickListener
            val msg = MessageHelper.formatLedgerSummaryMessage(prefs, s, currentRows)
            MessageHelper.openWhatsApp(this, s.party.phone, msg)
        }
        binding.btnLedSms.setOnClickListener {
            val s = currentSummary ?: return@setOnClickListener
            val msg = MessageHelper.formatLedgerSummaryMessage(prefs, s, currentRows)
            if (MessageHelper.hasSmsPermission(this) && s.party.phone.isNotBlank()) {
                val ok = MessageHelper.sendDirectSms(this, s.party.phone, msg)
                Toast.makeText(this, if (ok) "Ledger summary SMS bhej diya!" else "SMS failed", Toast.LENGTH_SHORT).show()
            } else {
                MessageHelper.openSmsComposer(this, s.party.phone, msg)
            }
        }
        binding.btnLedCall.setOnClickListener {
            val s = currentSummary ?: return@setOnClickListener
            MessageHelper.dialPhone(this, s.party.phone)
        }

        binding.chipFilterAll.setOnClickListener { setFilter(0) }
        binding.chipFilterMonth.setOnClickListener { setFilter(1) }
        binding.chipFilter7Days.setOnClickListener { setFilter(2) }

        refreshLedger()
    }

    override fun onResume() {
        super.onResume()
        refreshLedger()
    }

    private fun setFilter(mode: Int) {
        filterMode = mode
        val active = ContextCompat.getColor(this, R.color.brand_emerald)
        val inactive = ContextCompat.getColor(this, R.color.text_secondary)
        binding.chipFilterAll.setTextColor(if (mode == 0) active else inactive)
        binding.chipFilterMonth.setTextColor(if (mode == 1) active else inactive)
        binding.chipFilter7Days.setTextColor(if (mode == 2) active else inactive)
        refreshLedger()
    }

    private fun periodBounds(): Pair<Long?, String> {
        val cal = Calendar.getInstance()
        return when (filterMode) {
            1 -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to "This Month"
            }
            2 -> {
                cal.add(Calendar.DAY_OF_YEAR, -7)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to "Last 7 Days"
            }
            else -> null to "All Time"
        }
    }

    private fun refreshLedger() {
        val summary = db.getPartySummaryById(partyId) ?: run {
            finish()
            return
        }
        currentSummary = summary
        val p = summary.party
        binding.tvLedPartyName.text = if (p.customerCode.isNotBlank()) "[${p.customerCode}] ${p.name}" else p.name
        val meta = listOfNotNull(
            p.area.takeIf { it.isNotBlank() },
            p.phone.takeIf { it.isNotBlank() },
            p.bookingDay.takeIf { it in 1..7 }?.let { "Book: ${KhataConstants.dayShort(it)}" },
            p.supplyDay.takeIf { it in 1..7 }?.let { "Supply: ${KhataConstants.dayShort(it)}" },
            p.supplyDateMs?.let { "Date: ${KhataConstants.formatDate(it)}" }
        ).joinToString(" • ")
        binding.tvLedPartyMeta.text = meta.ifBlank { "No phone / area" }

        val totalDebit = p.openingBalance + summary.totalOrder
        binding.tvLedTotalDebit.text = KhataConstants.formatRs(totalDebit)
        binding.tvLedTotalCredit.text = KhataConstants.formatRs(summary.totalPayment)
        binding.tvLedNetBalance.text = KhataConstants.formatRs(summary.balance)
        binding.tvLedNetBalance.setTextColor(
            ContextCompat.getColor(
                this,
                if (summary.balance > 0.01) R.color.udhar_red else R.color.brand_emerald
            )
        )

        val (fromMs, _) = periodBounds()
        currentRows = db.getPartyLedger(partyId, fromDateMs = fromMs)
        adapter.submitList(currentRows)
    }

    private fun sharePdfLedger() {
        val summary = currentSummary ?: return
        val (_, periodLabel) = periodBounds()
        try {
            val pdfFile = PdfLedgerGenerator.generatePartyLedgerPdf(
                context = this,
                prefs = prefs,
                summary = summary,
                rows = currentRows,
                periodLabel = periodLabel
            )
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                pdfFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_TEXT,
                    "${prefs.businessName} - Ledger Statement (${summary.party.name})\nBaqaya: ${KhataConstants.formatRs(summary.balance)}"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Share PDF Ledger"))
        } catch (e: Exception) {
            Toast.makeText(this, "PDF generate error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_PARTY_ID = "extra_party_id"
    }
}
