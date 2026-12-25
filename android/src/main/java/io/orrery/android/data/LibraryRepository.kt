package io.orrery.android.data

import io.orrery.android.data.entity.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import androidx.room.withTransaction
import java.time.LocalDate

class LibraryRepository(private val database: OrreryDatabase) {
    private val dao = database.dao()
    fun books(query: String = "", category: String = "", includeArchived: Boolean = false) =
        dao.books(query, category, if (includeArchived) 1 else 0)
    fun members(query: String = "", includeInactive: Boolean = false) =
        dao.members(query, if (includeInactive) 1 else 0)
    fun loans(filter: String = "All", query: String = "") =
        dao.loans(filter, query, LocalDate.now().toString())
    fun memberLoans(id: Long) = dao.memberLoans(id, LocalDate.now().toString())
    fun categories() = dao.categories()

    suspend fun saveBook(book: Book) {
        require(LibraryValidation.isValidIsbn(book.isbn)) { "Enter a valid ISBN-10 or ISBN-13" }
        require(book.title.trim().isNotEmpty() && book.author.trim().isNotEmpty()) { "Title and author are required" }
        require(book.totalCopies in 1..100000) { "Copy count must be between 1 and 100,000" }
        val isbn = LibraryValidation.normalizedIsbn(book.isbn)
        if (dao.isbnCount(isbn, book.id) > 0) throw IllegalArgumentException("A book with this ISBN already exists")
        val clean = book.copy(isbn = isbn, title = book.title.trim(), author = book.author.trim())
        database.withTransaction {
            if (book.id == 0L) {
                val id = dao.insertBook(clean)
                audit("created", "book", id, clean.title)
            } else {
                val current = dao.book(book.id) ?: throw IllegalArgumentException("The selected book no longer exists")
                val borrowed = dao.activeLoanCountForBook(book.id)
                require(clean.totalCopies >= borrowed) { "Copy count cannot be lower than the number currently on loan" }
                check(dao.updateBook(clean.copy(createdAt = current.createdAt)) == 1) { "The selected book no longer exists" }
                audit("updated", "book", book.id, clean.title)
            }
        }
    }
    suspend fun archiveBook(id: Long, archived: Boolean) = database.withTransaction {
        check(dao.setArchived(id, archived) == 1) { "The selected book no longer exists" }
        audit(if (archived) "archived" else "restored", "book", id, "")
    }
    suspend fun deleteBook(id: Long) {
        database.withTransaction {
            if (dao.loanCountForBook(id) > 0) throw IllegalStateException("Books with circulation history must be archived")
            check(dao.deleteBook(id) == 1) { "The selected book no longer exists" }
            audit("deleted", "book", id, "")
        }
    }

    suspend fun saveMember(member: Member) {
        val code = member.memberCode.trim().uppercase()
        require(code.matches(Regex("[A-Z0-9][A-Z0-9._-]{1,39}"))) { "Member ID must be 2–40 letters, numbers, dots, underscores, or hyphens" }
        val fullName = LibraryValidation.requiredText(member.fullName, "Student name", 120)
        val className = LibraryValidation.requiredStudentPlacement(member.className, "Class")
        val section = LibraryValidation.requiredStudentPlacement(member.section, "Section")
        val email = LibraryValidation.optionalText(member.email, "Email", 254)
        val phone = LibraryValidation.optionalText(member.phone, "Phone", 40)
        val details = LibraryValidation.optionalText(member.studentDetails, "Other student details", 500)
        require(email.isBlank() || Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email)) { "Enter a valid email address" }
        if (dao.memberCodeCount(code, member.id) > 0) throw IllegalArgumentException("This student ID already exists")
        val clean = member.copy(
            memberCode = code, fullName = fullName, email = email, phone = phone,
            studentDetails = details, className = className, section = section
        )
        database.withTransaction {
            if (member.id == 0L) {
                val id = dao.insertMember(clean)
                audit("created", "member", id, clean.fullName)
            } else {
                val current = dao.member(member.id)
                    ?: throw IllegalArgumentException("The selected student no longer exists")
                check(dao.updateMember(clean.copy(
                    createdAt = current.createdAt,
                    updatedAt = current.updatedAt
                )) == 1) { "The selected student no longer exists" }
                audit("updated", "student", member.id, clean.fullName)
            }
        }
    }
    suspend fun setMemberActive(id: Long, active: Boolean) {
        database.withTransaction {
            if (!active && dao.activeLoanCountForMember(id) > 0) {
                throw IllegalStateException("Return the student's active loans before archiving")
            }
            check(dao.setMemberActive(id, active) == 1) { "The selected student no longer exists" }
            audit(if (active) "activated" else "archived", "member", id, "")
        }
    }
    suspend fun deleteMember(id: Long) {
        database.withTransaction {
            if (dao.loanCountForMember(id) > 0) throw IllegalStateException("Members with circulation history must be archived")
            check(dao.deleteMember(id) == 1) { "The selected member no longer exists" }
            audit("deleted", "member", id, "")
        }
    }

    suspend fun issue(bookId: Long, memberId: Long): LoanRow {
        val id = database.withTransaction {
            val member = dao.member(memberId) ?: throw IllegalArgumentException("The selected member no longer exists")
            val book = dao.book(bookId) ?: throw IllegalArgumentException("The selected book no longer exists")
            require(member.active) { "Inactive students cannot borrow books" }
            require(member.className.isNotBlank() && member.section.isNotBlank()) {
                "Add the student's class and section before issuing a book"
            }
            require(!book.archived) { "Archived books cannot be issued" }
            require(dao.activeLoanCountForBook(bookId) < book.totalCopies) { "No copies of this title are available" }
            require(dao.duplicateLoan(bookId, memberId) == 0) { "This member already has an active loan for this title" }
            val today = LocalDate.now()
            val loanDays = dao.setting("loan_days")?.toIntOrNull() ?: 14
            val loan = Loan(
                bookId = bookId,
                memberId = memberId,
                issuedOn = today.toString(),
                dueOn = today.plusDays(loanDays.toLong()).toString(),
                studentNameSnapshot = member.fullName,
                classSnapshot = member.className,
                sectionSnapshot = member.section
            )
            val loanId = dao.insertLoan(loan)
            dao.insertAudit(AuditEntry(
                happenedAt = today.toString(), action = "issued", entityType = "loan", entityId = loanId,
                details = "student ${member.fullName} · ${member.className} · section ${member.section} · due ${loan.dueOn}"
            ))
            loanId
        }
        return loanRow(id)
    }

    suspend fun returnLoan(id: Long): LoanRow {
        database.withTransaction {
            val loan = dao.loan(id) ?: throw IllegalArgumentException("The selected loan no longer exists")
            check(loan.returnedOn == null) { "This loan has already been returned" }
            val today = LocalDate.now()
            val daily = dao.setting("fine_per_day_paise")?.toLongOrNull() ?: 500
            val fine = LibraryValidation.finePaise(LocalDate.parse(loan.dueOn), today, daily)
            check(dao.updateLoan(loan.copy(returnedOn = today.toString(), finePaise = fine)) == 1) {
                "This loan was already returned"
            }
            dao.insertAudit(AuditEntry(happenedAt = today.toString(), action = "returned", entityType = "loan", entityId = id))
        }
        return loanRow(id)
    }
    suspend fun renewLoan(id: Long): LoanRow {
        database.withTransaction {
            val loan = dao.loan(id) ?: throw IllegalArgumentException("The selected loan no longer exists")
            check(loan.returnedOn == null) { "Returned loans cannot be renewed" }
            val today = LocalDate.now()
            check(!LocalDate.parse(loan.dueOn).isBefore(today)) { "Overdue loans cannot be renewed" }
            val limit = dao.setting("max_renewals")?.toIntOrNull() ?: 1
            val days = dao.setting("loan_days")?.toIntOrNull() ?: 14
            check(loan.renewals < limit) { "This loan has reached its renewal limit" }
            check(dao.updateLoan(loan.copy(dueOn = LocalDate.parse(loan.dueOn).plusDays(days.toLong()).toString(), renewals = loan.renewals + 1)) == 1) {
                "This loan is no longer active"
            }
            dao.insertAudit(AuditEntry(happenedAt = today.toString(), action = "renewed", entityType = "loan", entityId = id))
        }
        return loanRow(id)
    }
    suspend fun payFine(id: Long, amountPaise: Long, note: String) {
        database.withTransaction {
            val loan = dao.loan(id) ?: throw IllegalArgumentException("The selected loan no longer exists")
            check(loan.returnedOn != null) { "Only returned loans can have fine payments" }
            val paid = dao.paidFine(id)
            require(amountPaise > 0 && amountPaise <= loan.finePaise - paid) {
                "Payment must be greater than zero and not exceed the outstanding fine"
            }
            val today = LocalDate.now()
            dao.insertFinePayment(FinePayment(loanId = id, amountPaise = amountPaise, paidOn = today.toString(), note = note))
            dao.insertAudit(AuditEntry(happenedAt = today.toString(), action = "fine-paid", entityType = "loan", entityId = id, details = amountPaise.toString()))
        }
    }
    suspend fun saveSettings(loanDays: Int, dailyFinePaise: Long, renewals: Int, theme: String, accent: String) {
        require(loanDays in 1..365) { "Loan period must be between 1 and 365 days" }
        require(dailyFinePaise in 0..1_000_000) { "Fine rate must be between ₹0 and ₹10,000 per day" }
        require(renewals in 0..10) { "Renewal limit must be between 0 and 10" }
        require(theme in setOf("dark", "light", "system")) { "Choose a supported appearance" }
        require(LibraryValidation.isSupportedAccent(accent)) { "Choose a supported accent colour" }
        database.withTransaction {
            dao.insertSetting(Setting("loan_days", loanDays.toString()))
            dao.insertSetting(Setting("fine_per_day_paise", dailyFinePaise.toString()))
            dao.insertSetting(Setting("max_renewals", renewals.toString()))
            dao.insertSetting(Setting("theme", theme))
            dao.insertSetting(Setting("accent", accent))
            audit("settings-updated", "system", null, "appearance $theme / $accent")
        }
    }

    suspend fun saveNotificationsEnabled(enabled: Boolean) {
        database.withTransaction {
            dao.insertSetting(Setting("notifications_enabled", enabled.toString()))
            audit("reminders-updated", "system", null, if (enabled) "enabled" else "disabled")
        }
    }
    suspend fun settings(): Map<String, String> = dao.settings().associate { it.settingKey to it.settingValue }

    suspend fun dashboard(today: LocalDate = LocalDate.now()) = Dashboard(
        titleCount = dao.titleCount(),
        availableCopies = dao.availableCopies(),
        totalCopies = dao.totalCopies(),
        activeBorrowers = dao.activeBorrowers(),
        overdueLoans = dao.overdueCount(today.toString()),
        dueSoonLoans = dao.dueSoonCount(today.toString(), today.plusDays(3).toString()),
        outstandingFinePaise = dao.outstandingFinePaise(today.toString())
    )

    private suspend fun loanRow(id: Long): LoanRow {
        val loans = dao.memberLoans(dao.loan(id)?.memberId ?: 0, LocalDate.now().toString()).first()
        return loans.first { it.id == id }
    }
    private suspend fun audit(action: String, type: String, id: Long?, details: String) =
        dao.insertAudit(AuditEntry(happenedAt = LocalDate.now().toString(), action = action, entityType = type, entityId = id.takeIf { it != 0L }, details = details))

}

data class Dashboard(
    val titleCount: Int,
    val availableCopies: Int,
    val totalCopies: Int,
    val activeBorrowers: Int,
    val overdueLoans: Int,
    val dueSoonLoans: Int,
    val outstandingFinePaise: Long
)
