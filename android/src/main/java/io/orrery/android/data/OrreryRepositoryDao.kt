package io.orrery.android.data

import androidx.room.*
import io.orrery.android.data.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface OrreryRepositoryDao {
    @Query("""SELECT b.id,b.isbn,b.title,b.author,b.publisher,b.category,b.shelf,b.total_copies AS totalCopies,
        b.cover_path AS coverPath,b.archived,(b.total_copies-(SELECT COUNT(*) FROM loans l WHERE l.book_id=b.id AND l.returned_on IS NULL)) AS availableCopies
        FROM books b WHERE (:includeArchived=1 OR b.archived=0)
        AND (:query='' OR b.title LIKE '%'||:query||'%' OR b.author LIKE '%'||:query||'%' OR b.isbn LIKE '%'||:query||'%' OR b.category LIKE '%'||:query||'%')
        AND (:category='' OR b.category=:category) ORDER BY b.title COLLATE NOCASE""")
    fun books(query: String, category: String, includeArchived: Int): Flow<List<BookRow>>
    @Query("SELECT * FROM books WHERE id=:id") suspend fun book(id: Long): Book?
    @Query("SELECT COUNT(*) FROM books WHERE isbn=:isbn AND id!=:excludeId") suspend fun isbnCount(isbn: String, excludeId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertBook(book: Book): Long
    @Update suspend fun updateBook(book: Book): Int
    @Query("UPDATE books SET archived=:archived,updated_at=CURRENT_TIMESTAMP WHERE id=:id") suspend fun setArchived(id: Long, archived: Boolean): Int
    @Query("DELETE FROM books WHERE id=:id") suspend fun deleteBook(id: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE book_id=:bookId") suspend fun loanCountForBook(bookId: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE book_id=:bookId AND returned_on IS NULL") suspend fun activeLoanCountForBook(bookId: Long): Int

    @Query("""SELECT m.id,m.member_code AS memberCode,m.full_name AS fullName,m.email,m.phone,
        m.student_details AS studentDetails,m.class_name AS className,m.section,m.active,
        (SELECT COUNT(*) FROM loans l WHERE l.member_id=m.id AND l.returned_on IS NULL) AS activeLoans
        FROM members m WHERE (:includeInactive=1 OR m.active=1)
        AND (:query='' OR m.member_code LIKE '%'||:query||'%' OR m.full_name LIKE '%'||:query||'%'
            OR m.email LIKE '%'||:query||'%' OR m.class_name LIKE '%'||:query||'%' OR m.section LIKE '%'||:query||'%')
        ORDER BY m.full_name COLLATE NOCASE""")
    fun members(query: String, includeInactive: Int): Flow<List<MemberRow>>
    @Query("SELECT * FROM members WHERE id=:id") suspend fun member(id: Long): Member?
    @Query("SELECT COUNT(*) FROM members WHERE member_code=:code AND id!=:excludeId") suspend fun memberCodeCount(code: String, excludeId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMember(member: Member): Long
    @Update suspend fun updateMember(member: Member): Int
    @Query("UPDATE members SET active=:active,updated_at=CURRENT_TIMESTAMP WHERE id=:id") suspend fun setMemberActive(id: Long, active: Boolean): Int
    @Query("DELETE FROM members WHERE id=:id") suspend fun deleteMember(id: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE member_id=:memberId") suspend fun loanCountForMember(memberId: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE member_id=:memberId AND returned_on IS NULL") suspend fun activeLoanCountForMember(memberId: Long): Int

    @Query("""SELECT l.id,l.book_id AS bookId,l.member_id AS memberId,b.title AS bookTitle,
        l.student_name_snapshot AS memberName,m.member_code AS memberCode,l.class_snapshot AS className,l.section_snapshot AS section,
        l.issued_on AS issuedOn,l.due_on AS dueOn,l.returned_on AS returnedOn,
        CASE WHEN l.returned_on IS NULL AND l.due_on<:today
             THEN CAST(julianday(:today)-julianday(l.due_on) AS INTEGER) *
                  COALESCE((SELECT CAST(setting_value AS INTEGER) FROM settings WHERE setting_key='fine_per_day_paise'),500)
             ELSE l.fine_paise END AS finePaise,
        (CASE WHEN l.returned_on IS NULL AND l.due_on<:today
             THEN CAST(julianday(:today)-julianday(l.due_on) AS INTEGER) *
                  COALESCE((SELECT CAST(setting_value AS INTEGER) FROM settings WHERE setting_key='fine_per_day_paise'),500)
             ELSE l.fine_paise END)
             - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p WHERE p.loan_id=l.id),0) AS outstandingFinePaise,
        l.renewals
        FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
        WHERE (:filter='All' OR (:filter='Active' AND l.returned_on IS NULL) OR (:filter='Overdue' AND l.returned_on IS NULL AND l.due_on<:today) OR (:filter='Returned' AND l.returned_on IS NOT NULL))
        AND (:query='' OR b.title LIKE '%'||:query||'%' OR l.student_name_snapshot LIKE '%'||:query||'%'
            OR m.member_code LIKE '%'||:query||'%' OR l.class_snapshot LIKE '%'||:query||'%' OR l.section_snapshot LIKE '%'||:query||'%')
        ORDER BY l.issued_on DESC,l.id DESC""")
    fun loans(filter: String, query: String, today: String): Flow<List<LoanRow>>
    @Query("""SELECT l.id,l.book_id AS bookId,l.member_id AS memberId,b.title AS bookTitle,
        l.student_name_snapshot AS memberName,m.member_code AS memberCode,l.class_snapshot AS className,l.section_snapshot AS section,
        l.issued_on AS issuedOn,l.due_on AS dueOn,l.returned_on AS returnedOn,
        CASE WHEN l.returned_on IS NULL AND l.due_on<:today
             THEN CAST(julianday(:today)-julianday(l.due_on) AS INTEGER) *
                  COALESCE((SELECT CAST(setting_value AS INTEGER) FROM settings WHERE setting_key='fine_per_day_paise'),500)
             ELSE l.fine_paise END AS finePaise,
        (CASE WHEN l.returned_on IS NULL AND l.due_on<:today
             THEN CAST(julianday(:today)-julianday(l.due_on) AS INTEGER) *
                  COALESCE((SELECT CAST(setting_value AS INTEGER) FROM settings WHERE setting_key='fine_per_day_paise'),500)
             ELSE l.fine_paise END)
             - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p WHERE p.loan_id=l.id),0) AS outstandingFinePaise,
        l.renewals
        FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
        WHERE l.member_id=:memberId ORDER BY l.issued_on DESC,l.id DESC""")
    fun memberLoans(memberId: Long, today: String): Flow<List<LoanRow>>
    @Query("SELECT * FROM loans WHERE id=:id") suspend fun loan(id: Long): Loan?
    @Query("SELECT COUNT(*) FROM loans WHERE book_id=:bookId AND member_id=:memberId AND returned_on IS NULL") suspend fun duplicateLoan(bookId: Long, memberId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertLoan(loan: Loan): Long
    @Update suspend fun updateLoan(loan: Loan): Int

    @Query("SELECT COUNT(*) FROM books WHERE archived=0") suspend fun titleCount(): Int
    @Query("SELECT COALESCE(SUM(total_copies),0) FROM books WHERE archived=0") suspend fun totalCopies(): Int
    @Query("""SELECT COALESCE(SUM(b.total_copies-(SELECT COUNT(*) FROM loans l WHERE l.book_id=b.id AND l.returned_on IS NULL)),0)
        FROM books b WHERE b.archived=0""")
    suspend fun availableCopies(): Int
    @Query("SELECT COUNT(DISTINCT member_id) FROM loans WHERE returned_on IS NULL") suspend fun activeBorrowers(): Int
    @Query("SELECT COUNT(*) FROM loans WHERE returned_on IS NULL AND due_on<:today") suspend fun overdueCount(today: String): Int
    @Query("SELECT COUNT(*) FROM loans WHERE returned_on IS NULL AND due_on>=:today AND due_on<=:throughDate")
    suspend fun dueSoonCount(today: String, throughDate: String): Int
    @Query("""SELECT COALESCE(SUM(
        CASE WHEN l.returned_on IS NULL AND l.due_on<:today
             THEN CAST(julianday(:today)-julianday(l.due_on) AS INTEGER) *
                  COALESCE((SELECT CAST(setting_value AS INTEGER) FROM settings WHERE setting_key='fine_per_day_paise'),500)
             ELSE l.fine_paise END
        - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p WHERE p.loan_id=l.id),0)
        ),0) FROM loans l
        WHERE l.returned_on IS NOT NULL OR l.due_on<:today""")
    suspend fun outstandingFinePaise(today: String): Long
    @Query("SELECT setting_value FROM settings WHERE setting_key=:key") suspend fun setting(key: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSetting(setting: Setting)
    @Query("SELECT * FROM settings") suspend fun settings(): List<Setting>
    @Insert suspend fun insertFinePayment(payment: FinePayment): Long
    @Query("SELECT COALESCE(SUM(amount_paise),0) FROM fine_payments WHERE loan_id=:loanId") suspend fun paidFine(loanId: Long): Long
    @Insert suspend fun insertAudit(entry: AuditEntry): Long
    @Query("SELECT DISTINCT category FROM books WHERE category!='' AND archived=0 ORDER BY category COLLATE NOCASE") fun categories(): Flow<List<String>>
}
