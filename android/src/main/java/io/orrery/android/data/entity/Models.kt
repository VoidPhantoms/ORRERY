package io.orrery.android.data.entity

data class BookRow(
    val id: Long,
    val isbn: String,
    val title: String,
    val author: String,
    val publisher: String,
    val category: String,
    val shelf: String,
    val totalCopies: Int,
    val coverPath: String,
    val archived: Boolean,
    val availableCopies: Int
)

data class MemberRow(
    val id: Long,
    val memberCode: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val studentDetails: String,
    val className: String,
    val section: String,
    val active: Boolean,
    val activeLoans: Int
)

data class LoanRow(
    val id: Long,
    val bookId: Long,
    val memberId: Long,
    val bookTitle: String,
    val memberName: String,
    val memberCode: String,
    val className: String,
    val section: String,
    val issuedOn: String,
    val dueOn: String,
    val returnedOn: String?,
    val finePaise: Long,
    val outstandingFinePaise: Long,
    val renewals: Int
)
