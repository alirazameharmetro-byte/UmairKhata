package com.umairenterprises.khata

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class DatabaseHelper private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TBL_PARTIES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                area TEXT NOT NULL DEFAULT '',
                booking_day INTEGER NOT NULL DEFAULT 0,
                opening_balance REAL NOT NULL DEFAULT 0,
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_parties_name ON $TBL_PARTIES(name)")
        db.execSQL("CREATE INDEX idx_parties_booking ON $TBL_PARTIES(booking_day)")
        db.execSQL("CREATE INDEX idx_parties_area ON $TBL_PARTIES(area)")

        db.execSQL(
            """
            CREATE TABLE $TBL_TX (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                party_id INTEGER NOT NULL,
                type TEXT NOT NULL,
                invoice_no TEXT NOT NULL DEFAULT '',
                tx_date_ms INTEGER NOT NULL,
                amount REAL NOT NULL,
                details TEXT NOT NULL DEFAULT '',
                payment_method TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY(party_id) REFERENCES $TBL_PARTIES(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_party_date ON $TBL_TX(party_id, tx_date_ms, id)")
        db.execSQL("CREATE INDEX idx_tx_date ON $TBL_TX(tx_date_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Reserved for future schema migrations
    }

    fun insertParty(party: Party): Long {
        val values = ContentValues().apply {
            put("name", party.name.trim())
            put("phone", party.phone.trim())
            put("area", party.area.trim())
            put("booking_day", party.bookingDay)
            put("opening_balance", party.openingBalance)
            put("notes", party.notes.trim())
            put("created_at", party.createdAt)
        }
        return writableDatabase.insert(TBL_PARTIES, null, values)
    }

    fun updateParty(party: Party): Int {
        val values = ContentValues().apply {
            put("name", party.name.trim())
            put("phone", party.phone.trim())
            put("area", party.area.trim())
            put("booking_day", party.bookingDay)
            put("opening_balance", party.openingBalance)
            put("notes", party.notes.trim())
        }
        return writableDatabase.update(TBL_PARTIES, values, "id = ?", arrayOf(party.id.toString()))
    }

    fun deleteParty(partyId: Long): Int {
        return writableDatabase.delete(TBL_PARTIES, "id = ?", arrayOf(partyId.toString()))
    }

    fun getPartyById(partyId: Long): Party? {
        readableDatabase.rawQuery(
            "SELECT id, name, phone, area, booking_day, opening_balance, notes, created_at FROM $TBL_PARTIES WHERE id = ?",
            arrayOf(partyId.toString())
        ).use { c ->
            return if (c.moveToFirst()) {
                Party(
                    id = c.getLong(0),
                    name = c.getString(1),
                    phone = c.getString(2),
                    area = c.getString(3),
                    bookingDay = c.getInt(4),
                    openingBalance = c.getDouble(5),
                    notes = c.getString(6),
                    createdAt = c.getLong(7)
                )
            } else null
        }
    }

    fun getPartySummaryById(partyId: Long): PartySummary? {
        val sql = """
            SELECT p.id, p.name, p.phone, p.area, p.booking_day, p.opening_balance, p.notes, p.created_at,
                   COALESCE(SUM(CASE WHEN t.type = '${KhataConstants.TX_ORDER}' THEN t.amount ELSE 0 END), 0) AS total_order,
                   COALESCE(SUM(CASE WHEN t.type = '${KhataConstants.TX_PAYMENT}' THEN t.amount ELSE 0 END), 0) AS total_pay,
                   MAX(t.tx_date_ms) AS last_tx,
                   COUNT(t.id) AS tx_count
            FROM $TBL_PARTIES p
            LEFT JOIN $TBL_TX t ON t.party_id = p.id
            WHERE p.id = ?
            GROUP BY p.id
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(partyId.toString())).use { c ->
            return if (c.moveToFirst()) readPartySummary(c) else null
        }
    }

    /** Fast single-query list supporting 600–5,000+ parties smoothly */
    fun getPartySummaries(
        search: String = "",
        bookingDayFilter: Int = -1, // -1 = all, 1..7 = specific day, 99 = due only
        dueOnly: Boolean = false
    ): List<PartySummary> {
        val whereParts = mutableListOf<String>()
        val args = mutableListOf<String>()

        val q = search.trim()
        if (q.isNotEmpty()) {
            whereParts.add("(p.name LIKE ? OR p.phone LIKE ? OR p.area LIKE ?)")
            val like = "%$q%"
            args.add(like)
            args.add(like)
            args.add(like)
        }
        if (bookingDayFilter in 0..7) {
            whereParts.add("p.booking_day = ?")
            args.add(bookingDayFilter.toString())
        }

        val whereSql = if (whereParts.isEmpty()) "" else "WHERE " + whereParts.joinToString(" AND ")
        val sql = """
            SELECT p.id, p.name, p.phone, p.area, p.booking_day, p.opening_balance, p.notes, p.created_at,
                   COALESCE(SUM(CASE WHEN t.type = '${KhataConstants.TX_ORDER}' THEN t.amount ELSE 0 END), 0) AS total_order,
                   COALESCE(SUM(CASE WHEN t.type = '${KhataConstants.TX_PAYMENT}' THEN t.amount ELSE 0 END), 0) AS total_pay,
                   MAX(t.tx_date_ms) AS last_tx,
                   COUNT(t.id) AS tx_count
            FROM $TBL_PARTIES p
            LEFT JOIN $TBL_TX t ON t.party_id = p.id
            $whereSql
            GROUP BY p.id
            ORDER BY p.name COLLATE NOCASE ASC
        """.trimIndent()

        val result = mutableListOf<PartySummary>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val summary = readPartySummary(c)
                if (!dueOnly || summary.balance > 0.01) {
                    result.add(summary)
                }
            }
        }
        return result
    }

    fun getDuePartiesForDay(bookingDay: Int): List<PartySummary> {
        return getPartySummaries(bookingDayFilter = bookingDay, dueOnly = true)
            .sortedByDescending { it.balance }
    }

    private fun readPartySummary(c: android.database.Cursor): PartySummary {
        val party = Party(
            id = c.getLong(0),
            name = c.getString(1),
            phone = c.getString(2),
            area = c.getString(3),
            bookingDay = c.getInt(4),
            openingBalance = c.getDouble(5),
            notes = c.getString(6),
            createdAt = c.getLong(7)
        )
        val totalOrder = c.getDouble(8)
        val totalPay = c.getDouble(9)
        val lastTx = if (c.isNull(10)) null else c.getLong(10)
        val txCount = c.getInt(11)
        val balance = party.openingBalance + totalOrder - totalPay
        return PartySummary(party, totalOrder, totalPay, balance, lastTx, txCount)
    }

    fun insertTransaction(tx: KhataTransaction): Long {
        val values = ContentValues().apply {
            put("party_id", tx.partyId)
            put("type", tx.type)
            put("invoice_no", tx.invoiceNo.trim())
            put("tx_date_ms", tx.txDateMs)
            put("amount", tx.amount)
            put("details", tx.details.trim())
            put("payment_method", tx.paymentMethod.trim())
            put("created_at", tx.createdAt)
        }
        return writableDatabase.insert(TBL_TX, null, values)
    }

    fun updateTransaction(tx: KhataTransaction): Int {
        val values = ContentValues().apply {
            put("type", tx.type)
            put("invoice_no", tx.invoiceNo.trim())
            put("tx_date_ms", tx.txDateMs)
            put("amount", tx.amount)
            put("details", tx.details.trim())
            put("payment_method", tx.paymentMethod.trim())
        }
        return writableDatabase.update(TBL_TX, values, "id = ?", arrayOf(tx.id.toString()))
    }

    fun deleteTransaction(txId: Long): Int {
        return writableDatabase.delete(TBL_TX, "id = ?", arrayOf(txId.toString()))
    }

    fun getRecentTransactions(limit: Int = 15): List<KhataTransaction> {
        val sql = """
            SELECT t.id, t.party_id, p.name, p.phone, t.type, t.invoice_no, t.tx_date_ms, t.amount, t.details, t.payment_method, t.created_at
            FROM $TBL_TX t
            INNER JOIN $TBL_PARTIES p ON p.id = t.party_id
            ORDER BY t.tx_date_ms DESC, t.id DESC
            LIMIT ?
        """.trimIndent()
        val list = mutableListOf<KhataTransaction>()
        readableDatabase.rawQuery(sql, arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                list.add(
                    KhataTransaction(
                        id = c.getLong(0),
                        partyId = c.getLong(1),
                        partyName = c.getString(2),
                        partyPhone = c.getString(3),
                        type = c.getString(4),
                        invoiceNo = c.getString(5),
                        txDateMs = c.getLong(6),
                        amount = c.getDouble(7),
                        details = c.getString(8),
                        paymentMethod = c.getString(9),
                        createdAt = c.getLong(10)
                    )
                )
            }
        }
        return list
    }

    /** Full chronological date-wise ledger with running balance for 1 party */
    fun getPartyLedger(
        partyId: Long,
        fromDateMs: Long? = null,
        toDateMs: Long? = null
    ): List<LedgerRow> {
        val party = getPartyById(partyId) ?: return emptyList()
        val rows = mutableListOf<LedgerRow>()
        var running = party.openingBalance

        if (Math.abs(party.openingBalance) > 0.01 && (fromDateMs == null || party.createdAt >= fromDateMs)) {
            rows.add(
                LedgerRow(
                    transaction = null,
                    dateMs = party.createdAt,
                    refNo = "OPEN",
                    typeLabel = "Opening",
                    details = "Purana Baqaya / Opening Balance",
                    debit = if (party.openingBalance > 0) party.openingBalance else 0.0,
                    credit = if (party.openingBalance < 0) -party.openingBalance else 0.0,
                    runningBalance = running
                )
            )
        }

        val sql = """
            SELECT id, party_id, type, invoice_no, tx_date_ms, amount, details, payment_method, created_at
            FROM $TBL_TX
            WHERE party_id = ?
            ORDER BY tx_date_ms ASC, id ASC
        """.trimIndent()

        var broughtForwardAdded = false
        readableDatabase.rawQuery(sql, arrayOf(partyId.toString())).use { c ->
            while (c.moveToNext()) {
                val tx = KhataTransaction(
                    id = c.getLong(0),
                    partyId = c.getLong(1),
                    partyName = party.name,
                    partyPhone = party.phone,
                    type = c.getString(2),
                    invoiceNo = c.getString(3),
                    txDateMs = c.getLong(4),
                    amount = c.getDouble(5),
                    details = c.getString(6),
                    paymentMethod = c.getString(7),
                    createdAt = c.getLong(8)
                )

                val isOrder = tx.type == KhataConstants.TX_ORDER
                val debit = if (isOrder) tx.amount else 0.0
                val credit = if (!isOrder) tx.amount else 0.0

                if (fromDateMs != null && tx.txDateMs < fromDateMs) {
                    running += debit - credit
                    continue
                }
                if (fromDateMs != null && !broughtForwardAdded) {
                    broughtForwardAdded = true
                    rows.clear()
                    rows.add(
                        LedgerRow(
                            transaction = null,
                            dateMs = fromDateMs,
                            refNo = "B/F",
                            typeLabel = "Prev Bal",
                            details = "Pichla Balance (Brought Forward)",
                            debit = if (running > 0) running else 0.0,
                            credit = if (running < 0) -running else 0.0,
                            runningBalance = running
                        )
                    )
                }
                if (toDateMs != null && tx.txDateMs > toDateMs) {
                    continue
                }

                running += debit - credit
                val detailText = buildString {
                    if (tx.details.isNotBlank()) append(tx.details)
                    if (!isOrder && tx.paymentMethod.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(tx.paymentMethod)
                    }
                    if (isEmpty()) append(if (isOrder) "Credit Order / Mall" else "Payment Received")
                }

                rows.add(
                    LedgerRow(
                        transaction = tx,
                        dateMs = tx.txDateMs,
                        refNo = tx.invoiceNo.ifBlank { "-" },
                        typeLabel = if (isOrder) "Order" else "Vasooli",
                        details = detailText,
                        debit = debit,
                        credit = credit,
                        runningBalance = running
                    )
                )
            }
        }
        return rows
    }

    fun getDashboardStats(): DashboardStats {
        val summaries = getPartySummaries()
        val totalParties = summaries.size
        var dueCount = 0
        var totalReceivable = 0.0
        val tomorrowDay = KhataConstants.tomorrowBookingDay()
        var tomorrowDueCount = 0
        var tomorrowDueTotal = 0.0

        for (s in summaries) {
            if (s.balance > 0.01) {
                dueCount++
                totalReceivable += s.balance
                if (s.party.bookingDay == tomorrowDay) {
                    tomorrowDueCount++
                    tomorrowDueTotal += s.balance
                }
            }
        }

        val startToday = KhataConstants.startOfTodayMs()
        val endToday = KhataConstants.endOfTodayMs()
        var todayOrders = 0.0
        var todayPayments = 0.0
        readableDatabase.rawQuery(
            """
            SELECT type, COALESCE(SUM(amount), 0)
            FROM $TBL_TX
            WHERE tx_date_ms BETWEEN ? AND ?
            GROUP BY type
            """.trimIndent(),
            arrayOf(startToday.toString(), endToday.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val type = c.getString(0)
                val sum = c.getDouble(1)
                if (type == KhataConstants.TX_ORDER) todayOrders = sum
                else if (type == KhataConstants.TX_PAYMENT) todayPayments = sum
            }
        }

        return DashboardStats(
            totalParties = totalParties,
            duePartiesCount = dueCount,
            totalReceivable = totalReceivable,
            todayOrdersTotal = todayOrders,
            todayPaymentsTotal = todayPayments,
            tomorrowBookingDueCount = tomorrowDueCount,
            tomorrowBookingDueTotal = tomorrowDueTotal,
            tomorrowDayOfWeek = tomorrowDay
        )
    }

    fun exportBackupJson(prefs: AppPrefs): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("businessName", prefs.businessName)
        root.put("businessPhone", prefs.businessPhone)
        root.put("nextInvoiceSeq", prefs.nextInvoiceSeq)
        root.put("nextReceiptSeq", prefs.nextReceiptSeq)

        val partiesArr = JSONArray()
        readableDatabase.rawQuery(
            "SELECT id, name, phone, area, booking_day, opening_balance, notes, created_at FROM $TBL_PARTIES ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                partiesArr.put(JSONObject().apply {
                    put("id", c.getLong(0))
                    put("name", c.getString(1))
                    put("phone", c.getString(2))
                    put("area", c.getString(3))
                    put("booking_day", c.getInt(4))
                    put("opening_balance", c.getDouble(5))
                    put("notes", c.getString(6))
                    put("created_at", c.getLong(7))
                })
            }
        }
        root.put("parties", partiesArr)

        val txArr = JSONArray()
        readableDatabase.rawQuery(
            "SELECT id, party_id, type, invoice_no, tx_date_ms, amount, details, payment_method, created_at FROM $TBL_TX ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                txArr.put(JSONObject().apply {
                    put("id", c.getLong(0))
                    put("party_id", c.getLong(1))
                    put("type", c.getString(2))
                    put("invoice_no", c.getString(3))
                    put("tx_date_ms", c.getLong(4))
                    put("amount", c.getDouble(5))
                    put("details", c.getString(6))
                    put("payment_method", c.getString(7))
                    put("created_at", c.getLong(8))
                })
            }
        }
        root.put("transactions", txArr)
        return root.toString(2)
    }

    fun restoreBackupJson(jsonText: String, prefs: AppPrefs): Pair<Int, Int> {
        val root = JSONObject(jsonText)
        val partiesArr = root.getJSONArray("parties")
        val txArr = root.getJSONArray("transactions")

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TBL_TX, null, null)
            db.delete(TBL_PARTIES, null, null)

            for (i in 0 until partiesArr.length()) {
                val p = partiesArr.getJSONObject(i)
                val cv = ContentValues().apply {
                    put("id", p.getLong("id"))
                    put("name", p.getString("name"))
                    put("phone", p.optString("phone", ""))
                    put("area", p.optString("area", ""))
                    put("booking_day", p.optInt("booking_day", 0))
                    put("opening_balance", p.optDouble("opening_balance", 0.0))
                    put("notes", p.optString("notes", ""))
                    put("created_at", p.optLong("created_at", System.currentTimeMillis()))
                }
                db.insert(TBL_PARTIES, null, cv)
            }

            for (i in 0 until txArr.length()) {
                val t = txArr.getJSONObject(i)
                val cv = ContentValues().apply {
                    put("id", t.getLong("id"))
                    put("party_id", t.getLong("party_id"))
                    put("type", t.getString("type"))
                    put("invoice_no", t.optString("invoice_no", ""))
                    put("tx_date_ms", t.getLong("tx_date_ms"))
                    put("amount", t.getDouble("amount"))
                    put("details", t.optString("details", ""))
                    put("payment_method", t.optString("payment_method", ""))
                    put("created_at", t.optLong("created_at", System.currentTimeMillis()))
                }
                db.insert(TBL_TX, null, cv)
            }

            if (root.has("businessName")) prefs.businessName = root.getString("businessName")
            if (root.has("businessPhone")) prefs.businessPhone = root.getString("businessPhone")
            if (root.has("nextInvoiceSeq")) prefs.nextInvoiceSeq = root.getInt("nextInvoiceSeq")
            if (root.has("nextReceiptSeq")) prefs.nextReceiptSeq = root.getInt("nextReceiptSeq")

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return partiesArr.length() to txArr.length()
    }

    fun exportSummaryCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("Party Name,Phone,Area,Booking Day,Opening Balance,Total Orders,Total Payments,Net Balance (Baqaya)")
        for (s in getPartySummaries()) {
            val p = s.party
            sb.appendLine(
                listOf(
                    csvEsc(p.name),
                    csvEsc(p.phone),
                    csvEsc(p.area),
                    csvEsc(KhataConstants.dayName(p.bookingDay)),
                    "%.0f".format(p.openingBalance),
                    "%.0f".format(s.totalOrder),
                    "%.0f".format(s.totalPayment),
                    "%.0f".format(s.balance)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun csvEsc(s: String): String {
        val clean = s.replace("\"", "\"\"")
        return "\"$clean\""
    }

    /** Optional demo parties so user can immediately test Alerts & Ledger */
    fun insertSampleDemoData(prefs: AppPrefs) {
        val tomorrow = KhataConstants.tomorrowBookingDay()
        val cal = Calendar.getInstance()

        val p1 = insertParty(
            Party(
                name = "Haji Akram Traders",
                phone = "03001234567",
                area = "Shah Alam Market",
                bookingDay = tomorrow,
                openingBalance = 15000.0
            )
        )
        cal.add(Calendar.DAY_OF_YEAR, -10)
        insertTransaction(
            KhataTransaction(
                partyId = p1,
                type = KhataConstants.TX_ORDER,
                invoiceNo = prefs.previewNextInvoiceNo().also { prefs.consumeInvoiceNo(it) },
                txDateMs = cal.timeInMillis,
                amount = 28500.0,
                details = "15 carton soap, 10 bag sugar"
            )
        )
        cal.add(Calendar.DAY_OF_YEAR, 5)
        insertTransaction(
            KhataTransaction(
                partyId = p1,
                type = KhataConstants.TX_PAYMENT,
                invoiceNo = prefs.previewNextReceiptNo().also { prefs.consumeReceiptNo(it) },
                txDateMs = cal.timeInMillis,
                amount = 18000.0,
                details = "Partial payment",
                paymentMethod = "Cash"
            )
        )

        val p2 = insertParty(
            Party(
                name = "Bismillah General Store",
                phone = "03219876543",
                area = "Anarkali Bazaar",
                bookingDay = tomorrow,
                openingBalance = 8500.0
            )
        )
        insertTransaction(
            KhataTransaction(
                partyId = p2,
                type = KhataConstants.TX_ORDER,
                invoiceNo = prefs.previewNextInvoiceNo().also { prefs.consumeInvoiceNo(it) },
                txDateMs = System.currentTimeMillis(),
                amount = 12000.0,
                details = "20 box tea, 12 oil tins"
            )
        )

        val p3 = insertParty(
            Party(
                name = "Al-Madina Karyana",
                phone = "03335554433",
                area = "Ichhra Market",
                bookingDay = ((tomorrow % 7) + 1),
                openingBalance = 0.0
            )
        )
        insertTransaction(
            KhataTransaction(
                partyId = p3,
                type = KhataConstants.TX_ORDER,
                invoiceNo = prefs.previewNextInvoiceNo().also { prefs.consumeInvoiceNo(it) },
                txDateMs = System.currentTimeMillis(),
                amount = 9500.0,
                details = "Monthly grocery stock"
            )
        )
        insertTransaction(
            KhataTransaction(
                partyId = p3,
                type = KhataConstants.TX_PAYMENT,
                invoiceNo = prefs.previewNextReceiptNo().also { prefs.consumeReceiptNo(it) },
                txDateMs = System.currentTimeMillis(),
                amount = 9500.0,
                details = "Full settled",
                paymentMethod = "JazzCash"
            )
        )
    }

    companion object {
        private const val DB_NAME = "umair_khata.db"
        private const val DB_VERSION = 1
        private const val TBL_PARTIES = "parties"
        private const val TBL_TX = "transactions"

        @Volatile
        private var instance: DatabaseHelper? = null

        fun getInstance(context: Context): DatabaseHelper {
            return instance ?: synchronized(this) {
                instance ?: DatabaseHelper(context.applicationContext).also { instance = it }
            }
        }
    }
}
