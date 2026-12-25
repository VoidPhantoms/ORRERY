package io.orrery.android.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import androidx.room.ForeignKey

@Entity(tableName = "books", indices = [Index(value = ["isbn"], unique = true)])
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isbn: String,
    val title: String,
    val author: String,
    val publisher: String = "",
    val category: String = "",
    val shelf: String = "",
    @ColumnInfo(name = "total_copies") val totalCopies: Int,
    @ColumnInfo(name = "cover_path") val coverPath: String = "",
    val archived: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: String = ""
)

@Entity(tableName = "members", indices = [
    Index(value = ["member_code"], unique = true),
    Index(value = ["class_name", "section"])
])
data class Member(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "member_code") val memberCode: String,
    @ColumnInfo(name = "full_name") val fullName: String,
    val email: String = "",
    val phone: String = "",
    @ColumnInfo(name = "student_details") val studentDetails: String = "",
    @ColumnInfo(name = "class_name", defaultValue = "''") val className: String = "",
    @ColumnInfo(name = "section", defaultValue = "''") val section: String = "",
    val active: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: String = ""
)

@Entity(
    tableName = "loans",
    indices = [
        Index(value = ["book_id", "member_id", "returned_on"]),
        Index(value = ["returned_on", "due_on"]),
        Index(value = ["member_id", "issued_on"])
    ],
    foreignKeys = [
        ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["book_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = Member::class, parentColumns = ["id"], childColumns = ["member_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "member_id") val memberId: Long,
    @ColumnInfo(name = "issued_on") val issuedOn: String,
    @ColumnInfo(name = "due_on") val dueOn: String,
    @ColumnInfo(name = "returned_on") val returnedOn: String? = null,
    @ColumnInfo(name = "fine_paise") val finePaise: Long = 0,
    val renewals: Int = 0,
    @ColumnInfo(name = "student_name_snapshot", defaultValue = "''") val studentNameSnapshot: String = "",
    @ColumnInfo(name = "class_snapshot", defaultValue = "''") val classSnapshot: String = "",
    @ColumnInfo(name = "section_snapshot", defaultValue = "''") val sectionSnapshot: String = ""
)

@Entity(
    tableName = "fine_payments",
    indices = [Index(value = ["loan_id"])],
    foreignKeys = [ForeignKey(entity = Loan::class, parentColumns = ["id"], childColumns = ["loan_id"], onDelete = ForeignKey.RESTRICT)]
)
data class FinePayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "loan_id") val loanId: Long,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "paid_on") val paidOn: String,
    val note: String = ""
)

@Entity(tableName = "settings", primaryKeys = ["setting_key"])
data class Setting(
    @ColumnInfo(name = "setting_key") val settingKey: String,
    @ColumnInfo(name = "setting_value") val settingValue: String
)

@Entity(tableName = "audit_log")
data class AuditEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "happened_at") val happenedAt: String,
    val action: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: Long?,
    val details: String = ""
)
