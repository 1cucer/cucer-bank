/*
 * Reading the CSV file of a bank, and writing one. It happens entirely on the device.
 */
package com.cucer.bank.engine

import kotlinx.datetime.LocalDate

/** One line of a bank statement. [amount] is what it did to the account: positive came in, negative went out. */
data class StatementLine(val date: LocalDate, val label: String, val amount: Cents)

/**
 * A bank statement as the app understood it.
 *
 * [skipped] counts the rows that looked like payments and were not used, by reason, so that nothing is left
 * out in silence. [balance] is the balance after the newest line, when the bank wrote one into the file.
 */
data class Statement(val lines: List<StatementLine>, val skipped: Map<String, Int> = emptyMap(), val balance: Cents? = null) {
    /** Why a file could not be used, in words for the person who chose it. */
    class Unreadable(message: String) : Exception(message)

    companion object {
        /**
         * Reads the CSV file that a bank offers for download.
         *
         * There is no standard for these files. Banks differ in the separator, the language of the headings,
         * the way they write dates and amounts, and many put a few lines about the account on top. So the
         * reader looks for the first row whose cells name a date and an amount, and takes the columns from there.
         *
         * Only euros are read, because adding up different currencies as if they were one would be wrong.
         */
        fun read(bytes: ByteArray): Statement = read(decode(bytes))

        /** The same for text that was already decoded. */
        fun read(text: String): Statement {
            val (rows, columns) = SEPARATORS.firstNotNullOfOrNull { separator ->
                val rows = cells(text.removePrefix("\uFEFF"), separator)
                val at = rows.indexOfFirst { Columns.of(it) != null }
                if (at < 0) null else rows.drop(at + 1) to Columns.of(rows[at])!!
            } ?: throw Unreadable("No row in this file names a date and an amount. Choose the CSV file your bank offers for download.")

            val payments = rows.filter { row -> row.any(String::isNotBlank) }
            val dates = DateOrder.of(payments.mapNotNull { it.getOrNull(columns.date) })
            val skipped = mutableMapOf<String, Int>()
            // Counts a row that is left out, together with the reason.
            fun skip(reason: String): Nothing? { skipped[reason] = (skipped[reason] ?: 0) + 1; return null }

            data class Read(val line: StatementLine, val balance: Cents?)
            val read = payments.mapNotNull { row ->
                fun cell(at: Int?) = at?.let(row::getOrNull)?.trim().orEmpty()
                val date = dates.read(cell(columns.date)) ?: return@mapNotNull skip("no clear date")
                if (cell(columns.state).lowercase().let { state -> state in UNFINISHED || "vorgemerkt" in state }) return@mapNotNull skip("not completed")
                val currency = cell(columns.currency).uppercase()
                // "Valuta" heads the currency in one country and a date in another, so only a currency code counts here.
                if (currency.length == 3 && currency.all(Char::isLetter) && currency != "EUR") return@mapNotNull skip("not in euros")
                // Some banks write a fee with a minus and some without. It is paid either way.
                val fee = columns.fee?.let { signed(cell(it)) }?.let { if (it < Cents.Zero) -it else it } ?: Cents.Zero
                val gross = columns.amount(::cell) ?: return@mapNotNull skip("no clear amount")
                val amount = gross - fee
                if (amount == Cents.Zero) return@mapNotNull skip("nothing moved")
                val names = if (amount > Cents.Zero) columns.payers + columns.labels else columns.labels
                val label = names.map(::cell).firstOrNull(String::isNotEmpty)?.unguarded() ?: "Payment"
                Read(StatementLine(date, label.split(Regex("\\s+")).joinToString(" ").take(MAX_LABEL), amount), signed(cell(columns.balance)))
            }
            if (read.isEmpty()) throw Unreadable("This file has the right headings but no payment that could be read.")

            // Some banks list the newest payment first and some last. The first and the last row tell which.
            val first = read.first()
            val last = read.last()
            // On a single day only the balances can tell: each must follow from its neighbour. If they fit neither order,
            // or both, no balance is suggested, which is better than a wrong one.
            fun chained(step: (Read, Read) -> Boolean) = read.zipWithNext().all { (one, next) -> one.balance != null && next.balance != null && step(one, next) }
            val newestFirst = first.line.date > last.line.date || first.line.date == last.line.date && chained { one, next -> one.balance!! - one.line.amount == next.balance }
            val newestLast = first.line.date < last.line.date || first.line.date == last.line.date && chained { one, next -> one.balance!! + next.line.amount == next.balance }
            val balance = if (newestFirst == newestLast && first.balance != last.balance) null else if (newestFirst) first.balance else last.balance
            return Statement(read.map { it.line }.sortedBy { it.date }, skipped, balance)
        }

        /** Banks put whole paragraphs into the purpose of a payment. The beginning is enough to recognise it. */
        private const val MAX_LABEL = 60
        /** What may stand between two cells, tried in this order. */
        private val SEPARATORS = listOf(';', ',', '\t')
        /** Payments in one of these states did not move any money, or not yet. German banks also write "Umsatz vorgemerkt". */
        private val UNFINISHED = setOf("pending", "reverted", "declined", "failed", "in asteptare")
    }
}

/** Which column holds what. A bank gives either one signed amount or one column for each direction. */
private class Columns(
    val date: Int,
    val labels: List<Int>,
    /** Who paid, in files that name both sides. It names an income better than the account's own holder. */
    val payers: List<Int>,
    val balance: Int?,
    val currency: Int?,
    val state: Int?,
    val fee: Int?,
    private val signed: Int?,
    private val outgoing: Int?,
    private val incoming: Int?,
) {
    /** What a row did to the account, or null when its amount is not clear. */
    fun amount(cell: (Int?) -> String): Cents? {
        if (signed != null) return signed(cell(signed))
        val out = signed(cell(outgoing)) ?: Cents.Zero
        val into = signed(cell(incoming)) ?: Cents.Zero
        // Some banks write the outgoing column with a minus and some without. It goes out either way.
        return into - (if (out < Cents.Zero) -out else out)
    }

    companion object {
        // In order of preference: the day of booking comes before the day of value, and a name before a purpose.
        private val DATE = listOf(
            "completed date", "buchungstag", "buchungsdatum", "buchung", "booking date", "transaction date", "started date", "data tranzactiei", "date", "datum", "data",
            "valutadatum", "wertstellung", "value date",
        )
        private val AMOUNT = listOf("betrag", "amount", "suma", "umsatz")
        private val OUTGOING = listOf("debit", "soll", "paid out", "money out")
        private val INCOMING = listOf("credit", "haben", "paid in", "money in")
        private val LABEL = listOf(
            "beguenstigter/zahlungspflichtiger", "begünstigter/zahlungspflichtiger", "zahlungsempfänger*in", "zahlungsempfänger",
            "name zahlungsbeteiligter", "auftraggeber/empfänger", "auftraggeber / begünstigter", "partner name", "payee", "counterparty",
            "merchant", "empfänger", "name", "description", "descriere", "detalii tranzactie", "verwendungszweck", "payment reference",
            "reference", "buchungstext", "label", "text",
        )
        private val PAYER = listOf("zahlungspflichtige*r", "zahlungspflichtiger", "payer")
        private val BALANCE = listOf("saldo nach buchung", "balance", "saldo", "sold", "sold contabil", "kontostand")
        private val CURRENCY = listOf("währung", "waehrung", "currency", "valuta", "moneda")
        // The Sparkasse calls it "Info".
        private val STATE = listOf("state", "status", "stare", "info")
        private val FEE = listOf("fee", "gebühr", "comision")

        /** The columns named by this [row], or null when it is not the row of headings. */
        fun of(row: List<String>): Columns? {
            // "Betrag (€)", "Amount (EUR)" and "Betrag in EUR" all mean the amount.
            val names = row.map {
                it.trim().lowercase().replace(Regex("\\s*[(\\[].*?[)\\]]"), "").removeSuffix(" in eur").removeSuffix(" eur").trim()
            }
            fun find(known: List<String>) = known.firstNotNullOfOrNull { name -> names.indexOf(name).takeIf { it >= 0 } }
            val date = find(DATE) ?: return null
            val signed = find(AMOUNT)
            val outgoing = find(OUTGOING)
            val incoming = find(INCOMING)
            if (signed == null && (outgoing == null || incoming == null)) return null
            return Columns(
                date, LABEL.map(names::indexOf).filter { it >= 0 }, PAYER.map(names::indexOf).filter { it >= 0 }, find(BALANCE), find(CURRENCY), find(STATE), find(FEE),
                signed, outgoing, incoming,
            )
        }
    }
}

/** How a file writes its dates. ISO dates are always clear; the others depend on which part comes first. */
private enum class DateOrder {
    DayFirst, MonthFirst;

    /** The date in a cell, or null when it is not a clear one. */
    fun read(text: String): LocalDate? {
        // A time may follow the date, after a space or a T.
        val parts = text.trim().substringBefore(' ').substringBefore('T').split('-', '.', '/').map { it.toIntOrNull() ?: return null }
        if (parts.size != 3) return null
        val (year, month, day) = when {
            parts[0] > 31 -> parts
            this == DayFirst -> parts.reversed()
            else -> listOf(parts[2], parts[0], parts[1])
        }
        return try { LocalDate(if (year < 100) 2000 + year else year, month, day) } catch (_: IllegalArgumentException) { null }
    }

    companion object {
        /**
         * Americans write the month first. A file does so when it uses slashes and some date only makes sense
         * that way. If every date would fit both, the European reading is used, since the app counts in euros.
         */
        fun of(dates: List<String>): DateOrder {
            val slashed = dates.filter { '/' in it }
            return if (slashed.any { DayFirst.read(it) == null && MonthFirst.read(it) != null }) MonthFirst else DayFirst
        }
    }
}

/** Numbers written by a program, with zeros at the end that no person would write. */
private val MACHINE_NUMBER = Regex("\\d{4,}\\.\\d{2}0+|\\d+\\.\\d{2}0{2,}")

/** An amount with its sign, which banks put before or after it, or null when it is not clear. */
private fun signed(text: String): Cents? {
    val plain = text.replace('−', '-').replace("EUR", "", ignoreCase = true).filterNot { it.isWhitespace() || it == '\'' || it == '€' }
    val negative = plain.startsWith('-') || plain.endsWith('-')
    val digits = plain.trim('-', '+')
    // Some files write machine numbers such as 1234.500 or 12.5000, whose last zeros mean nothing. A short
    // number with exactly three decimals is not one of them: 2.500 is how much of Europe writes 2,500.
    val amount = Cents.parse(if (MACHINE_NUMBER.matches(digits)) digits.take(digits.indexOf('.') + 3) else digits)
    return if (negative) amount?.unaryMinus() else amount
}

/** Splits CSV text into cells. A cell in quotes may contain separators, line breaks and doubled quotes. */
private fun cells(text: String, separator: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var at = 0
    fun endCell() { row += cell.toString(); cell.clear() }
    fun endRow() { endCell(); rows += row; row = mutableListOf() }
    while (at < text.length) {
        val char = text[at++]
        when {
            quoted && char == '"' && text.getOrNull(at) == '"' -> { cell.append('"'); at++ }
            quoted && char == '"' -> quoted = false
            quoted -> cell.append(char)
            char == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
            char == separator -> endCell()
            char == '\n' -> endRow()
            char != '\r' -> cell.append(char)
        }
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

/** Most banks write UTF-8. Text that is not valid UTF-8 comes from an older system and is read as Windows-1252. */
private fun decode(bytes: ByteArray): String = try {
    bytes.decodeToString(throwOnInvalidSequence = true)
} catch (_: CharacterCodingException) {
    // The two agree with Unicode for every letter used in Western Europe. Only the euro sign must be moved.
    bytes.joinToString("") { byte -> (byte.toInt() and 0xFF).let { if (it == 0x80) "€" else it.toChar().toString() } }
}

/** The history of [account] as a CSV file that a spreadsheet, or this app, can read again. */
fun Ledger.toCsv(account: Account): String = buildString {
    append("Date;Name;Amount;Balance\r\n")
    var balance = Cents.Zero
    for (entry in entries.filter { it.changeOf(account) != Cents.Zero }.sortedBy { it.date }) {
        val change = entry.changeOf(account)
        balance += change
        append(entry.date).append(';').append(entry.label.quoted()).append(';').append(change.plain()).append(';').append(balance.plain()).append("\r\n")
    }
}

/** An amount as a plain number, such as -12.50, which every spreadsheet understands. */
private fun Cents.plain(): String = (if (value < 0) "-" else "") + format().filter { it.isDigit() || it == '.' }

/** With one of these a spreadsheet begins a formula. */
private val FORMULA = setOf('=', '+', '-', '@', '\t', '\r')

/** The label without the apostrophe that [quoted] puts in front of it. Otherwise it would be another payment when it is read again. */
private fun String.unguarded(): String = if (startsWith('\'') && getOrNull(1) in FORMULA) drop(1) else this

/**
 * A label is written in quotes. One that starts like a formula gets an apostrophe in front, because a
 * spreadsheet would otherwise run a payment's name as a command.
 */
private fun String.quoted(): String {
    val safe = if (firstOrNull() in FORMULA) "'$this" else this
    return "\"" + safe.replace("\"", "\"\"") + "\""
}
