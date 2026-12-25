package io.orrery.android.data

import android.content.Context
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

@Serializable data class BackupEnvelope(
    val format: String = "orrery-library-backup",
    val version: Int = 1,
    val books: List<BackupBook>,
    val members: List<BackupMember>,
    val loans: List<BackupLoan>,
    val finePayments: List<BackupFinePayment> = emptyList(),
    val settings: Map<String, String>
)
@Serializable data class BackupBook(val isbn:String,val title:String,val author:String,val publisher:String,val category:String,val shelf:String,val totalCopies:Int,val coverPath:String,val archived:Boolean)
@Serializable data class BackupMember(
    val memberCode:String,val fullName:String,val email:String,val phone:String,val studentDetails:String,
    val active:Boolean,val className:String = "",val section:String = ""
)
@Serializable data class BackupLoan(
    val bookIsbn:String,val memberCode:String,val issuedOn:String,val dueOn:String,val returnedOn:String?,
    val finePaise:Long,val renewals:Int,val studentNameSnapshot:String = "",
    val classSnapshot:String = "",val sectionSnapshot:String = ""
)
@Serializable data class BackupFinePayment(val bookIsbn:String,val memberCode:String,val issuedOn:String,val amountPaise:Long,val paidOn:String,val note:String)

class BackupManager(private val context: Context, private val database: OrreryDatabase) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }

    fun createBackup(file: File) {
        val db = database.openHelper.readableDatabase
        val books = mutableListOf<BackupBook>()
        db.query("SELECT isbn,title,author,publisher,category,shelf,total_copies,cover_path,archived FROM books").use { c ->
            while (c.moveToNext()) books += BackupBook(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getInt(6),c.getString(7),c.getInt(8)!=0)
        }
        val members = mutableListOf<BackupMember>()
        db.query("SELECT member_code,full_name,email,phone,student_details,active,class_name,section FROM members").use { c ->
            while (c.moveToNext()) members += BackupMember(
                c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),
                c.getInt(5)!=0,c.getString(6),c.getString(7)
            )
        }
        val loans = mutableListOf<BackupLoan>()
        db.query("""SELECT b.isbn,m.member_code,l.issued_on,l.due_on,l.returned_on,l.fine_paise,l.renewals,
                l.student_name_snapshot,l.class_snapshot,l.section_snapshot
            FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id""").use { c ->
            while (c.moveToNext()) loans += BackupLoan(
                c.getString(0),c.getString(1),c.getString(2),c.getString(3),
                if (c.isNull(4)) null else c.getString(4),c.getLong(5),c.getInt(6),
                c.getString(7),c.getString(8),c.getString(9)
            )
        }
        val payments = mutableListOf<BackupFinePayment>()
        db.query("""SELECT b.isbn,m.member_code,l.issued_on,p.amount_paise,p.paid_on,p.note
            FROM fine_payments p JOIN loans l ON l.id=p.loan_id
            JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id""").use { c ->
            while (c.moveToNext()) payments += BackupFinePayment(
                c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4), c.getString(5)
            )
        }
        val settings = mutableMapOf<String,String>()
        db.query("SELECT setting_key,setting_value FROM settings").use { c ->
            while (c.moveToNext()) settings[c.getString(0)] = c.getString(1)
        }
        file.writeText(json.encodeToString(BackupEnvelope(books=books,members=members,loans=loans,finePayments=payments,settings=settings)))
    }

    suspend fun restore(uri: Uri) {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "Backup file exceeds the 50 MB limit" }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        } ?: throw IllegalArgumentException("Unable to read the selected backup")
        val envelope = try { json.decodeFromString<BackupEnvelope>(text) } catch (e: Exception) { throw IllegalArgumentException("The selected file is not a valid ORRERY backup") }
        require(envelope.format == "orrery-library-backup" && envelope.version == 1) { "Unsupported ORRERY backup format" }
        validate(envelope)

        val db = database.openHelper.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM fine_payments")
            db.execSQL("DELETE FROM loans")
            db.execSQL("DELETE FROM members")
            db.execSQL("DELETE FROM books")
            db.execSQL("DELETE FROM settings")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('loan_days','14')")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('fine_per_day_paise','500')")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('max_renewals','1')")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('theme','dark')")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('accent','teal')")
            db.execSQL("INSERT INTO settings(setting_key,setting_value) VALUES ('notifications_enabled','false')")
            for (book in envelope.books) {
                db.execSQL("INSERT OR REPLACE INTO books(isbn,title,author,publisher,category,shelf,total_copies,cover_path,archived) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf(LibraryValidation.normalizedIsbn(book.isbn),book.title,book.author,book.publisher,book.category,book.shelf,book.totalCopies,book.coverPath,if(book.archived)1 else 0))
            }
            for (member in envelope.members) {
                db.execSQL("""INSERT OR REPLACE INTO members(
                    member_code,full_name,email,phone,student_details,active,class_name,section
                ) VALUES (?,?,?,?,?,?,?,?)""",
                    arrayOf(member.memberCode.trim().uppercase(),member.fullName,member.email,member.phone,
                        member.studentDetails,if(member.active)1 else 0,member.className,member.section))
            }
            val studentsByCode = envelope.members.associateBy { it.memberCode.trim().uppercase() }
            for (loan in envelope.loans) {
                val student = studentsByCode.getValue(loan.memberCode.trim().uppercase())
                val snapshotName = loan.studentNameSnapshot.ifBlank { student.fullName }
                val snapshotClass = loan.classSnapshot.ifBlank { student.className }
                val snapshotSection = loan.sectionSnapshot.ifBlank { student.section }
                db.execSQL("""INSERT INTO loans(
                    book_id,member_id,issued_on,due_on,returned_on,fine_paise,renewals,
                    student_name_snapshot,class_snapshot,section_snapshot
                )
                    SELECT b.id,m.id,?,?,?,?,?,?,?,? FROM books b JOIN members m ON m.member_code=? WHERE b.isbn=?""",
                    arrayOf(loan.issuedOn,loan.dueOn,loan.returnedOn,loan.finePaise,loan.renewals,
                        snapshotName,snapshotClass,snapshotSection,loan.memberCode.trim().uppercase(),
                        LibraryValidation.normalizedIsbn(loan.bookIsbn)))
            }
            for (payment in envelope.finePayments) {
                db.execSQL("""INSERT INTO fine_payments(loan_id,amount_paise,paid_on,note)
                    SELECT l.id,?,?,? FROM loans l
                    JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
                    WHERE b.isbn=? AND m.member_code=? AND l.issued_on=? AND l.returned_on IS NOT NULL""",
                    arrayOf(payment.amountPaise,payment.paidOn,payment.note,LibraryValidation.normalizedIsbn(payment.bookIsbn),payment.memberCode.trim().uppercase(),payment.issuedOn))
            }
            for ((key,value) in envelope.settings) db.execSQL("INSERT OR REPLACE INTO settings(setting_key,setting_value) VALUES (?,?)", arrayOf(key,value))
            db.execSQL(
                "INSERT INTO audit_log(happened_at,action,entity_type,entity_id,details) VALUES (?,?,?,?,?)",
                arrayOf(LocalDate.now().toString(), "backup-restored", "system", null, "JSON backup imported")
            )
            db.execSQL(
                "INSERT INTO audit_log(happened_at,action,entity_type,entity_id,details) VALUES (?,?,?,?,?)",
                arrayOf(LocalDate.now().toString(), "backup-restored", "system", null, "Library data restored from an ORRERY JSON backup")
            )
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun validate(envelope: BackupEnvelope) {
        require(envelope.books.size <= 100_000 && envelope.members.size <= 100_000 &&
            envelope.loans.size <= 1_000_000 && envelope.finePayments.size <= 1_000_000) {
            "The backup exceeds supported record limits"
        }
        val books = envelope.books.associateBy { LibraryValidation.normalizedIsbn(it.isbn) }
        require(books.size == envelope.books.size) { "The backup contains duplicate ISBNs" }
        envelope.books.forEach { book ->
            require(LibraryValidation.isValidIsbn(book.isbn) && book.title.isNotBlank() && book.author.isNotBlank() && book.totalCopies in 1..100_000) {
                "The backup contains an invalid book"
            }
        }
        val members = envelope.members.associateBy { it.memberCode.trim().uppercase() }
        require(members.size == envelope.members.size) { "The backup contains duplicate member IDs" }
        envelope.members.forEach { member ->
            require(member.memberCode.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{1,39}")) &&
                member.fullName.isNotBlank() && member.fullName.length <= 120 &&
                member.email.length <= 254 && member.phone.length <= 40 && member.studentDetails.length <= 500) {
                "The backup contains an invalid student"
            }
            require(member.className.length <= 40 && member.section.length <= 40 &&
                (member.className.isBlank() == member.section.isBlank())) {
                "The backup contains an incomplete class or section"
            }
            require(member.email.isBlank() || Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(member.email)) {
                "The backup contains an invalid student email"
            }
        }
        val activePairs = mutableSetOf<Pair<String, String>>()
        val activeCounts = mutableMapOf<String, Int>()
        val loans = envelope.loans.associateBy {
            Triple(LibraryValidation.normalizedIsbn(it.bookIsbn), it.memberCode.trim().uppercase(), it.issuedOn)
        }
        require(loans.size == envelope.loans.size) { "The backup contains indistinguishable loans" }
        envelope.loans.forEach { loan ->
            val isbn = LibraryValidation.normalizedIsbn(loan.bookIsbn)
            val code = loan.memberCode.trim().uppercase()
            require(isbn in books && code in members) { "The backup contains a loan with a missing book or member" }
            val issued = LocalDate.parse(loan.issuedOn)
            val due = LocalDate.parse(loan.dueOn)
            require(!due.isBefore(issued) && loan.finePaise >= 0 && loan.renewals >= 0) { "The backup contains an invalid loan" }
            loan.returnedOn?.let { require(!LocalDate.parse(it).isBefore(issued)) { "The backup contains an invalid return date" } }
            if (loan.returnedOn == null) {
                require(activePairs.add(isbn to code)) { "The backup contains a duplicate active loan" }
                activeCounts[isbn] = (activeCounts[isbn] ?: 0) + 1
            }
        }
        activeCounts.forEach { (isbn, count) ->
            require(count <= books.getValue(isbn).totalCopies) { "The backup has more active loans than available copies" }
        }
        val paidByLoan = mutableMapOf<Triple<String, String, String>, Long>()
        envelope.finePayments.forEach { payment ->
            val key = Triple(LibraryValidation.normalizedIsbn(payment.bookIsbn), payment.memberCode.trim().uppercase(), payment.issuedOn)
            val loan = loans[key] ?: throw IllegalArgumentException("The backup contains a payment for a missing loan")
            require(loan.returnedOn != null && payment.amountPaise > 0) { "The backup contains an invalid fine payment" }
            val paid = Math.addExact(paidByLoan[key] ?: 0L, payment.amountPaise)
            require(paid <= loan.finePaise) { "The backup fine payments exceed a loan fine" }
            paidByLoan[key] = paid
        }
        require(envelope.settings.keys.all {
            it in setOf("loan_days", "fine_per_day_paise", "max_renewals", "theme", "accent", "notifications_enabled")
        }) {
            "The backup contains unsupported settings"
        }
        envelope.settings["loan_days"]?.let {
            require((it.toIntOrNull() ?: throw IllegalArgumentException("Invalid loan period in backup")) in 1..365) {
                "Invalid loan period in backup"
            }
        }
        envelope.settings["fine_per_day_paise"]?.let {
            require((it.toLongOrNull() ?: throw IllegalArgumentException("Invalid fine rate in backup")) in 0L..1_000_000L) {
                "Invalid fine rate in backup"
            }
        }
        envelope.settings["max_renewals"]?.let {
            require((it.toIntOrNull() ?: throw IllegalArgumentException("Invalid renewal limit in backup")) in 0..10) {
                "Invalid renewal limit in backup"
            }
        }
        envelope.settings["theme"]?.let { require(it in setOf("dark", "light", "system")) { "Invalid theme in backup" } }
        envelope.settings["accent"]?.let { require(it in setOf("teal", "cyan", "amber", "rose")) { "Invalid accent in backup" } }
        envelope.settings["notifications_enabled"]?.let {
            require(it == "true" || it == "false") { "Invalid notification setting in backup" }
        }
    }

    companion object {
        const val MAX_BACKUP_BYTES = 50 * 1024 * 1024
    }
}
