package com.splitmate.app.model

import java.util.UUID

enum class ExpenseType { JOINT, PERSONAL }

/** App-level roles. Display names: Admin, Moderator, Member. */
enum class Role { ADMIN, EDITOR, USER }

fun Role.displayName(): String = when (this) {
    Role.ADMIN -> "Admin"
    Role.EDITOR -> "Moderator"
    Role.USER -> "Member"
}

data class Member(val email: String, val role: Role)

data class AuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val actorEmail: String,
    val action: String
)

data class Person(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorIndex: Int,
    /** Google email this person is tied to. Null = offline person managed by Admin. */
    val email: String? = null,
    /** Excluded people (left the house) stop sharing NEW joint expenses. */
    val active: Boolean = true,
    /** Members added by a Moderator need Admin approval before appearing. */
    val approved: Boolean = true,
    /** Monthly income (in subunits). Private: visible to the person and Admin. */
    val incomeCents: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

/** One line of an itemized receipt. */
data class ReceiptItem(val name: String, val amountCents: Long)

data class Expense(
    val id: String = UUID.randomUUID().toString(),
    val personId: String,
    val amountCents: Long,
    val description: String,
    val type: ExpenseType,
    val timestamp: Long = System.currentTimeMillis(),
    val addedByEmail: String? = null,
    val items: List<ReceiptItem> = emptyList(),
    /** Link to a hosted receipt image (imgbb, gofile, etc.). */
    val receiptUrl: String? = null,
    /** Receipt photo uploaded to the shared Drive media folder. */
    val receiptDriveId: String? = null,
    val category: String = Categories.DEFAULT,
    /**
     * Who shares this JOINT expense. Resolved at creation time so people who
     * leave later keep their share of older expenses. Empty = legacy expense,
     * treated as shared by everyone.
     */
    val participantIds: List<String> = emptyList(),
    /** Bumped on edit so edits win merges across devices. */
    val updatedAt: Long = System.currentTimeMillis()
)

data class Payment(
    val id: String = UUID.randomUUID().toString(),
    val fromId: String,
    val toId: String,
    val amountCents: Long,
    val timestamp: Long = System.currentTimeMillis(),
    /** Optional photo proof (bank transfer screenshot…) on shared Drive. */
    val proofDriveId: String? = null
)

data class Cycle(
    val id: String = UUID.randomUUID().toString(),
    val startedAt: Long = System.currentTimeMillis(),
    val closedAt: Long? = null,
    val expenses: List<Expense> = emptyList(),
    val payments: List<Payment> = emptyList()
)

// ---------------- Disputes ----------------

enum class DisputeStatus { PENDING, OPEN, ADMIN_RESOLVED, CLOSED }

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val senderEmail: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class Dispute(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val openedByEmail: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val status: DisputeStatus = DisputeStatus.PENDING,
    val messages: List<ChatMessage> = emptyList()
)

data class AppState(
    val people: List<Person> = emptyList(),
    val currentCycle: Cycle = Cycle(),
    val pastCycles: List<Cycle> = emptyList(),
    val members: List<Member> = emptyList(),
    val auditLog: List<AuditEntry> = emptyList(),
    val deletedExpenseIds: Set<String> = emptySet(),
    val disputes: List<Dispute> = emptyList(),
    /** Group currency (ISO code). Set by Admin, synced to everyone. */
    val currencyCode: String = "SAR",
    val currencyUpdatedAt: Long = 0L,
    /** Admin-defined monthly bills, auto-added when a new cycle starts. */
    val recurringBills: List<RecurringBill> = emptyList(),
    /** Loans between roommates, overseen by the Admin. Span across cycles. */
    val loans: List<Loan> = emptyList(),
    /** Shared Drive folder holding payment proofs and receipt photos. */
    val driveMediaFolderId: String? = null,
    val driveFileId: String? = null
)

data class Transfer(val fromId: String, val toId: String, val amountCents: Long)

/**
 * Supported currencies. All of these have exactly 100 subunits
 * (riyal = 100 halala, rupee = 100 paisa, dollar = 100 cents…), so the
 * integer-subunit split math is exact for every one of them.
 */
object Currencies {
    data class Currency(val code: String, val symbol: String, val name: String)

    val all = listOf(
        Currency("SAR", "SAR ", "Saudi Riyal"),
        Currency("AED", "AED ", "UAE Dirham"),
        Currency("QAR", "QAR ", "Qatari Riyal"),
        Currency("PKR", "Rs ", "Pakistani Rupee"),
        Currency("INR", "₹", "Indian Rupee"),
        Currency("BDT", "৳", "Bangladeshi Taka"),
        Currency("NPR", "Rs ", "Nepalese Rupee"),
        Currency("LKR", "Rs ", "Sri Lankan Rupee"),
        Currency("USD", "$", "US Dollar"),
        Currency("EUR", "€", "Euro"),
        Currency("GBP", "£", "British Pound"),
        Currency("EGP", "E£", "Egyptian Pound"),
        Currency("TRY", "₺", "Turkish Lira")
    )

    fun symbol(code: String): String =
        all.firstOrNull { it.code == code }?.symbol ?: "$code "
}

/** Spending categories for insights. Stored as plain strings on expenses. */
object Categories {
    val all = listOf(
        "Groceries", "Rent", "Utilities", "Internet",
        "Eating out", "Transport", "Household", "Other"
    )
    const val DEFAULT = "Other"
}

/**
 * A monthly bill the Admin defines once (rent, internet, electricity…).
 * Every time a cycle is closed, each active bill is automatically added
 * as a joint expense in the fresh cycle — no more re-typing rent.
 */
data class RecurringBill(
    val id: String = UUID.randomUUID().toString(),
    val description: String,
    val amountCents: Long,
    val payerId: String,
    val category: String = Categories.DEFAULT,
    val deleted: Boolean = false, // tombstone so removals survive merges
    val updatedAt: Long = System.currentTimeMillis()
)

// ---------------- Loans ----------------

enum class LoanStatus { REQUESTED, ACTIVE, CLOSED }

data class LoanContribution(
    val id: String = UUID.randomUUID().toString(),
    val lenderId: String,
    val amountCents: Long,
    val timestamp: Long = System.currentTimeMillis()
)

data class LoanRepayment(
    val id: String = UUID.randomUUID().toString(),
    val lenderId: String,
    val amountCents: Long,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * A loan overseen by the Admin. Lifecycle:
 *  REQUESTED — Admin posts "borrower needs X"; people pledge what they want.
 *  ACTIVE    — auto when pledges reach the target, or Admin activates early
 *              with whatever was gathered (that becomes the loan amount).
 *  CLOSED    — Admin closes it (normally after everything is repaid).
 *
 * While ACTIVE, each lender's OUTSTANDING amount (contributed − repaid)
 * is added into the who-owes-whom math on top of joint splits — so the
 * borrower owes Joint + Loan, while joint splitting itself is unchanged.
 * Loans live outside cycles: closing a month never erases a loan.
 */
data class Loan(
    val id: String = UUID.randomUUID().toString(),
    val borrowerId: String,
    val requestedCents: Long,
    val note: String = "",
    val status: LoanStatus = LoanStatus.REQUESTED,
    val createdAt: Long = System.currentTimeMillis(),
    val activatedAt: Long? = null,
    val closedAt: Long? = null,
    val contributions: List<LoanContribution> = emptyList(),
    val repayments: List<LoanRepayment> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val pledgedCents: Long get() = contributions.sumOf { it.amountCents }

    fun contributedBy(lenderId: String): Long =
        contributions.filter { it.lenderId == lenderId }.sumOf { it.amountCents }

    fun repaidTo(lenderId: String): Long =
        repayments.filter { it.lenderId == lenderId }.sumOf { it.amountCents }

    fun outstandingFor(lenderId: String): Long =
        (contributedBy(lenderId) - repaidTo(lenderId)).coerceAtLeast(0L)

    val lenderIds: List<String> get() = contributions.map { it.lenderId }.distinct()

    val totalOutstanding: Long get() = lenderIds.sumOf { outstandingFor(it) }
}

/**
 * Settlement math. All in integer cents; every expense's debits and credits
 * sum to exactly zero, so the whole ledger always balances.
 */
object Ledger {

    /**
     * Net balance per person for one cycle, in cents.
     * Positive -> should RECEIVE. Negative -> OWES.
     *
     * Each JOINT expense is split only between its participants (everyone,
     * if none recorded); the payer is credited the full amount. People who
     * were excluded later still carry their share of expenses from when they
     * participated — their leftover debt stays visible until settled.
     */
    fun netBalances(
        people: List<Person>,
        cycle: Cycle,
        loans: List<Loan> = emptyList()
    ): Map<String, Long> {
        val ids = people.filter { it.approved }.map { it.id }
        if (ids.isEmpty()) return emptyMap()
        val idSet = ids.toSet()
        val net = HashMap<String, Long>()
        for (id in ids) net[id] = 0L

        for (e in cycle.expenses) {
            if (e.type != ExpenseType.JOINT) continue
            val parts = e.participantIds.filter { it in idSet }.ifEmpty { ids }
            if (parts.isEmpty()) continue
            val base = e.amountCents / parts.size
            val remainder = (e.amountCents % parts.size).toInt()
            parts.sorted().forEachIndexed { index, pid ->
                val share = base + if (index < remainder) 1L else 0L
                net[pid] = (net[pid] ?: 0L) - share
            }
            if (e.personId in idSet) {
                net[e.personId] = (net[e.personId] ?: 0L) + e.amountCents
            }
        }

        for (p in cycle.payments) {
            if (p.fromId in net) net[p.fromId] = (net[p.fromId] ?: 0L) + p.amountCents
            if (p.toId in net) net[p.toId] = (net[p.toId] ?: 0L) - p.amountCents
        }

        // Active loans: the borrower owes each lender their outstanding
        // remainder, on top of the joint splits above.
        for (loan in loans) {
            if (loan.status != LoanStatus.ACTIVE) continue
            if (loan.borrowerId !in idSet) continue
            for (lenderId in loan.lenderIds) {
                if (lenderId !in idSet) continue
                val outstanding = loan.outstandingFor(lenderId)
                if (outstanding <= 0) continue
                net[loan.borrowerId] = (net[loan.borrowerId] ?: 0L) - outstanding
                net[lenderId] = (net[lenderId] ?: 0L) + outstanding
            }
        }
        return net
    }

    /** Greedy largest-debtor / largest-creditor matching -> minimal transfers. */
    fun transfers(net: Map<String, Long>): List<Transfer> {
        val debtors = net.filter { it.value < 0 }
            .map { it.key to it.value }.sortedBy { it.second }.toMutableList()
        val creditors = net.filter { it.value > 0 }
            .map { it.key to it.value }.sortedByDescending { it.second }.toMutableList()

        val result = mutableListOf<Transfer>()
        var i = 0
        var j = 0
        while (i < debtors.size && j < creditors.size) {
            val owe = -debtors[i].second
            val receive = creditors[j].second
            val amount = minOf(owe, receive)
            if (amount > 0) result.add(Transfer(debtors[i].first, creditors[j].first, amount))
            debtors[i] = debtors[i].first to (debtors[i].second + amount)
            creditors[j] = creditors[j].first to (creditors[j].second - amount)
            if (debtors[i].second == 0L) i++
            if (creditors[j].second == 0L) j++
        }
        return result
    }

    fun totalJoint(cycle: Cycle): Long =
        cycle.expenses.filter { it.type == ExpenseType.JOINT }.sumOf { it.amountCents }

    // ---------------- Merging ----------------

    private fun <T> unionNewer(
        a: List<T>, b: List<T>, id: (T) -> String, updated: (T) -> Long
    ): List<T> {
        val map = LinkedHashMap<String, T>()
        for (item in a + b) {
            val key = id(item)
            val existing = map[key]
            if (existing == null || updated(item) > updated(existing)) map[key] = item
        }
        return map.values.toList()
    }

    /**
     * Merges two app states from different devices so nothing is ever lost:
     * records union by id, edits win by updatedAt, deletions win via
     * tombstones, dispute messages union across copies.
     */
    fun merge(a: AppState, b: AppState): AppState {
        val tombstones = a.deletedExpenseIds + b.deletedExpenseIds
        val people = unionNewer(a.people, b.people, { it.id }, { it.updatedAt })
        val members = (a.members + b.members).distinctBy { it.email.lowercase() }
        val audit = (a.auditLog + b.auditLog)
            .distinctBy { it.id }
            .sortedByDescending { it.timestamp }
            .take(500)

        val disputeIds = (a.disputes + b.disputes).map { it.id }.distinct()
        val disputes = disputeIds.map { id ->
            val da = a.disputes.firstOrNull { it.id == id }
            val db = b.disputes.firstOrNull { it.id == id }
            when {
                da == null -> db!!
                db == null -> da
                else -> {
                    // Status must follow the lifecycle order and never regress:
                    // a device that hasn't synced yet still thinks a dispute is
                    // PENDING, and its stale copy must not undo an Admin's OPEN
                    // or RESOLVED. So we take whichever status is FURTHER along.
                    // (Only the Admin's reopen moves it backwards, and that lands
                    // as a fresh updatedAt on both once they sync.)
                    val newer = if (db.updatedAt > da.updatedAt) db else da
                    val older = if (newer === db) da else db
                    // Normally the further-along status wins so a stale device
                    // can't undo progress. Exception: an Admin reopen is a
                    // deliberate step back, and it carries the newest timestamp,
                    // so if the newer copy is LESS far along we honour it.
                    val status = when {
                        newer.status.ordinal < older.status.ordinal -> newer.status
                        da.status.ordinal >= db.status.ordinal -> da.status
                        else -> db.status
                    }
                    val messages = (da.messages + db.messages)
                        .distinctBy { it.id }
                        .sortedBy { it.timestamp }
                    newer.copy(status = status, messages = messages)
                }
            }
        }.sortedByDescending { it.createdAt }

        val base = if (b.pastCycles.size > a.pastCycles.size) b else a
        val other = if (base === a) b else a

        fun mergeCycleContents(x: Cycle, y: Cycle?): Cycle {
            val expenses = unionNewer(
                x.expenses, y?.expenses ?: emptyList(), { it.id }, { it.updatedAt }
            ).filter { it.id !in tombstones }.sortedBy { it.timestamp }
            val payments = (x.payments + (y?.payments ?: emptyList()))
                .distinctBy { it.id }
                .sortedBy { it.timestamp }
            // Keep the earliest start so "since <date>" is stable across devices,
            // and keep whichever id sorts lower so both devices pick the same one.
            val startedAt = minOf(x.startedAt, y?.startedAt ?: x.startedAt)
            val id = listOfNotNull(x.id, y?.id).minOrNull() ?: x.id
            return x.copy(id = id, startedAt = startedAt, expenses = expenses, payments = payments)
        }

        // The "current cycle" is the single open (not-yet-closed) cycle. Because
        // each device generates its own cycle id on first run, we CANNOT match by
        // id — instead we treat both devices' current cycles as the same logical
        // cycle and merge their contents together. This is what makes every
        // roommate see every expense (fixes balances being wrong on other phones).
        var current = mergeCycleContents(base.currentCycle, other.currentCycle)

        // Past (closed) cycles do have stable ids by the time they're closed, so
        // match those by id and carry over any the base device hasn't seen.
        val otherPastById = other.pastCycles.associateBy { it.id }
        val past = base.pastCycles.map { mergeCycleContents(it, otherPastById[it.id]) }
        val baseIds = base.pastCycles.map { it.id }.toSet()
        val extraPast = other.pastCycles.filter { it.id !in baseIds }
        val allPast = (past + extraPast).sortedByDescending { it.startedAt }

        // If one device already closed a cycle, its expenses now live in a past
        // cycle. A device that hasn't synced still has them in ITS current cycle,
        // and the union above would resurrect them into the fresh current cycle
        // (double-counting settled expenses). So drop anything already archived.
        val archivedExpenseIds = allPast.flatMap { it.expenses.map { e -> e.id } }.toSet()
        val archivedPaymentIds = allPast.flatMap { it.payments.map { p -> p.id } }.toSet()
        if (archivedExpenseIds.isNotEmpty() || archivedPaymentIds.isNotEmpty()) {
            current = current.copy(
                expenses = current.expenses.filter { it.id !in archivedExpenseIds },
                payments = current.payments.filter { it.id !in archivedPaymentIds }
            )
        }

        // Currency: whichever device changed it most recently wins.
        val currencySource = if (b.currencyUpdatedAt > a.currencyUpdatedAt) b else a

        return AppState(
            people = people,
            currentCycle = current,
            pastCycles = allPast,
            members = members,
            auditLog = audit,
            deletedExpenseIds = tombstones,
            disputes = disputes,
            currencyCode = currencySource.currencyCode,
            currencyUpdatedAt = currencySource.currencyUpdatedAt,
            recurringBills = unionNewer(
                a.recurringBills, b.recurringBills, { it.id }, { it.updatedAt }
            ),
            loans = run {
                val ids = (a.loans + b.loans).map { it.id }.distinct()
                ids.map { id ->
                    val la = a.loans.firstOrNull { it.id == id }
                    val lb = b.loans.firstOrNull { it.id == id }
                    when {
                        la == null -> lb!!
                        lb == null -> la
                        else -> {
                            val newer = if (lb.updatedAt > la.updatedAt) lb else la
                            // Status only moves forward (REQUESTED->ACTIVE->CLOSED),
                            // so a stale device can't undo an activation/closure.
                            val status =
                                if (lb.status.ordinal >= la.status.ordinal) lb.status
                                else la.status
                            newer.copy(
                                status = status,
                                contributions = (la.contributions + lb.contributions)
                                    .distinctBy { it.id }.sortedBy { it.timestamp },
                                repayments = (la.repayments + lb.repayments)
                                    .distinctBy { it.id }.sortedBy { it.timestamp }
                            )
                        }
                    }
                }.sortedByDescending { it.createdAt }
            },
            driveMediaFolderId = base.driveMediaFolderId ?: other.driveMediaFolderId,
            driveFileId = base.driveFileId ?: other.driveFileId
        )
    }
}
