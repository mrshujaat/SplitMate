package com.splitmate.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.splitmate.app.model.AppState
import com.splitmate.app.model.Categories
import com.splitmate.app.model.Loan
import com.splitmate.app.model.LoanContribution
import com.splitmate.app.model.LoanRepayment
import com.splitmate.app.model.LoanStatus
import com.splitmate.app.model.RecurringBill
import com.splitmate.app.model.AuditEntry
import com.splitmate.app.model.ChatMessage
import com.splitmate.app.model.Cycle
import com.splitmate.app.model.Dispute
import com.splitmate.app.model.DisputeStatus
import com.splitmate.app.model.Expense
import com.splitmate.app.model.ExpenseType
import com.splitmate.app.model.Ledger
import com.splitmate.app.model.Member
import com.splitmate.app.model.Payment
import com.splitmate.app.model.Person
import com.splitmate.app.model.ReceiptItem
import com.splitmate.app.model.Role
import com.splitmate.app.model.Transfer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single source of truth. State lives in memory as Compose state and is
 * persisted to a JSON file in internal app storage (offline-first). The
 * same JSON is what syncs to the shared Google Drive file.
 */
object Repository {

    var state by mutableStateOf(AppState())
        private set

    /** Email of the Google account signed in on THIS device. */
    var currentUserEmail by mutableStateOf<String?>(null)

    private var file: File? = null
    private var appContext: Context? = null

    fun init(context: Context) {
        if (file == null) {
            appContext = context.applicationContext
            file = File(context.filesDir, "splitmate.json")
            load()
        }
    }

    // ---------- Roles & permissions ----------

    val myRole: Role
        get() {
            if (state.members.isEmpty()) return Role.ADMIN // local-only mode
            val email = currentUserEmail ?: return Role.USER
            return state.members.firstOrNull { it.email.equals(email, ignoreCase = true) }?.role
                ?: Role.USER
        }

    val isAdmin: Boolean get() = myRole == Role.ADMIN
    val isModerator: Boolean get() = myRole == Role.EDITOR

    /** Admin and Moderator can edit/delete any expense and close cycles. */
    val canManage: Boolean get() = isAdmin || isModerator

    /** The Person tied to the signed-in account, if any. */
    val myPerson: Person?
        get() = state.people.firstOrNull {
            it.email != null && it.email.equals(currentUserEmail, ignoreCase = true)
        }

    /** Approved people, i.e. everyone who shows in the app. */
    val visiblePeople: List<Person> get() = state.people.filter { it.approved }

    /** Approved AND active people — the ones sharing NEW joint expenses. */
    val activePeople: List<Person> get() = state.people.filter { it.approved && it.active }

    private fun actor(): String = currentUserEmail ?: "this device"

    private fun log(action: String) {
        val entry = AuditEntry(actorEmail = actor(), action = action)
        state = state.copy(auditLog = (listOf(entry) + state.auditLog).take(500))
    }

    fun personName(id: String): String =
        state.people.firstOrNull { it.id == id }?.name ?: "?"

    fun personNameByEmail(email: String): String =
        state.people.firstOrNull { it.email?.equals(email, true) == true }?.name ?: email

    // ---------- People (Admin manages; Moderators propose Members) ----------

    fun addPerson(name: String, email: String? = null) {
        if (!isAdmin) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val normalizedEmail = email?.trim()?.lowercase()?.ifBlank { null }
        if (normalizedEmail != null &&
            state.people.any { it.email?.equals(normalizedEmail, true) == true }
        ) return // 1 email = 1 person
        val person = Person(
            name = trimmed,
            colorIndex = state.people.size,
            email = normalizedEmail
        )
        state = state.copy(people = state.people + person)
        ensureMember(normalizedEmail)
        log(
            "Added ${if (normalizedEmail == null) "offline person" else "member"} " +
                "\"$trimmed\"" + (normalizedEmail?.let { " ($it)" } ?: "")
        )
        save()
    }

    fun renamePerson(personId: String, name: String) {
        if (!isAdmin) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val old = personName(personId)
        state = state.copy(
            people = state.people.map {
                if (it.id == personId) it.copy(name = trimmed, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        log("Renamed \"$old\" to \"$trimmed\"")
        save()
    }

    fun setPersonEmail(personId: String, email: String) {
        if (!isAdmin) return
        val normalized = email.trim().lowercase()
        if (normalized.isBlank()) return
        if (state.people.any { it.id != personId && it.email?.equals(normalized, true) == true }) return
        state = state.copy(
            people = state.people.map {
                if (it.id == personId) it.copy(email = normalized, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        ensureMember(normalized)
        log("Linked ${personName(personId)} to $normalized")
        save()
    }

    /** Include/exclude someone from sharing NEW joint expenses. */
    fun setPersonActive(personId: String, active: Boolean) {
        if (!isAdmin) return
        state = state.copy(
            people = state.people.map {
                if (it.id == personId) it.copy(active = active, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        log((if (active) "Included" else "Excluded") + " ${personName(personId)}")
        save()
    }

    /** Admin approves a Member that a Moderator proposed. */
    fun approvePerson(personId: String) {
        if (!isAdmin) return
        state = state.copy(
            people = state.people.map {
                if (it.id == personId) it.copy(approved = true, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        log("Approved ${personName(personId)}")
        save()
    }

    fun deletePerson(id: String): Boolean {
        if (!isAdmin) return false
        val c = state.currentCycle
        val involved = c.expenses.any { it.personId == id } ||
            c.payments.any { it.fromId == id || it.toId == id }
        if (involved) return false
        val name = personName(id)
        state = state.copy(people = state.people.filterNot { it.id == id })
        log("Removed \"$name\"")
        save()
        return true
    }

    /**
     * Called after joining/syncing a shared file: if my signed-in email is a
     * member but has no Person yet, auto-create one (Admin can rename it).
     */
    fun ensureSelfPerson() {
        val email = currentUserEmail?.lowercase() ?: return
        if (state.members.isEmpty()) return
        if (state.members.none { it.email.equals(email, true) }) return
        if (state.people.any { it.email?.equals(email, true) == true }) return
        val defaultName = email.substringBefore("@")
        val amAdmin = state.members.firstOrNull { it.email.equals(email, true) }?.role == Role.ADMIN
        state = state.copy(
            people = state.people + Person(
                name = defaultName,
                colorIndex = state.people.size,
                email = email,
                approved = amAdmin // Admin is auto-approved; everyone else pending
            )
        )
        log(
            "Joined and was auto-added to People as \"$defaultName\"" +
                if (amAdmin) "" else " (awaiting Admin approval)"
        )
        save()
    }

    // ---------- Expense visibility (privacy rules) ----------

    /**
     * Personal expenses are private: visible only to the person who owns
     * them and to the Admin. Joint expenses are visible to everyone.
     */
    fun canSeeExpense(e: Expense): Boolean {
        if (e.type == ExpenseType.JOINT) return true
        if (isAdmin) return true
        val owner = state.people.firstOrNull { it.id == e.personId }
        val mine = owner?.email?.equals(currentUserEmail, true) == true ||
            (e.addedByEmail != null && e.addedByEmail.equals(currentUserEmail, true))
        return mine
    }

    // ---------- Expenses ----------

    fun addExpense(
        personId: String,
        amountCents: Long,
        description: String,
        type: ExpenseType,
        items: List<ReceiptItem> = emptyList(),
        receiptUrl: String? = null,
        participantIds: List<String> = emptyList(),
        category: String = Categories.DEFAULT,
        receiptDriveId: String? = null
    ): String? {
        if (amountCents <= 0) return null
        val payer = state.people.firstOrNull { it.id == personId } ?: return null
        if (!payer.approved) return null
        if (!canManage) {
            // Members can only log as themselves, and only while included.
            val mine = payer.email?.equals(currentUserEmail, true) == true
            if (!mine || !payer.active) return null
        }
        val resolvedParticipants = if (type == ExpenseType.JOINT) {
            participantIds.ifEmpty { activePeople.map { it.id } }
        } else emptyList()

        val expense = Expense(
            personId = personId,
            amountCents = amountCents,
            description = description.trim(),
            type = type,
            addedByEmail = currentUserEmail,
            items = items,
            receiptUrl = receiptUrl?.trim()?.ifBlank { null },
            receiptDriveId = receiptDriveId,
            category = category,
            participantIds = resolvedParticipants
        )
        val c = state.currentCycle
        state = state.copy(currentCycle = c.copy(expenses = c.expenses + expense))
        log(
            "Added ${if (type == ExpenseType.JOINT) "joint" else "personal"} expense " +
                "for ${payer.name}: ${expense.description.ifBlank { "(no note)" }}, " +
                "${amountCents / 100.0}" +
                (if (type == ExpenseType.JOINT)
                    " shared by ${resolvedParticipants.size} people" else "")
        )
        save()
        if (type == ExpenseType.JOINT) {
            com.splitmate.app.firebase.FirebaseHub.postEvent(
                "expense",
                "New expense: ${expense.description.ifBlank { "(no note)" }}",
                "${payer.name} · ${amountCents / 100.0}"
            )
        }
        return expense.id
    }

    /** Admin/Moderator edit an expense; the change is logged for everyone. */
    fun editExpense(
        expenseId: String,
        amountCents: Long,
        description: String,
        type: ExpenseType,
        items: List<ReceiptItem>,
        receiptUrl: String?,
        participantIds: List<String>,
        category: String = Categories.DEFAULT
    ) {
        if (!canManage) return
        if (amountCents <= 0) return
        val c = state.currentCycle
        val old = c.expenses.firstOrNull { it.id == expenseId } ?: return
        val resolvedParticipants = if (type == ExpenseType.JOINT) {
            participantIds.ifEmpty { activePeople.map { it.id } }
        } else emptyList()
        val updated = old.copy(
            amountCents = amountCents,
            description = description.trim(),
            type = type,
            items = items,
            receiptUrl = receiptUrl?.trim()?.ifBlank { null },
            participantIds = resolvedParticipants,
            category = category,
            updatedAt = System.currentTimeMillis()
        )
        state = state.copy(
            currentCycle = c.copy(
                expenses = c.expenses.map { if (it.id == expenseId) updated else it }
            )
        )
        log(
            "Edited expense of ${personName(old.personId)}: " +
                "${old.amountCents / 100.0} -> ${amountCents / 100.0} " +
                "(${updated.description.ifBlank { "no note" }})"
        )
        save()
    }

    fun canDeleteExpense(e: Expense): Boolean =
        canManage || (e.addedByEmail != null && e.addedByEmail.equals(currentUserEmail, true))

    fun deleteExpense(id: String) {
        val e = state.currentCycle.expenses.firstOrNull { it.id == id } ?: return
        if (!canDeleteExpense(e)) return
        val c = state.currentCycle
        state = state.copy(
            currentCycle = c.copy(expenses = c.expenses.filterNot { it.id == id }),
            deletedExpenseIds = state.deletedExpenseIds + id
        )
        log("Deleted expense of ${personName(e.personId)} (${e.amountCents / 100.0})")
        save()
    }

    // ---------- Settling ----------

    /**
     * Records a payment from one person to another. [amountCents] may be LESS
     * than the full owed amount (partial payment) — the remaining balance
     * simply stays owed and shows as a smaller transfer. [proofDriveId] is an
     * optional photo proof uploaded to the shared Drive folder.
     */
    fun registerPayment(transfer: Transfer, amountCents: Long = transfer.amountCents, proofDriveId: String? = null) {
        if (amountCents <= 0 || amountCents > transfer.amountCents) return
        val c = state.currentCycle
        val payment = Payment(
            fromId = transfer.fromId,
            toId = transfer.toId,
            amountCents = amountCents,
            proofDriveId = proofDriveId
        )
        state = state.copy(currentCycle = c.copy(payments = c.payments + payment))
        log(
            "Payment: ${personName(transfer.fromId)} -> " +
                "${personName(transfer.toId)} (${amountCents / 100.0})" +
                (if (amountCents < transfer.amountCents) " [partial]" else "") +
                (if (proofDriveId != null) " [proof attached]" else "")
        )
        save()
        com.splitmate.app.firebase.FirebaseHub.postEvent(
            "payment",
            "Payment recorded",
            "${personName(transfer.fromId)} paid ${personName(transfer.toId)} ${amountCents / 100.0}"
        )
    }

    fun startNewCycle() {
        if (!canManage) return
        val closed = state.currentCycle.copy(closedAt = System.currentTimeMillis())
        // Auto-add the Admin-defined monthly bills into the fresh cycle.
        val participants = activePeople.map { it.id }
        val billExpenses = state.recurringBills
            .filter { !it.deleted && state.people.any { p -> p.id == it.payerId } }
            .map { bill ->
                Expense(
                    personId = bill.payerId,
                    amountCents = bill.amountCents,
                    description = bill.description,
                    type = ExpenseType.JOINT,
                    addedByEmail = currentUserEmail,
                    category = bill.category,
                    participantIds = participants
                )
            }
        state = state.copy(
            currentCycle = Cycle(expenses = billExpenses),
            pastCycles = listOf(closed) + state.pastCycles
        )
        log(
            "Closed cycle and started a new one" +
                if (billExpenses.isNotEmpty()) " (${billExpenses.size} monthly bills auto-added)" else ""
        )
        save()
    }

    // ---------- Recurring bills (Admin only) ----------

    val activeBills: List<RecurringBill>
        get() = state.recurringBills.filter { !it.deleted }

    fun addBill(description: String, amountCents: Long, payerId: String, category: String) {
        if (!isAdmin) return
        if (description.isBlank() || amountCents <= 0) return
        val bill = RecurringBill(
            description = description.trim(),
            amountCents = amountCents,
            payerId = payerId,
            category = category
        )
        state = state.copy(recurringBills = state.recurringBills + bill)
        log("Added monthly bill \"${bill.description}\" (${amountCents / 100.0})")
        save()
    }

    fun removeBill(id: String) {
        if (!isAdmin) return
        val bill = state.recurringBills.firstOrNull { it.id == id } ?: return
        state = state.copy(
            recurringBills = state.recurringBills.map {
                if (it.id == id) it.copy(deleted = true, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        log("Removed monthly bill \"${bill.description}\"")
        save()
    }

    /** Admin creates/links the shared media folder for proofs and receipts. */
    fun setMediaFolderId(id: String) {
        if (!isAdmin) return
        state = state.copy(driveMediaFolderId = id)
        log("Created shared media folder for proofs and receipts")
        save()
    }

    // ---------- Members / roles ----------

    private fun ensureMember(email: String?, role: Role = Role.USER) {
        val e = email?.trim()?.lowercase() ?: return
        if (e.isEmpty() || state.members.any { it.email.equals(e, true) }) return
        if (state.members.isEmpty()) return // local mode: no member system yet
        state = state.copy(members = state.members + Member(e, role))
    }

    /**
     * Admin adds Members directly (auto-approved Person). A Moderator may
     * propose Members too, but their Person stays hidden until Admin approves.
     */
    fun addMember(email: String, role: Role) {
        if (!canManage) return
        val effectiveRole = if (isAdmin) role else Role.USER // Moderators add Members only
        val e = email.trim().lowercase()
        if (e.isEmpty() || state.members.any { it.email.equals(e, true) }) return
        state = state.copy(members = state.members + Member(e, effectiveRole))
        if (state.people.none { it.email?.equals(e, true) == true }) {
            state = state.copy(
                people = state.people + Person(
                    name = e.substringBefore("@"),
                    colorIndex = state.people.size,
                    email = e,
                    approved = isAdmin // Moderator-added members await approval
                )
            )
        }
        log(
            "Added member $e as ${effectiveRole.name}" +
                if (!isAdmin) " (awaiting Admin approval)" else ""
        )
        save()
    }

    fun setRole(email: String, role: Role) {
        if (!isAdmin) return
        val admins = state.members.count { it.role == Role.ADMIN }
        val target = state.members.firstOrNull { it.email.equals(email, true) } ?: return
        if (target.role == Role.ADMIN && role != Role.ADMIN && admins <= 1) return
        state = state.copy(
            members = state.members.map {
                if (it.email.equals(email, true)) it.copy(role = role) else it
            }
        )
        log("Changed role of $email to ${role.name}")
        save()
    }

    fun removeMember(email: String) {
        if (!isAdmin) return
        val target = state.members.firstOrNull { it.email.equals(email, true) } ?: return
        if (target.role == Role.ADMIN && state.members.count { it.role == Role.ADMIN } <= 1) return
        state = state.copy(members = state.members.filterNot { it.email.equals(email, true) })
        log("Removed member $email")
        save()
    }

    fun bootstrapAdmin() {
        val email = currentUserEmail ?: return
        if (state.members.none { it.email.equals(email, true) }) {
            state = state.copy(members = state.members + Member(email.lowercase(), Role.ADMIN))
        }
        // The Admin is also a Person and shares expenses like everyone.
        if (state.people.none { it.email?.equals(email, true) == true }) {
            state = state.copy(
                people = state.people + Person(
                    name = email.substringBefore("@"),
                    colorIndex = state.people.size,
                    email = email.lowercase()
                )
            )
        }
        log("Became Admin (created shared database)")
        save()
    }

    // ---------- Disputes ----------

    /** Disputes the current user is allowed to see. */
    val visibleDisputes: List<Dispute>
        get() = state.disputes.filter {
            it.status != DisputeStatus.PENDING || isAdmin ||
                it.openedByEmail.equals(currentUserEmail, true)
        }

    fun openDispute(title: String) {
        val email = currentUserEmail ?: return
        val t = title.trim()
        if (t.isEmpty()) return
        val dispute = Dispute(title = t, openedByEmail = email.lowercase())
        state = state.copy(disputes = listOf(dispute) + state.disputes)
        log("Opened a dispute: \"$t\" (awaiting Admin approval)")
        save()
        com.splitmate.app.firebase.FirebaseHub.postEvent(
            "dispute", "New dispute", "${personNameByEmail(email)}: $t"
        )
    }

    fun approveDispute(id: String) {
        if (!isAdmin) return
        updateDispute(id) { it.copy(status = DisputeStatus.OPEN) }
        log("Approved dispute")
    }

    fun adminResolveDispute(id: String) {
        if (!isAdmin) return
        updateDispute(id) { it.copy(status = DisputeStatus.ADMIN_RESOLVED) }
        log("Marked dispute resolved (awaiting opener confirmation)")
    }

    fun openerResolveDispute(id: String) {
        val d = state.disputes.firstOrNull { it.id == id } ?: return
        if (!d.openedByEmail.equals(currentUserEmail, true)) return
        if (d.status != DisputeStatus.ADMIN_RESOLVED) return
        updateDispute(id) { it.copy(status = DisputeStatus.CLOSED) }
        log("Confirmed dispute resolved")
    }

    fun reopenDispute(id: String) {
        if (!isAdmin) return
        updateDispute(id) { it.copy(status = DisputeStatus.OPEN) }
        log("Reopened dispute")
    }

    fun sendDisputeMessage(id: String, text: String) {
        val email = currentUserEmail ?: return
        val t = text.trim()
        if (t.isEmpty()) return
        val d = state.disputes.firstOrNull { it.id == id } ?: return
        if (d.status == DisputeStatus.CLOSED) return
        updateDispute(id) {
            it.copy(messages = it.messages + ChatMessage(senderEmail = email.lowercase(), text = t))
        }
    }

    private fun updateDispute(id: String, transform: (Dispute) -> Dispute) {
        state = state.copy(
            disputes = state.disputes.map {
                if (it.id == id) transform(it).copy(updatedAt = System.currentTimeMillis())
                else it
            }
        )
        save()
    }

    // ---------- Income & overspend ----------

    /** Income is private: each person sets their own; Admin can set anyone's. */
    fun setIncome(personId: String, incomeCents: Long) {
        val person = state.people.firstOrNull { it.id == personId } ?: return
        val mine = person.email?.equals(currentUserEmail, true) == true
        if (!mine && !isAdmin) return
        if (incomeCents < 0) return
        state = state.copy(
            people = state.people.map {
                if (it.id == personId)
                    it.copy(incomeCents = incomeCents, updatedAt = System.currentTimeMillis())
                else it
            }
        )
        // Log without the amount — incomes stay private.
        log("${person.name} updated their monthly income")
        save()
    }

    fun canSeeIncome(person: com.splitmate.app.model.Person): Boolean =
        isAdmin || person.email?.equals(currentUserEmail, true) == true

    /**
     * What the signed-in person has SPENT this cycle: their share of every
     * joint expense they participate in, plus their own personal expenses.
     * Used for the "you've spent more than your income" warning.
     */
    fun mySpendThisCycleCents(): Long {
        val me = myPerson ?: return 0L
        val ids = visiblePeople.map { it.id }
        val idSet = ids.toSet()
        var spend = 0L
        for (e in state.currentCycle.expenses) {
            if (e.type == ExpenseType.JOINT) {
                val parts = e.participantIds.filter { it in idSet }.ifEmpty { ids }
                val sorted = parts.sorted()
                val index = sorted.indexOf(me.id)
                if (index >= 0) {
                    val base = e.amountCents / parts.size
                    val remainder = (e.amountCents % parts.size).toInt()
                    spend += base + if (index < remainder) 1L else 0L
                }
            } else if (e.personId == me.id) {
                spend += e.amountCents
            }
        }
        return spend
    }

    // ---------- Loans (Admin oversees the whole lifecycle) ----------

    /** Admin posts the request: "this person needs this amount". */
    fun createLoanRequest(borrowerId: String, requestedCents: Long, note: String) {
        if (!isAdmin) return
        if (requestedCents <= 0) return
        val borrower = state.people.firstOrNull { it.id == borrowerId } ?: return
        val loan = Loan(
            borrowerId = borrowerId,
            requestedCents = requestedCents,
            note = note.trim()
        )
        state = state.copy(loans = listOf(loan) + state.loans)
        log("Loan requested: ${borrower.name} needs ${requestedCents / 100.0}")
        save()
        com.splitmate.app.firebase.FirebaseHub.postEvent(
            "loan", "Loan request",
            "${borrower.name} needs ${requestedCents / 100.0} — open the Loans tab to contribute"
        )
    }

    /**
     * A person pledges toward a requested loan (any amount up to what's still
     * missing). Members pledge as themselves; Admin can pledge for anyone
     * (e.g. offline people). When pledges reach the target, the loan
     * auto-activates — Admin's request already counts as approval.
     */
    fun pledgeToLoan(loanId: String, lenderId: String, amountCents: Long) {
        val loan = state.loans.firstOrNull { it.id == loanId } ?: return
        if (loan.status != LoanStatus.REQUESTED) return
        if (amountCents <= 0) return
        if (lenderId == loan.borrowerId) return // can't lend to yourself
        val lender = state.people.firstOrNull { it.id == lenderId } ?: return
        if (!isAdmin) {
            val mine = lender.email?.equals(currentUserEmail, true) == true
            if (!mine) return
        }
        val remaining = loan.requestedCents - loan.pledgedCents
        val amount = amountCents.coerceAtMost(remaining)
        if (amount <= 0) return
        var updated = loan.copy(
            contributions = loan.contributions +
                LoanContribution(lenderId = lenderId, amountCents = amount),
            updatedAt = System.currentTimeMillis()
        )
        val fullyFunded = updated.pledgedCents >= updated.requestedCents
        if (fullyFunded) {
            updated = updated.copy(
                status = LoanStatus.ACTIVE,
                activatedAt = System.currentTimeMillis()
            )
        }
        state = state.copy(loans = state.loans.map { if (it.id == loanId) updated else it })
        log(
            "${lender.name} pledged ${amount / 100.0} to ${personName(loan.borrowerId)}'s loan" +
                if (fullyFunded) " — loan fully funded and now ACTIVE" else ""
        )
        save()
        if (fullyFunded) {
            com.splitmate.app.firebase.FirebaseHub.postEvent(
                "loan", "Loan active",
                "${personName(loan.borrowerId)}'s loan is fully funded (${updated.pledgedCents / 100.0})"
            )
        }
    }

    /**
     * Admin activates a partially-funded loan: whatever was gathered becomes
     * the loan amount, owed back to exactly the people who pledged.
     */
    fun activateLoan(loanId: String) {
        if (!isAdmin) return
        val loan = state.loans.firstOrNull { it.id == loanId } ?: return
        if (loan.status != LoanStatus.REQUESTED || loan.pledgedCents <= 0) return
        state = state.copy(
            loans = state.loans.map {
                if (it.id == loanId) it.copy(
                    status = LoanStatus.ACTIVE,
                    activatedAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                ) else it
            }
        )
        log(
            "Loan activated with gathered amount ${loan.pledgedCents / 100.0} " +
                "for ${personName(loan.borrowerId)}"
        )
        save()
        com.splitmate.app.firebase.FirebaseHub.postEvent(
            "loan", "Loan active",
            "${personName(loan.borrowerId)}'s loan activated: ${loan.pledgedCents / 100.0}"
        )
    }

    /** Borrower (or Admin) records repaying part of what's owed to one lender. */
    fun recordLoanRepayment(loanId: String, lenderId: String, amountCents: Long) {
        val loan = state.loans.firstOrNull { it.id == loanId } ?: return
        if (loan.status != LoanStatus.ACTIVE) return
        if (amountCents <= 0) return
        val borrower = state.people.firstOrNull { it.id == loan.borrowerId } ?: return
        if (!isAdmin) {
            val mine = borrower.email?.equals(currentUserEmail, true) == true
            if (!mine) return
        }
        val amount = amountCents.coerceAtMost(loan.outstandingFor(lenderId))
        if (amount <= 0) return
        state = state.copy(
            loans = state.loans.map {
                if (it.id == loanId) it.copy(
                    repayments = it.repayments +
                        LoanRepayment(lenderId = lenderId, amountCents = amount),
                    updatedAt = System.currentTimeMillis()
                ) else it
            }
        )
        log(
            "${borrower.name} repaid ${amount / 100.0} of their loan to ${personName(lenderId)}"
        )
        save()
    }

    /**
     * Admin closes the loan. Normally after full repayment; closing with an
     * outstanding balance writes off the remainder (it leaves the ledger).
     */
    fun closeLoan(loanId: String) {
        if (!isAdmin) return
        val loan = state.loans.firstOrNull { it.id == loanId } ?: return
        if (loan.status == LoanStatus.CLOSED) return
        state = state.copy(
            loans = state.loans.map {
                if (it.id == loanId) it.copy(
                    status = LoanStatus.CLOSED,
                    closedAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                ) else it
            }
        )
        log(
            "Loan of ${personName(loan.borrowerId)} closed" +
                if (loan.totalOutstanding > 0)
                    " (${loan.totalOutstanding / 100.0} written off)" else ""
        )
        save()
    }

    // ---------- Drive linkage & sync ----------

    /** Admin picks the group currency; it syncs to every phone. */
    fun setCurrency(code: String) {
        if (!isAdmin) return
        if (code == state.currencyCode) return
        state = state.copy(currencyCode = code, currencyUpdatedAt = System.currentTimeMillis())
        log("Changed currency to $code")
        save()
    }

    fun setDriveFileId(id: String?) {
        if (state.driveFileId != null && !isAdmin) return
        state = state.copy(driveFileId = id?.trim()?.ifBlank { null })
        log(if (id == null) "Disconnected shared database" else "Connected shared database")
        save()
    }

    fun mergeRemote(remoteJson: String): String {
        val remote = fromJson(JSONObject(remoteJson))
        state = Ledger.merge(state, remote)
        // Whoever connects with the file code gets auto-added to People. They
        // are NOT the Admin, so they come in as a pending Member the Admin must
        // rename and approve. We add them as a member too (so their role
        // resolves) but leave the Person unapproved until the Admin OKs it.
        val email = currentUserEmail?.lowercase()
        if (email != null &&
            state.people.none { it.email?.equals(email, true) == true } &&
            state.members.any { it.role == Role.ADMIN } // a real shared file exists
        ) {
            if (state.members.none { it.email.equals(email, true) }) {
                state = state.copy(members = state.members + Member(email, Role.USER))
            }
            state = state.copy(
                people = state.people + Person(
                    name = email.substringBefore("@"),
                    colorIndex = state.people.size,
                    email = email,
                    approved = false
                )
            )
            log("$email joined and is awaiting Admin approval")
        }
        save(triggerSync = false)
        return toJson(state).toString()
    }

    fun exportJson(): String = toJson(state).toString()

    // ---------- CSV export (opens in Excel) ----------

    fun exportCsv(context: Context): String {
        if (!isAdmin) return "Only the Admin can export."
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder()

        sb.appendLine("Currency,${state.currencyCode}")
        sb.appendLine()
        sb.appendLine("PEOPLE")
        sb.appendLine("Name,Email,Status,Approved")
        state.people.forEach { p ->
            sb.appendLine(
                "${esc(p.name)},${esc(p.email ?: "offline (added by Admin)")}," +
                    "${if (p.active) "Included" else "Excluded"},${p.approved}"
            )
        }

        sb.appendLine()
        sb.appendLine("EXPENSES")
        sb.appendLine("Cycle,Date,Paid by,Description,Type,Amount,Shared with,Added by,Items,Receipt link")
        val cycles = listOf("current" to state.currentCycle) +
            state.pastCycles.mapIndexed { i, c -> "closed-${i + 1}" to c }
        cycles.forEach { (label, cycle) ->
            cycle.expenses.sortedBy { it.timestamp }.forEach { e ->
                val shared = if (e.type == ExpenseType.JOINT) {
                    val parts = e.participantIds.ifEmpty { state.people.map { it.id } }
                    parts.joinToString("; ") { personName(it) }
                } else ""
                val items = e.items.joinToString("; ") { "${it.name}=${it.amountCents / 100.0}" }
                sb.appendLine(
                    "$label,${df.format(Date(e.timestamp))},${esc(personName(e.personId))}," +
                        "${esc(e.description)},${e.type.name},${e.amountCents / 100.0}," +
                        "${esc(shared)},${esc(e.addedByEmail ?: "")},${esc(items)},${esc(e.receiptUrl ?: "")}"
                )
            }
        }

        sb.appendLine()
        sb.appendLine("PAYMENTS")
        sb.appendLine("Cycle,Date,From,To,Amount")
        cycles.forEach { (label, cycle) ->
            cycle.payments.sortedBy { it.timestamp }.forEach { p ->
                sb.appendLine(
                    "$label,${df.format(Date(p.timestamp))},${esc(personName(p.fromId))}," +
                        "${esc(personName(p.toId))},${p.amountCents / 100.0}"
                )
            }
        }

        sb.appendLine()
        sb.appendLine("LOANS")
        sb.appendLine("Borrower,Requested,Status,Created,Activated,Closed,Lender,Contributed,Repaid,Outstanding")
        state.loans.forEach { l ->
            val created = df.format(Date(l.createdAt))
            val activated = l.activatedAt?.let { df.format(Date(it)) } ?: ""
            val closed = l.closedAt?.let { df.format(Date(it)) } ?: ""
            if (l.contributions.isEmpty()) {
                sb.appendLine(
                    "${esc(personName(l.borrowerId))},${l.requestedCents / 100.0}," +
                        "${l.status.name},$created,$activated,$closed,,,,"
                )
            } else {
                l.lenderIds.forEach { lid ->
                    sb.appendLine(
                        "${esc(personName(l.borrowerId))},${l.requestedCents / 100.0}," +
                            "${l.status.name},$created,$activated,$closed," +
                            "${esc(personName(lid))},${l.contributedBy(lid) / 100.0}," +
                            "${l.repaidTo(lid) / 100.0},${l.outstandingFor(lid) / 100.0}"
                    )
                }
            }
        }

        sb.appendLine()
        sb.appendLine("ACTIVITY LOG")
        sb.appendLine("Date,Who,Action")
        state.auditLog.sortedByDescending { it.timestamp }.forEach { a ->
            sb.appendLine("${df.format(Date(a.timestamp))},${esc(a.actorEmail)},${esc(a.action)}")
        }

        val fileName = "splitmate-export-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.csv"
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: error("Could not create file")
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(sb.toString().toByteArray(Charsets.UTF_8))
                }
                "Exported to Downloads/$fileName (opens in Excel)"
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                val out = File(dir, fileName)
                out.writeText(sb.toString())
                "Exported to ${out.absolutePath}"
            }
        }.getOrElse { "Export failed: ${it.message}" }
    }

    // ---------- Persistence ----------

    private fun save(triggerSync: Boolean = true) {
        val f = file ?: return
        runCatching { f.writeText(toJson(state).toString()) }
        if (triggerSync) {
            appContext?.let { com.splitmate.app.drive.SyncManager.requestSync(it) }
        }
    }

    private fun load() {
        val f = file ?: return
        if (!f.exists()) return
        runCatching { state = fromJson(JSONObject(f.readText())) }
    }

    // ---------- JSON ----------

    private fun toJson(s: AppState): JSONObject = JSONObject().apply {
        put("version", 3)
        put("people", JSONArray().apply {
            s.people.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("colorIndex", p.colorIndex)
                    p.email?.let { put("email", it) }
                    put("active", p.active)
                    put("approved", p.approved)
                    put("incomeCents", p.incomeCents)
                    put("updatedAt", p.updatedAt)
                })
            }
        })
        put("currentCycle", cycleToJson(s.currentCycle))
        put("pastCycles", JSONArray().apply { s.pastCycles.forEach { put(cycleToJson(it)) } })
        put("members", JSONArray().apply {
            s.members.forEach { m ->
                put(JSONObject().apply { put("email", m.email); put("role", m.role.name) })
            }
        })
        put("auditLog", JSONArray().apply {
            s.auditLog.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("timestamp", a.timestamp)
                    put("actorEmail", a.actorEmail)
                    put("action", a.action)
                })
            }
        })
        put("deletedExpenseIds", JSONArray().apply { s.deletedExpenseIds.forEach { put(it) } })
        put("disputes", JSONArray().apply {
            s.disputes.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("title", d.title)
                    put("openedByEmail", d.openedByEmail)
                    put("createdAt", d.createdAt)
                    put("updatedAt", d.updatedAt)
                    put("status", d.status.name)
                    put("messages", JSONArray().apply {
                        d.messages.forEach { m ->
                            put(JSONObject().apply {
                                put("id", m.id)
                                put("senderEmail", m.senderEmail)
                                put("text", m.text)
                                put("timestamp", m.timestamp)
                            })
                        }
                    })
                })
            }
        })
        put("currencyCode", s.currencyCode)
        put("currencyUpdatedAt", s.currencyUpdatedAt)
        put("recurringBills", JSONArray().apply {
            s.recurringBills.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("description", b.description)
                    put("amountCents", b.amountCents)
                    put("payerId", b.payerId)
                    put("category", b.category)
                    put("deleted", b.deleted)
                    put("updatedAt", b.updatedAt)
                })
            }
        })
        put("loans", JSONArray().apply {
            s.loans.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("borrowerId", l.borrowerId)
                    put("requestedCents", l.requestedCents)
                    put("note", l.note)
                    put("status", l.status.name)
                    put("createdAt", l.createdAt)
                    l.activatedAt?.let { put("activatedAt", it) }
                    l.closedAt?.let { put("closedAt", it) }
                    put("updatedAt", l.updatedAt)
                    put("contributions", JSONArray().apply {
                        l.contributions.forEach { c ->
                            put(JSONObject().apply {
                                put("id", c.id)
                                put("lenderId", c.lenderId)
                                put("amountCents", c.amountCents)
                                put("timestamp", c.timestamp)
                            })
                        }
                    })
                    put("repayments", JSONArray().apply {
                        l.repayments.forEach { r ->
                            put(JSONObject().apply {
                                put("id", r.id)
                                put("lenderId", r.lenderId)
                                put("amountCents", r.amountCents)
                                put("timestamp", r.timestamp)
                            })
                        }
                    })
                })
            }
        })
        s.driveMediaFolderId?.let { put("driveMediaFolderId", it) }
        s.driveFileId?.let { put("driveFileId", it) }
    }

    private fun cycleToJson(c: Cycle): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("startedAt", c.startedAt)
        c.closedAt?.let { put("closedAt", it) }
        put("expenses", JSONArray().apply {
            c.expenses.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("personId", e.personId)
                    put("amountCents", e.amountCents)
                    put("description", e.description)
                    put("type", e.type.name)
                    put("timestamp", e.timestamp)
                    put("updatedAt", e.updatedAt)
                    e.addedByEmail?.let { put("addedByEmail", it) }
                    e.receiptUrl?.let { put("receiptUrl", it) }
                    e.receiptDriveId?.let { put("receiptDriveId", it) }
                    put("category", e.category)
                    if (e.participantIds.isNotEmpty()) {
                        put("participantIds", JSONArray().apply {
                            e.participantIds.forEach { put(it) }
                        })
                    }
                    if (e.items.isNotEmpty()) {
                        put("items", JSONArray().apply {
                            e.items.forEach { item ->
                                put(JSONObject().apply {
                                    put("name", item.name)
                                    put("amountCents", item.amountCents)
                                })
                            }
                        })
                    }
                })
            }
        })
        put("payments", JSONArray().apply {
            c.payments.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("fromId", p.fromId)
                    put("toId", p.toId)
                    put("amountCents", p.amountCents)
                    put("timestamp", p.timestamp)
                    p.proofDriveId?.let { put("proofDriveId", it) }
                })
            }
        })
    }

    private fun fromJson(o: JSONObject): AppState {
        val people = mutableListOf<Person>()
        val pArr = o.optJSONArray("people") ?: JSONArray()
        for (i in 0 until pArr.length()) {
            val p = pArr.getJSONObject(i)
            people.add(
                Person(
                    id = p.getString("id"),
                    name = p.getString("name"),
                    colorIndex = p.optInt("colorIndex", i),
                    email = if (p.has("email")) p.getString("email") else null,
                    active = p.optBoolean("active", true),
                    approved = p.optBoolean("approved", true),
                    incomeCents = p.optLong("incomeCents", 0L),
                    updatedAt = p.optLong("updatedAt", 0L)
                )
            )
        }
        val members = mutableListOf<Member>()
        val mArr = o.optJSONArray("members") ?: JSONArray()
        for (i in 0 until mArr.length()) {
            val m = mArr.getJSONObject(i)
            members.add(
                Member(
                    email = m.getString("email"),
                    role = runCatching { Role.valueOf(m.getString("role")) }.getOrDefault(Role.USER)
                )
            )
        }
        val audit = mutableListOf<AuditEntry>()
        val aArr = o.optJSONArray("auditLog") ?: JSONArray()
        for (i in 0 until aArr.length()) {
            val a = aArr.getJSONObject(i)
            audit.add(
                AuditEntry(
                    id = a.getString("id"),
                    timestamp = a.optLong("timestamp", 0L),
                    actorEmail = a.optString("actorEmail", "?"),
                    action = a.optString("action", "")
                )
            )
        }
        val tombstones = mutableSetOf<String>()
        val tArr = o.optJSONArray("deletedExpenseIds") ?: JSONArray()
        for (i in 0 until tArr.length()) tombstones.add(tArr.getString(i))

        val disputes = mutableListOf<Dispute>()
        val dArr = o.optJSONArray("disputes") ?: JSONArray()
        for (i in 0 until dArr.length()) {
            val d = dArr.getJSONObject(i)
            val messages = mutableListOf<ChatMessage>()
            val msgArr = d.optJSONArray("messages") ?: JSONArray()
            for (k in 0 until msgArr.length()) {
                val m = msgArr.getJSONObject(k)
                messages.add(
                    ChatMessage(
                        id = m.getString("id"),
                        senderEmail = m.optString("senderEmail", "?"),
                        text = m.optString("text", ""),
                        timestamp = m.optLong("timestamp", 0L)
                    )
                )
            }
            disputes.add(
                Dispute(
                    id = d.getString("id"),
                    title = d.optString("title", ""),
                    openedByEmail = d.optString("openedByEmail", "?"),
                    createdAt = d.optLong("createdAt", 0L),
                    updatedAt = d.optLong("updatedAt", 0L),
                    status = runCatching { DisputeStatus.valueOf(d.getString("status")) }
                        .getOrDefault(DisputeStatus.PENDING),
                    messages = messages
                )
            )
        }

        val current = o.optJSONObject("currentCycle")?.let { cycleFromJson(it) } ?: Cycle()
        val past = mutableListOf<Cycle>()
        val cArr = o.optJSONArray("pastCycles") ?: JSONArray()
        for (i in 0 until cArr.length()) past.add(cycleFromJson(cArr.getJSONObject(i)))

        return AppState(
            people = people,
            currentCycle = current,
            pastCycles = past,
            members = members,
            auditLog = audit,
            deletedExpenseIds = tombstones,
            disputes = disputes,
            currencyCode = o.optString("currencyCode", "SAR"),
            currencyUpdatedAt = o.optLong("currencyUpdatedAt", 0L),
            recurringBills = run {
                val list = mutableListOf<RecurringBill>()
                val arr = o.optJSONArray("recurringBills") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    list.add(
                        RecurringBill(
                            id = b.getString("id"),
                            description = b.optString("description", ""),
                            amountCents = b.optLong("amountCents", 0L),
                            payerId = b.optString("payerId", ""),
                            category = b.optString("category", Categories.DEFAULT),
                            deleted = b.optBoolean("deleted", false),
                            updatedAt = b.optLong("updatedAt", 0L)
                        )
                    )
                }
                list
            },
            loans = run {
                val list = mutableListOf<Loan>()
                val arr = o.optJSONArray("loans") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val l = arr.getJSONObject(i)
                    val contributions = mutableListOf<LoanContribution>()
                    val cArr2 = l.optJSONArray("contributions") ?: JSONArray()
                    for (k in 0 until cArr2.length()) {
                        val c = cArr2.getJSONObject(k)
                        contributions.add(
                            LoanContribution(
                                id = c.getString("id"),
                                lenderId = c.optString("lenderId", ""),
                                amountCents = c.optLong("amountCents", 0L),
                                timestamp = c.optLong("timestamp", 0L)
                            )
                        )
                    }
                    val repayments = mutableListOf<LoanRepayment>()
                    val rArr = l.optJSONArray("repayments") ?: JSONArray()
                    for (k in 0 until rArr.length()) {
                        val r = rArr.getJSONObject(k)
                        repayments.add(
                            LoanRepayment(
                                id = r.getString("id"),
                                lenderId = r.optString("lenderId", ""),
                                amountCents = r.optLong("amountCents", 0L),
                                timestamp = r.optLong("timestamp", 0L)
                            )
                        )
                    }
                    list.add(
                        Loan(
                            id = l.getString("id"),
                            borrowerId = l.optString("borrowerId", ""),
                            requestedCents = l.optLong("requestedCents", 0L),
                            note = l.optString("note", ""),
                            status = runCatching { LoanStatus.valueOf(l.getString("status")) }
                                .getOrDefault(LoanStatus.REQUESTED),
                            createdAt = l.optLong("createdAt", 0L),
                            activatedAt = if (l.has("activatedAt")) l.getLong("activatedAt") else null,
                            closedAt = if (l.has("closedAt")) l.getLong("closedAt") else null,
                            contributions = contributions,
                            repayments = repayments,
                            updatedAt = l.optLong("updatedAt", 0L)
                        )
                    )
                }
                list
            },
            driveMediaFolderId = if (o.has("driveMediaFolderId")) o.getString("driveMediaFolderId") else null,
            driveFileId = if (o.has("driveFileId")) o.getString("driveFileId") else null
        )
    }

    private fun cycleFromJson(o: JSONObject): Cycle {
        val expenses = mutableListOf<Expense>()
        val eArr = o.optJSONArray("expenses") ?: JSONArray()
        for (i in 0 until eArr.length()) {
            val e = eArr.getJSONObject(i)
            val items = mutableListOf<ReceiptItem>()
            val iArr = e.optJSONArray("items")
            if (iArr != null) {
                for (k in 0 until iArr.length()) {
                    val it = iArr.getJSONObject(k)
                    items.add(
                        ReceiptItem(
                            name = it.optString("name", ""),
                            amountCents = it.optLong("amountCents", 0L)
                        )
                    )
                }
            }
            val participants = mutableListOf<String>()
            val partArr = e.optJSONArray("participantIds")
            if (partArr != null) {
                for (k in 0 until partArr.length()) participants.add(partArr.getString(k))
            }
            expenses.add(
                Expense(
                    id = e.getString("id"),
                    personId = e.getString("personId"),
                    amountCents = e.getLong("amountCents"),
                    description = e.optString("description", ""),
                    type = runCatching { ExpenseType.valueOf(e.getString("type")) }
                        .getOrDefault(ExpenseType.JOINT),
                    timestamp = e.optLong("timestamp", System.currentTimeMillis()),
                    addedByEmail = if (e.has("addedByEmail")) e.getString("addedByEmail") else null,
                    items = items,
                    receiptUrl = if (e.has("receiptUrl")) e.getString("receiptUrl") else null,
                    receiptDriveId = if (e.has("receiptDriveId")) e.getString("receiptDriveId") else null,
                    category = e.optString("category", Categories.DEFAULT),
                    participantIds = participants,
                    updatedAt = e.optLong("updatedAt", e.optLong("timestamp", 0L))
                )
            )
        }
        val payments = mutableListOf<Payment>()
        val pArr = o.optJSONArray("payments") ?: JSONArray()
        for (i in 0 until pArr.length()) {
            val p = pArr.getJSONObject(i)
            payments.add(
                Payment(
                    id = p.getString("id"),
                    fromId = p.getString("fromId"),
                    toId = p.getString("toId"),
                    amountCents = p.getLong("amountCents"),
                    timestamp = p.optLong("timestamp", System.currentTimeMillis()),
                    proofDriveId = if (p.has("proofDriveId")) p.getString("proofDriveId") else null
                )
            )
        }
        return Cycle(
            id = o.getString("id"),
            startedAt = o.optLong("startedAt", System.currentTimeMillis()),
            closedAt = if (o.has("closedAt")) o.getLong("closedAt") else null,
            expenses = expenses,
            payments = payments
        )
    }
}
