package com.cucer.bank

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Scheduled
import com.cucer.bank.engine.Walks
import com.cucer.bank.engine.euros
import kotlinx.datetime.LocalDate

/** The bank, plus the payment the person is thinking about but has not made. */
@Stable
class BankState(val today: LocalDate) {
    private val walks = Walks.simulate(today, Demo.recurring)

    var bank by mutableStateOf(Demo.bank(today, walks))
        private set
    private var history by mutableStateOf(emptyList<Bank>())

    var amount by mutableStateOf(890.euros)
        private set
    var day by mutableIntStateOf(0)
        private set

    val outlook by derivedStateOf { Outlook(walks, bank.balance, bank.scheduled) }
    val free by derivedStateOf { outlook.freeToSpend() }
    val risk by derivedStateOf { outlook.risk(amount, day) }

    /** A day that makes this payment fine, when the chosen one does not. */
    val betterDay by derivedStateOf {
        if (amount == Cents.Zero || risk <= Outlook.ACCEPTED_RISK) null else outlook.firstGoodDay(amount)
    }

    val canCommit by derivedStateOf { if (day == 0) bank.canPay(amount) else amount > Cents.Zero }
    val canUndo get() = history.isNotEmpty()
    val canTopUp by derivedStateOf { bank.ledger.balance(Demo.Reserve) >= TopUp }

    fun tryAmount(value: Cents) { amount = value }
    fun tryDay(value: Int) { day = value.coerceIn(0, outlook.lastDay) }

    fun commit() {
        if (!canCommit) return
        val label = Demo.ideas.find { it.amount == amount }?.label ?: "Payment"
        change(
            if (day == 0) bank.pay(today, label, Demo.Merchant, amount)
            else bank.schedule(Scheduled(outlook.date(day), label, amount)),
        )
        amount = Cents.Zero
    }

    fun topUp() { if (canTopUp) change(bank.transfer(today, Demo.Reserve, TopUp)) }

    fun undo() {
        bank = history.lastOrNull() ?: return
        history = history.dropLast(1)
    }

    private fun change(next: Bank) {
        history = history + bank
        bank = next
    }

    companion object {
        val TopUp = 500.euros
    }
}
