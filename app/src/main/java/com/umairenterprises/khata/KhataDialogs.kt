package com.umairenterprises.khata

import android.app.DatePickerDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.util.Calendar

object KhataDialogs {

    private val PAYMENT_METHODS = arrayOf("Cash", "JazzCash", "EasyPaisa", "Bank Transfer", "Cheque", "Other")

    fun showPartyDialog(
        context: Context,
        db: DatabaseHelper,
        existing: Party? = null,
        onSaved: (Long) -> Unit,
        onDeleted: (() -> Unit)? = null
    ) {
        val prefs = AppPrefs(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_party, null)
        val etCode = view.findViewById<EditText>(R.id.etCustomerCode)
        val etName = view.findViewById<EditText>(R.id.etPartyName)
        val etPhone = view.findViewById<EditText>(R.id.etPartyPhone)
        val etArea = view.findViewById<EditText>(R.id.etPartyArea)
        val spBookingDay = view.findViewById<Spinner>(R.id.spBookingDay)
        val spSupplyDay = view.findViewById<Spinner>(R.id.spSupplyDay)
        val tvSupplyDate = view.findViewById<TextView>(R.id.tvSupplyDatePick)
        val btnClearSupplyDate = view.findViewById<TextView>(R.id.btnClearSupplyDate)
        val etOpening = view.findViewById<EditText>(R.id.etOpeningBalance)
        val etNotes = view.findViewById<EditText>(R.id.etPartyNotes)

        val dayAdapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            KhataConstants.DAY_LABELS
        )
        spBookingDay.adapter = dayAdapter
        spSupplyDay.adapter = dayAdapter

        var selectedSupplyDateMs: Long? = existing?.supplyDateMs

        if (existing != null) {
            etCode.setText(existing.customerCode)
            etName.setText(existing.name)
            etPhone.setText(existing.phone)
            etArea.setText(existing.area)
            spBookingDay.setSelection(existing.bookingDay.coerceIn(0, 7))
            spSupplyDay.setSelection(existing.supplyDay.coerceIn(0, 7))
            if (existing.openingBalance != 0.0) {
                etOpening.setText("%.0f".format(existing.openingBalance))
            }
            etNotes.setText(existing.notes)
        } else {
            etCode.setText(prefs.previewNextCustomerCode())
        }

        fun updateSupplyDateText() {
            tvSupplyDate.text = selectedSupplyDateMs?.let { KhataConstants.formatDate(it) } ?: "Select Date"
        }
        updateSupplyDateText()

        tvSupplyDate.setOnClickListener {
            val cal = Calendar.getInstance().apply {
                if (selectedSupplyDateMs != null) timeInMillis = selectedSupplyDateMs!!
            }
            DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    cal.set(year, month, dayOfMonth)
                    selectedSupplyDateMs = cal.timeInMillis
                    updateSupplyDateText()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        btnClearSupplyDate.setOnClickListener {
            selectedSupplyDateMs = null
            updateSupplyDateText()
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(if (existing == null) "Nayi Party Add Karein" else "Party Edit Karein")
            .setView(view)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)

        if (existing != null && onDeleted != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                AlertDialog.Builder(context)
                    .setTitle("Delete Party?")
                    .setMessage("'${existing.name}' aur iska sara ledger delete ho jayega. Pakka delete karein?")
                    .setPositiveButton("Delete") { _, _ ->
                        db.deleteParty(existing.id)
                        onDeleted()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        val dialog = builder.create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) {
                etName.error = "Party ka naam likhein"
                return@setOnClickListener
            }
            val code = etCode.text.toString().trim()
            val opening = etOpening.text.toString().trim().toDoubleOrNull() ?: 0.0
            val party = Party(
                id = existing?.id ?: 0,
                customerCode = code,
                name = name,
                phone = etPhone.text.toString().trim(),
                area = etArea.text.toString().trim(),
                bookingDay = spBookingDay.selectedItemPosition,
                supplyDay = spSupplyDay.selectedItemPosition,
                supplyDateMs = selectedSupplyDateMs,
                openingBalance = opening,
                notes = etNotes.text.toString().trim(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
            val savedId = if (existing == null) {
                prefs.consumeCustomerCode(code)
                db.insertParty(party)
            } else {
                db.updateParty(party)
                existing.id
            }
            Toast.makeText(context, "Party saved!", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            onSaved(savedId)
        }
    }

    fun showTransactionDialog(
        context: Context,
        db: DatabaseHelper,
        prefs: AppPrefs,
        type: String, // TX_ORDER or TX_PAYMENT
        preselectedPartyId: Long? = null,
        existingTx: KhataTransaction? = null,
        requestSmsPermission: (() -> Unit)? = null,
        onSaved: (KhataTransaction, Party, Double) -> Unit,
        onDeleted: (() -> Unit)? = null
    ) {
        val parties = db.getPartySummaries()
        if (parties.isEmpty()) {
            Toast.makeText(context, "Pehle kam az kam 1 party add karein!", Toast.LENGTH_LONG).show()
            return
        }

        val isOrder = type == KhataConstants.TX_ORDER
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_transaction, null)
        val tvPartyLabel = view.findViewById<TextView>(R.id.tvDialogPartyLabel)
        val spParty = view.findViewById<Spinner>(R.id.spTxParty)
        val tvInvLabel = view.findViewById<TextView>(R.id.tvInvoiceLabel)
        val etInvoice = view.findViewById<EditText>(R.id.etInvoiceNo)
        val tvDatePick = view.findViewById<TextView>(R.id.tvTxDatePick)
        val etAmount = view.findViewById<EditText>(R.id.etTxAmount)
        val layoutSupplyDate = view.findViewById<LinearLayout>(R.id.layoutTxSupplyDate)
        val tvTxSupplyDate = view.findViewById<TextView>(R.id.tvTxSupplyDatePick)
        val layoutMethod = view.findViewById<LinearLayout>(R.id.layoutPaymentMethod)
        val spMethod = view.findViewById<Spinner>(R.id.spPaymentMethod)
        val tvDetailsLabel = view.findViewById<TextView>(R.id.tvDetailsLabel)
        val etDetails = view.findViewById<EditText>(R.id.etTxDetails)
        val cbSms = view.findViewById<CheckBox>(R.id.cbSendSms)
        val cbWa = view.findViewById<CheckBox>(R.id.cbOpenWhatsApp)

        val partyNames = parties.map {
            val codePrefix = if (it.party.customerCode.isNotBlank()) "[${it.party.customerCode}] " else ""
            "$codePrefix${it.party.name} (${KhataConstants.formatRs(it.balance)})"
        }
        spParty.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, partyNames)

        val targetPartyId = existingTx?.partyId ?: preselectedPartyId
        var selectedIdx = 0
        if (targetPartyId != null) {
            val idx = parties.indexOfFirst { it.party.id == targetPartyId }
            if (idx >= 0) {
                selectedIdx = idx
                spParty.setSelection(idx)
            }
            spParty.isEnabled = false
            tvPartyLabel.text = "Party: ${parties.getOrNull(selectedIdx)?.party?.name ?: ""}"
        }

        var selectedSupplyDateMs: Long? = existingTx?.supplyDateMs ?: parties.getOrNull(selectedIdx)?.party?.supplyDateMs

        if (isOrder) {
            tvInvLabel.text = "Invoice #"
            etInvoice.setText(existingTx?.invoiceNo ?: prefs.previewNextInvoiceNo())
            layoutSupplyDate.visibility = View.VISIBLE
            layoutMethod.visibility = View.GONE
            tvDetailsLabel.text = "Order Details / Items"
            etDetails.hint = "e.g. 15 carton soap, 10 bag sugar"
            cbSms.isChecked = existingTx == null && prefs.autoSmsOnOrder
        } else {
            tvInvLabel.text = "Receipt / Ref #"
            etInvoice.setText(existingTx?.invoiceNo ?: prefs.previewNextReceiptNo())
            layoutSupplyDate.visibility = View.GONE
            layoutMethod.visibility = View.VISIBLE
            spMethod.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, PAYMENT_METHODS)
            tvDetailsLabel.text = "Note / Bank / Cheque Ref"
            etDetails.hint = "e.g. Paid at shop, partial vasooli"
            cbSms.isChecked = existingTx == null && prefs.autoSmsOnReceiving
        }

        tvTxSupplyDate.text = selectedSupplyDateMs?.let { KhataConstants.formatDate(it) } ?: "Select Supply Date (optional)"
        tvTxSupplyDate.setOnClickListener {
            val cal = Calendar.getInstance().apply {
                if (selectedSupplyDateMs != null) timeInMillis = selectedSupplyDateMs!!
            }
            DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    cal.set(year, month, dayOfMonth)
                    selectedSupplyDateMs = cal.timeInMillis
                    tvTxSupplyDate.text = KhataConstants.formatDate(selectedSupplyDateMs!!)
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        if (existingTx != null) {
            etAmount.setText("%.0f".format(existingTx.amount))
            etDetails.setText(existingTx.details)
            val mIdx = PAYMENT_METHODS.indexOfFirst { it.equals(existingTx.paymentMethod, ignoreCase = true) }
            if (mIdx >= 0) spMethod.setSelection(mIdx)
        }

        var selectedDateMs = existingTx?.txDateMs ?: System.currentTimeMillis()
        tvDatePick.text = KhataConstants.formatDate(selectedDateMs)
        tvDatePick.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMs }
            DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                    cal.set(year, month, dayOfMonth)
                    selectedDateMs = cal.timeInMillis
                    tvDatePick.text = KhataConstants.formatDate(selectedDateMs)
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        val title = when {
            existingTx != null && isOrder -> "Edit Order (Udhar)"
            existingTx != null -> "Edit Receiving"
            isOrder -> "New Order / Mall (Udhar +)"
            else -> "Payment Receiving (Vasooli -)"
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(view)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)

        if (existingTx != null && onDeleted != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                AlertDialog.Builder(context)
                    .setTitle("Delete Entry?")
                    .setMessage("Ye entry (${KhataConstants.formatRs(existingTx.amount)}) delete kar dein?")
                    .setPositiveButton("Delete") { _, _ ->
                        db.deleteTransaction(existingTx.id)
                        onDeleted()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        val dialog = builder.create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val amount = etAmount.text.toString().trim().toDoubleOrNull()
            if (amount == null || amount <= 0) {
                etAmount.error = "Sahi amount likhein"
                return@setOnClickListener
            }

            val selectedParty = parties[spParty.selectedItemPosition].party
            val invNo = etInvoice.text.toString().trim()
            val method = if (isOrder) "" else PAYMENT_METHODS[spMethod.selectedItemPosition]
            val details = etDetails.text.toString().trim()

            val tx = KhataTransaction(
                id = existingTx?.id ?: 0,
                partyId = selectedParty.id,
                partyName = selectedParty.name,
                partyPhone = selectedParty.phone,
                type = type,
                invoiceNo = invNo,
                txDateMs = selectedDateMs,
                supplyDateMs = if (isOrder) selectedSupplyDateMs else null,
                amount = amount,
                details = details,
                paymentMethod = method,
                createdAt = existingTx?.createdAt ?: System.currentTimeMillis()
            )

            val finalTx = if (existingTx == null) {
                val id = db.insertTransaction(tx)
                if (isOrder) prefs.consumeInvoiceNo(invNo) else prefs.consumeReceiptNo(invNo)
                tx.copy(id = id)
            } else {
                db.updateTransaction(tx)
                tx
            }

            // If order specifies a supply date, keep party's latest supply date in sync
            if (isOrder && selectedSupplyDateMs != null && selectedSupplyDateMs != selectedParty.supplyDateMs) {
                db.updateParty(selectedParty.copy(supplyDateMs = selectedSupplyDateMs))
            }

            val updatedSummary = db.getPartySummaryById(selectedParty.id)
            val newBalance = updatedSummary?.balance ?: 0.0

            val msg = if (isOrder) {
                MessageHelper.formatOrderMessage(prefs, selectedParty, finalTx, newBalance)
            } else {
                MessageHelper.formatReceivingMessage(prefs, selectedParty, finalTx, newBalance)
            }

            if (cbSms.isChecked) {
                if (selectedParty.phone.isBlank()) {
                    Toast.makeText(context, "Saved! (Party ka phone number add nahi hai)", Toast.LENGTH_LONG).show()
                } else if (MessageHelper.hasSmsPermission(context)) {
                    val sent = MessageHelper.sendDirectSms(context, selectedParty.phone, msg)
                    Toast.makeText(
                        context,
                        if (sent) "Saved & SMS bhej diya gaya!" else "Saved! SMS nahi bheja ja saka",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    MessageHelper.openSmsComposer(context, selectedParty.phone, msg)
                    requestSmsPermission?.invoke()
                }
            } else {
                Toast.makeText(context, "Entry saved! Baqaya: ${KhataConstants.formatRs(newBalance)}", Toast.LENGTH_SHORT).show()
            }

            if (cbWa.isChecked) {
                MessageHelper.openWhatsApp(context, selectedParty.phone, msg)
            }

            dialog.dismiss()
            onSaved(finalTx, selectedParty, newBalance)
        }
    }
}
