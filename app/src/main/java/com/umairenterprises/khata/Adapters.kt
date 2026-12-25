package com.umairenterprises.khata

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class PartyAdapter(
    private val onOrder: (PartySummary) -> Unit,
    private val onReceive: (PartySummary) -> Unit,
    private val onLedger: (PartySummary) -> Unit
) : RecyclerView.Adapter<PartyAdapter.VH>() {

    private var items: List<PartySummary> = emptyList()

    fun submitList(newItems: List<PartySummary>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_party_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName = view.findViewById<TextView>(R.id.tvPartyName)
        private val tvMeta = view.findViewById<TextView>(R.id.tvPartyMeta)
        private val tvBal = view.findViewById<TextView>(R.id.tvPartyBalance)
        private val tvBalLabel = view.findViewById<TextView>(R.id.tvPartyBalLabel)
        private val btnOrder = view.findViewById<MaterialButton>(R.id.btnRowOrder)
        private val btnReceive = view.findViewById<MaterialButton>(R.id.btnRowReceive)
        private val btnLedger = view.findViewById<MaterialButton>(R.id.btnRowLedger)

        fun bind(item: PartySummary) {
            val ctx = itemView.context
            tvName.text = item.party.name
            val metaParts = mutableListOf<String>()
            if (item.party.area.isNotBlank()) metaParts.add(item.party.area)
            if (item.party.bookingDay in 1..7) metaParts.add(KhataConstants.dayShort(item.party.bookingDay))
            if (item.party.phone.isNotBlank()) metaParts.add(item.party.phone)
            tvMeta.text = if (metaParts.isEmpty()) "No details" else metaParts.joinToString(" • ")

            tvBal.text = KhataConstants.formatRs(item.balance)
            when {
                item.balance > 0.01 -> {
                    tvBal.setTextColor(ContextCompat.getColor(ctx, R.color.udhar_red))
                    tvBalLabel.text = "Baqaya"
                }
                item.balance < -0.01 -> {
                    tvBal.setTextColor(ContextCompat.getColor(ctx, R.color.brand_emerald))
                    tvBalLabel.text = "Advance"
                }
                else -> {
                    tvBal.setTextColor(ContextCompat.getColor(ctx, R.color.brand_emerald))
                    tvBalLabel.text = "Clear"
                }
            }

            itemView.setOnClickListener { onLedger(item) }
            btnOrder.setOnClickListener { onOrder(item) }
            btnReceive.setOnClickListener { onReceive(item) }
            btnLedger.setOnClickListener { onLedger(item) }
        }
    }
}

class AlertAdapter(
    private val onSms: (PartySummary) -> Unit,
    private val onWhatsApp: (PartySummary) -> Unit,
    private val onCall: (PartySummary) -> Unit,
    private val onReceive: (PartySummary) -> Unit,
    private val onOpenLedger: (PartySummary) -> Unit
) : RecyclerView.Adapter<AlertAdapter.VH>() {

    private var items: List<PartySummary> = emptyList()
    private var sentIds: Set<Long> = emptySet()

    fun submitList(newItems: List<PartySummary>, remindedTodayIds: Set<Long>) {
        items = newItems
        sentIds = remindedTodayIds
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_alert_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvName = view.findViewById<TextView>(R.id.tvAlertPartyName)
        private val tvMeta = view.findViewById<TextView>(R.id.tvAlertMeta)
        private val tvAmt = view.findViewById<TextView>(R.id.tvAlertAmount)
        private val tvBadge = view.findViewById<TextView>(R.id.tvAlertSentBadge)
        private val btnSms = view.findViewById<MaterialButton>(R.id.btnAlertSms)
        private val btnWa = view.findViewById<MaterialButton>(R.id.btnAlertWhatsApp)
        private val btnCall = view.findViewById<MaterialButton>(R.id.btnAlertCall)
        private val btnPaid = view.findViewById<MaterialButton>(R.id.btnAlertReceive)

        fun bind(item: PartySummary) {
            val ctx = itemView.context
            tvName.text = item.party.name
            val meta = listOfNotNull(
                item.party.area.takeIf { it.isNotBlank() },
                item.party.phone.takeIf { it.isNotBlank() } ?: "No phone"
            ).joinToString(" • ")
            tvMeta.text = meta
            tvAmt.text = KhataConstants.formatRs(item.balance)

            if (item.party.id in sentIds) {
                tvBadge.text = "Sent Today ✓"
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.brand_emerald))
            } else {
                tvBadge.text = "Pending"
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.alert_amber))
            }

            itemView.setOnClickListener { onOpenLedger(item) }
            btnSms.setOnClickListener { onSms(item) }
            btnWa.setOnClickListener { onWhatsApp(item) }
            btnCall.setOnClickListener { onCall(item) }
            btnPaid.setOnClickListener { onReceive(item) }
        }
    }
}

class LedgerAdapter(
    private val onRowClick: (LedgerRow) -> Unit
) : RecyclerView.Adapter<LedgerAdapter.VH>() {

    private var items: List<LedgerRow> = emptyList()

    fun submitList(newItems: List<LedgerRow>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_ledger_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvDate = view.findViewById<TextView>(R.id.tvLedDate)
        private val tvDetails = view.findViewById<TextView>(R.id.tvLedDetails)
        private val tvDebit = view.findViewById<TextView>(R.id.tvLedDebit)
        private val tvCredit = view.findViewById<TextView>(R.id.tvLedCredit)
        private val tvBal = view.findViewById<TextView>(R.id.tvLedBalance)

        fun bind(row: LedgerRow) {
            val ctx = itemView.context
            tvDate.text = "${KhataConstants.formatDate(row.dateMs)} • ${row.refNo}"
            tvDetails.text = row.details
            tvDebit.text = if (row.debit > 0) KhataConstants.formatNumber(row.debit) else "-"
            tvCredit.text = if (row.credit > 0) KhataConstants.formatNumber(row.credit) else "-"
            tvBal.text = KhataConstants.formatNumber(row.runningBalance)
            tvBal.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (row.runningBalance > 0.01) R.color.udhar_red else R.color.brand_emerald
                )
            )
            itemView.setOnClickListener { onRowClick(row) }
        }
    }
}
