package com.umairenterprises.khata

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.umairenterprises.khata.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var db: DatabaseHelper
    private lateinit var prefs: AppPrefs
    private lateinit var partyAdapter: PartyAdapter
    private lateinit var alertAdapter: AlertAdapter

    private var selectedPartyDayFilter = -1 // -1 = All, 1..7 = Mon..Sun
    private var selectedAlertDay = KhataConstants.tomorrowBookingDay()
    private var isSendingBulkSms = false

    private val smsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshAlertsTab()
    }

    private val backupSaveLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val json = db.exportBackupJson(prefs)
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, "Full Backup saved successfully!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Backup error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val backupRestoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@registerForActivityResult
            val (pCount, tCount) = db.restoreBackupJson(text, prefs)
            loadSettingsForm()
            refreshAllTabs()
            Toast.makeText(this, "Restored: $pCount parties, $tCount entries!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val csvExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val csv = db.exportSummaryCsv()
            contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, "CSV (Excel) export saved!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "CSV error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        db = DatabaseHelper.getInstance(this)
        prefs = AppPrefs(this)

        // Ensure daily morning reminder alarm is scheduled
        AlertScheduler.scheduleDailyMorningAlert(this)
        requestNotificationPermissionIfNeeded()

        setupTabs()
        setupHomeControls()
        setupPartiesControls()
        setupAlertsControls()
        setupSettingsControls()

        loadSettingsForm()
        buildDayFilterChips()
        buildAlertDayChips()
        refreshAllTabs()

        if (intent?.getBooleanExtra(DailyAlertReceiver.EXTRA_OPEN_ALERTS, false) == true) {
            showTab(2)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(DailyAlertReceiver.EXTRA_OPEN_ALERTS, false)) {
            selectedAlertDay = KhataConstants.tomorrowBookingDay()
            buildAlertDayChips()
            showTab(2)
            refreshAlertsTab()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAllTabs()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                smsPermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    private fun setupTabs() {
        binding.tabHome.setOnClickListener { showTab(0) }
        binding.tabParties.setOnClickListener { showTab(1) }
        binding.tabAlerts.setOnClickListener { showTab(2) }
        binding.tabSettings.setOnClickListener { showTab(3) }
    }

    private fun showTab(index: Int) {
        binding.panelHome.visibility = if (index == 0) View.VISIBLE else View.GONE
        binding.panelParties.visibility = if (index == 1) View.VISIBLE else View.GONE
        binding.panelAlerts.visibility = if (index == 2) View.VISIBLE else View.GONE
        binding.panelSettings.visibility = if (index == 3) View.VISIBLE else View.GONE

        val active = ContextCompat.getColor(this, R.color.brand_emerald)
        val inactive = ContextCompat.getColor(this, R.color.text_muted)
        binding.tabHome.setTextColor(if (index == 0) active else inactive)
        binding.tabParties.setTextColor(if (index == 1) active else inactive)
        binding.tabAlerts.setTextColor(if (index == 2) active else inactive)
        binding.tabSettings.setTextColor(if (index == 3) active else inactive)

        when (index) {
            0 -> refreshHomeTab()
            1 -> refreshPartiesTab()
            2 -> refreshAlertsTab()
        }
    }

    private fun setupHomeControls() {
        binding.bannerTomorrowAlert.setOnClickListener {
            selectedAlertDay = KhataConstants.tomorrowBookingDay()
            buildAlertDayChips()
            showTab(2)
        }
        binding.btnQuickAlerts.setOnClickListener {
            selectedAlertDay = KhataConstants.tomorrowBookingDay()
            buildAlertDayChips()
            showTab(2)
        }
        binding.btnQuickAddParty.setOnClickListener {
            KhataDialogs.showPartyDialog(this, db, onSaved = { refreshAllTabs() })
        }
        binding.btnQuickOrder.setOnClickListener {
            KhataDialogs.showTransactionDialog(
                context = this,
                db = db,
                prefs = prefs,
                type = KhataConstants.TX_ORDER,
                requestSmsPermission = { askSmsPermission() },
                onSaved = { _, _, _ -> refreshAllTabs() }
            )
        }
        binding.btnQuickReceive.setOnClickListener {
            KhataDialogs.showTransactionDialog(
                context = this,
                db = db,
                prefs = prefs,
                type = KhataConstants.TX_PAYMENT,
                requestSmsPermission = { askSmsPermission() },
                onSaved = { _, _, _ -> refreshAllTabs() }
            )
        }
    }

    private fun setupPartiesControls() {
        partyAdapter = PartyAdapter(
            onOrder = { s ->
                KhataDialogs.showTransactionDialog(
                    context = this,
                    db = db,
                    prefs = prefs,
                    type = KhataConstants.TX_ORDER,
                    preselectedPartyId = s.party.id,
                    requestSmsPermission = { askSmsPermission() },
                    onSaved = { _, _, _ -> refreshAllTabs() }
                )
            },
            onReceive = { s ->
                KhataDialogs.showTransactionDialog(
                    context = this,
                    db = db,
                    prefs = prefs,
                    type = KhataConstants.TX_PAYMENT,
                    preselectedPartyId = s.party.id,
                    requestSmsPermission = { askSmsPermission() },
                    onSaved = { _, _, _ -> refreshAllTabs() }
                )
            },
            onLedger = { s -> openLedger(s.party.id) }
        )
        binding.rvParties.layoutManager = LinearLayoutManager(this)
        binding.rvParties.adapter = partyAdapter

        binding.etSearchParty.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshPartiesTab()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.cbDueOnly.setOnCheckedChangeListener { _, _ -> refreshPartiesTab() }

        binding.fabAddParty.setOnClickListener {
            KhataDialogs.showPartyDialog(
                context = this,
                db = db,
                onSaved = { refreshAllTabs() }
            )
        }
    }

    private fun setupAlertsControls() {
        alertAdapter = AlertAdapter(
            onSms = { s -> sendSingleReminderSms(s) },
            onWhatsApp = { s ->
                val msg = MessageHelper.formatWeeklyReminderMessage(prefs, s.party, s.balance)
                prefs.markReminderSentToday(s.party.id)
                refreshAlertsTab()
                MessageHelper.openWhatsApp(this, s.party.phone, msg)
            },
            onCall = { s -> MessageHelper.dialPhone(this, s.party.phone) },
            onReceive = { s ->
                KhataDialogs.showTransactionDialog(
                    context = this,
                    db = db,
                    prefs = prefs,
                    type = KhataConstants.TX_PAYMENT,
                    preselectedPartyId = s.party.id,
                    requestSmsPermission = { askSmsPermission() },
                    onSaved = { _, _, _ -> refreshAllTabs() }
                )
            },
            onOpenLedger = { s -> openLedger(s.party.id) }
        )
        binding.rvAlerts.layoutManager = LinearLayoutManager(this)
        binding.rvAlerts.adapter = alertAdapter

        binding.btnSendAllSms.setOnClickListener { confirmAndSendAllSms() }
    }

    private fun setupSettingsControls() {
        binding.btnPickAlertTime.setOnClickListener {
            TimePickerDialog(
                this,
                { _, hourOfDay, minute ->
                    prefs.alertHour = hourOfDay
                    prefs.alertMinute = minute
                    binding.btnPickAlertTime.text = prefs.formatAlertTime()
                    binding.tvAlertScheduleInfo.text = "Rozana subah ${prefs.formatAlertTime()} notification aati hai"
                    AlertScheduler.scheduleDailyMorningAlert(this)
                    Toast.makeText(this, "Alert time updated: ${prefs.formatAlertTime()}", Toast.LENGTH_SHORT).show()
                },
                prefs.alertHour,
                prefs.alertMinute,
                false
            ).show()
        }

        binding.btnSaveBizSettings.setOnClickListener {
            prefs.businessName = binding.etBizName.text.toString()
            prefs.businessPhone = binding.etBizPhone.text.toString()
            prefs.autoSendWeeklySms = binding.cbAutoWeeklySms.isChecked
            prefs.autoSmsOnReceiving = binding.cbAutoSmsReceiving.isChecked
            prefs.autoSmsOnOrder = binding.cbAutoSmsOrder.isChecked
            prefs.reminderTemplate = binding.etReminderTemplate.text.toString()
            AlertScheduler.scheduleDailyMorningAlert(this)
            binding.tvBusinessHeader.text = prefs.businessName
            if (prefs.autoSendWeeklySms || prefs.autoSmsOnReceiving || prefs.autoSmsOnOrder) {
                askSmsPermission()
            }
            Toast.makeText(this, "Settings saved!", Toast.LENGTH_SHORT).show()
            refreshAllTabs()
        }

        binding.btnTestMorningAlert.setOnClickListener {
            val tomorrow = KhataConstants.tomorrowBookingDay()
            val due = db.getDuePartiesForDay(tomorrow)
            val total = due.sumOf { it.balance }
            DailyAlertReceiver.showNotification(
                context = this,
                title = "${prefs.businessName}: Kal (${KhataConstants.dayName(tomorrow)}) ${due.size} Payments Due",
                body = "Total Baqaya: ${KhataConstants.formatRs(total)}. Tap karke parties ko alerts bhejein."
            )
            Toast.makeText(this, "Test notification bhej di gayi!", Toast.LENGTH_SHORT).show()
        }

        binding.btnBackupJson.setOnClickListener {
            backupSaveLauncher.launch("UmairKhata_Backup_${KhataConstants.todayKey()}.json")
        }

        binding.btnRestoreJson.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Restore Backup?")
                .setMessage("Purane backup file se maujooda data replace ho jayega. Continue karein?")
                .setPositiveButton("Select File") { _, _ ->
                    backupRestoreLauncher.launch(arrayOf("application/json", "*/*"))
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.btnExportCsv.setOnClickListener {
            csvExportLauncher.launch("UmairKhata_Parties_${KhataConstants.todayKey()}.csv")
        }

        binding.btnLoadDemo.setOnClickListener {
            db.insertSampleDemoData(prefs)
            refreshAllTabs()
            Toast.makeText(this, "3 sample parties add ho gayin! Check PARTIES & ALERTS tabs.", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadSettingsForm() {
        binding.tvBusinessHeader.text = prefs.businessName
        binding.etBizName.setText(prefs.businessName)
        binding.etBizPhone.setText(prefs.businessPhone)
        binding.btnPickAlertTime.text = prefs.formatAlertTime()
        binding.tvAlertScheduleInfo.text = "Rozana subah ${prefs.formatAlertTime()} notification aati hai"
        binding.cbAutoWeeklySms.isChecked = prefs.autoSendWeeklySms
        binding.cbAutoSmsReceiving.isChecked = prefs.autoSmsOnReceiving
        binding.cbAutoSmsOrder.isChecked = prefs.autoSmsOnOrder
        binding.etReminderTemplate.setText(prefs.reminderTemplate)
    }

    private fun buildDayFilterChips() {
        val container = binding.dayFilterContainer
        container.removeAllViews()
        val chips = listOf(-1 to "All") + (1..7).map { it to KhataConstants.dayShort(it) }
        for ((day, label) in chips) {
            val tv = createFilterChip(label, selectedPartyDayFilter == day)
            tv.setOnClickListener {
                selectedPartyDayFilter = day
                buildDayFilterChips()
                refreshPartiesTab()
            }
            container.addView(tv)
        }
    }

    private fun buildAlertDayChips() {
        val container = binding.alertDayChipsContainer
        container.removeAllViews()
        val tomorrow = KhataConstants.tomorrowBookingDay()
        for (day in 1..7) {
            val label = if (day == tomorrow) "${KhataConstants.dayShort(day)} (Kal)" else KhataConstants.dayShort(day)
            val tv = createFilterChip(label, selectedAlertDay == day)
            tv.setOnClickListener {
                selectedAlertDay = day
                buildAlertDayChips()
                refreshAlertsTab()
            }
            container.addView(tv)
        }
    }

    private fun createFilterChip(text: String, selected: Boolean): TextView {
        val d = resources.displayMetrics.density
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding((14 * d).toInt(), (7 * d).toInt(), (14 * d).toInt(), (7 * d).toInt())
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_card_light)
            if (selected) {
                backgroundTintList = ContextCompat.getColorStateList(this@MainActivity, R.color.brand_emerald)
                setTextColor(0xFFFFFFFF.toInt())
            } else {
                backgroundTintList = null
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * d).toInt()
            }
        }
    }

    private fun refreshAllTabs() {
        refreshHomeTab()
        refreshPartiesTab()
        refreshAlertsTab()
    }

    private fun refreshHomeTab() {
        val stats = db.getDashboardStats()
        binding.tvPartyCountBadge.text = "${stats.totalParties} Parties"
        binding.tvDashTotalUdhar.text = KhataConstants.formatRs(stats.totalReceivable)
        binding.tvDashDueSummary.text = "${stats.duePartiesCount} parties ka udhar baqaya hai"
        binding.tvDashTodayPay.text = KhataConstants.formatRs(stats.todayPaymentsTotal)
        binding.tvDashTodayOrder.text = KhataConstants.formatRs(stats.todayOrdersTotal)

        val tDayName = KhataConstants.dayName(stats.tomorrowDayOfWeek)
        binding.tvTomorrowTitle.text = "Kal ($tDayName) ki Booking Payments"
        binding.tvTomorrowSub.text = "${stats.tomorrowBookingDueCount} parties due (${KhataConstants.formatRs(stats.tomorrowBookingDueTotal)}) • Tap to send alerts"

        val container = binding.recentTxContainer
        container.removeAllViews()
        val recent = db.getRecentTransactions(10)
        if (recent.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Abhi koi entry nahi hai. Upar '+ New Order' ya '+ Add Party' se shuru karein."
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                textSize = 13f
                setPadding(6, 12, 6, 12)
            }
            container.addView(empty)
            return
        }

        val inflater = LayoutInflater.from(this)
        for (tx in recent) {
            val row = inflater.inflate(R.layout.item_recent_tx, container, false)
            val tvParty = row.findViewById<TextView>(R.id.tvRecParty)
            val tvMeta = row.findViewById<TextView>(R.id.tvRecMeta)
            val tvAmt = row.findViewById<TextView>(R.id.tvRecAmount)

            val isOrder = tx.type == KhataConstants.TX_ORDER
            tvParty.text = tx.partyName
            val meta = listOfNotNull(
                KhataConstants.formatDate(tx.txDateMs),
                tx.invoiceNo.takeIf { it.isNotBlank() },
                tx.details.takeIf { it.isNotBlank() }?.take(26)
            ).joinToString(" • ")
            tvMeta.text = meta

            tvAmt.text = (if (isOrder) "+" else "-") + KhataConstants.formatRs(tx.amount)
            tvAmt.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (isOrder) R.color.udhar_red else R.color.brand_emerald
                )
            )
            row.setOnClickListener { openLedger(tx.partyId) }
            container.addView(row)
        }
    }

    private fun refreshPartiesTab() {
        val search = binding.etSearchParty.text?.toString() ?: ""
        val dueOnly = binding.cbDueOnly.isChecked
        val list = db.getPartySummaries(
            search = search,
            bookingDayFilter = selectedPartyDayFilter,
            dueOnly = dueOnly
        )
        partyAdapter.submitList(list)
        binding.tvFilteredCount.text = "${list.size} parties"
        binding.tvPartiesEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun refreshAlertsTab() {
        val list = db.getDuePartiesForDay(selectedAlertDay)
        val total = list.sumOf { it.balance }
        val sentToday = prefs.getRemindedPartyIdsToday()

        binding.tvAlertSummaryCount.text = "${KhataConstants.dayName(selectedAlertDay)}: ${list.size} Due"
        binding.tvAlertSummaryTotal.text = "Total Baqaya: ${KhataConstants.formatRs(total)}"
        binding.tvAlertsEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        alertAdapter.submitList(list, sentToday)
    }

    private fun sendSingleReminderSms(summary: PartySummary) {
        val msg = MessageHelper.formatWeeklyReminderMessage(prefs, summary.party, summary.balance)
        if (summary.party.phone.isBlank()) {
            Toast.makeText(this, "Is party ka phone number add nahi hai", Toast.LENGTH_SHORT).show()
            return
        }
        if (MessageHelper.hasSmsPermission(this)) {
            val ok = MessageHelper.sendDirectSms(this, summary.party.phone, msg)
            if (ok) {
                prefs.markReminderSentToday(summary.party.id)
                refreshAlertsTab()
                Toast.makeText(this, "Reminder SMS sent to ${summary.party.name}!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "SMS fail ho gaya", Toast.LENGTH_SHORT).show()
            }
        } else {
            MessageHelper.openSmsComposer(this, summary.party.phone, msg)
            askSmsPermission()
        }
    }

    private fun confirmAndSendAllSms() {
        if (isSendingBulkSms) return
        val dueList = db.getDuePartiesForDay(selectedAlertDay)
        val sentToday = prefs.getRemindedPartyIdsToday()
        val pendingTargets = dueList
            .filter { it.party.id !in sentToday && it.party.phone.isNotBlank() }
            .map { it to MessageHelper.formatWeeklyReminderMessage(prefs, it.party, it.balance) }

        if (pendingTargets.isEmpty()) {
            Toast.makeText(this, "Sab parties ko SMS ja chuka hai ya phone number missing hai.", Toast.LENGTH_LONG).show()
            return
        }

        if (!MessageHelper.hasSmsPermission(this)) {
            askSmsPermission()
            Toast.makeText(this, "Direct SMS permission allow karke dobara dabayein.", Toast.LENGTH_LONG).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Send ${pendingTargets.size} Reminder SMS?")
            .setMessage("${KhataConstants.dayName(selectedAlertDay)} ki ${pendingTargets.size} due parties ko '${prefs.businessName}' ka payment reminder SMS bheja jayega. Continue karein?")
            .setPositiveButton("Send All") { _, _ ->
                isSendingBulkSms = true
                binding.btnSendAllSms.isEnabled = false
                binding.tvBulkProgress.visibility = View.VISIBLE
                binding.tvBulkProgress.text = "Sending 0/${pendingTargets.size}..."
                MessageHelper.sendBulkSmsAsync(
                    context = this,
                    prefs = prefs,
                    targets = pendingTargets,
                    onProgress = { sent, failed, total, name ->
                        binding.tvBulkProgress.text = "Sending ${sent + failed}/$total: $name (Sent: $sent, Fail: $failed)"
                    },
                    onDone = { sent, failed ->
                        isSendingBulkSms = false
                        binding.btnSendAllSms.isEnabled = true
                        binding.tvBulkProgress.text = "Complete! Sent: $sent, Failed: $failed"
                        refreshAlertsTab()
                        Toast.makeText(this, "Done! $sent SMS sent, $failed failed.", Toast.LENGTH_LONG).show()
                    }
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askSmsPermission() {
        val perms = mutableListOf(Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        smsPermissionLauncher.launch(perms.toTypedArray())
    }

    private fun openLedger(partyId: Long) {
        val intent = Intent(this, PartyLedgerActivity::class.java).apply {
            putExtra(PartyLedgerActivity.EXTRA_PARTY_ID, partyId)
        }
        startActivity(intent)
    }
}
