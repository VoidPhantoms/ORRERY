package io.orrery.android.data

import androidx.room.*
import io.orrery.android.data.entity.*
import kotlinx.coroutines.flow.Flow

@Deprecated("Use OrreryRepositoryDao")
interface LegacyOrreryDao {
    @Query("""SELECT b.id,b.isbn,b.title,b.author,b.publisher,b.category,b.shelf,b.totalCopies,
        b.coverPath,b.archived,(b.totalCopies-(SELECT COUNT(*) FROM loans l WHERE l.bookId=b.id AND l.returnedOn IS NULL)) AS availableCopies
        FROM books b WHERE (:includeArchived=1 OR b.archived=0)
        AND (:query='' OR b.title LIKE '%' || :query || '%' OR b.author LIKE '%' || :query || '%' OR b.isbn LIKE '%' || :query || '%'
        OR b.category LIKE '%' || :query || '%' OR b.publisher LIKE '%' || :query || '%' OR b.shelf LIKE '%' || :query || '%')
        AND (:category='' OR b.category=:category)
        ORDER BY b.title COLLATE NOCASE""")
    fun books(query: String, category: String, includeArchived: Int): Flow<List<BookRow>>

    @Query("SELECT * FROM books WHERE id=:id")
    suspend fun book(id: Long): Book?
    @Query("SELECT COUNT(*) FROM books WHERE isbn=:isbn AND id!=:excludeId")
    suspend fun isbnCount(isbn: String, excludeId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: Book): Long
    @Update suspend fun updateBook(book: Book): Int
    @Query("UPDATE books SET archived=:archived,updatedAt=CURRENT_TIMESTAMP WHERE id=:id")
    suspend fun setArchived(id: Long, archived: Boolean): Int
    @Query("DELETE FROM books WHERE id=:id")
    suspend fun deleteBook(id: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE bookId=:bookId")
    suspend fun loanCountForBook(bookId: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE bookId=:bookId AND returnedOn IS NULL")
    suspend fun activeLoanCountForBook(bookId: Long): Int

    @Query("""SELECT m.id,m.memberCode,m.fullName,m.email,m.phone,m.studentDetails,m.active,
        (SELECT COUNT(*) FROM loans l WHERE l.memberId=m.id AND l.returnedOn IS NULL) AS activeLoans
        FROM members m WHERE (:includeInactive=1 OR m.active=1)
        AND (:query='' OR m.memberCode LIKE '%' || :query || '%' OR m.fullName LIKE '%' || :query || '%' OR m.email LIKE '%' || :query || '%')
        ORDER BY m.fullName COLLATE NOCASE""")
    fun members(query: String, includeInactive: Int): Flow<List<MemberRow>>
    @Query("SELECT * FROM members WHERE id=:id")
    suspend fun member(id: Long): Member?
    @Query("SELECT COUNT(*) FROM members WHERE memberCode=:code AND id!=:excludeId")
    suspend fun memberCodeCount(code: String, excludeId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMember(member: Member): Long
    @Update suspend fun updateMember(member: Member): Int
    @Query("UPDATE members SET active=:active,updatedAt=CURRENT_TIMESTAMP WHERE id=:id")
    suspend fun setMemberActive(id: Long, active: Boolean): Int
    @Query("DELETE FROM members WHERE id=:id") suspend fun deleteMember(id: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE memberId=:memberId") suspend fun loanCountForMember(memberId: Long): Int
    @Query("SELECT COUNT(*) FROM loans WHERE memberId=:memberId AND returnedOn IS NULL")
    suspend fun activeLoanCountForMember(memberId: Long): Int

    @Query("""SELECT l.id,l.bookId,l.memberId,b.title AS bookTitle,m.fullName AS memberName,l.issuedOn,l.dueOn,l.returnedOn,l.finePaise,
        l.finePaise-COALESCE((SELECT SUM(p.amountPaise) FROM fine_payments p WHERE p.loanId=l.id),0) AS outstandingFinePaise,l.renewals
        FROM loans l JOIN books b ON b.id=l.bookId JOIN members m ON m.id=l.memberId
        WHERE (:filter='All')
        OR (:filter='Active' AND l.returnedOn IS NULL)
        OR (:filter='Overdue' AND l.returnedOn IS NULL AND l.dueOn<:today)
        OR (:filter='Returned' AND l.returnedOn IS NOT NULL)
        AND (:query='' OR b.title LIKE '%' || :query || '%' OR m.fullName LIKE '%' || :query || '%' OR m.memberCode LIKE '%' || :query || '%')
        ORDER BY l.issuedOn DESC,l.id DESC""")
    fun loans(filter: String, query: String, today: String): Flow<List<LoanRow>>
    @Query("""SELECT l.id,l.bookId,l.memberId,b.title AS bookTitle,m.fullName AS memberName,l.issuedOn,l.dueOn,l.returnedOn,l.finePaise,
        l.finePaise-COALESCE((SELECT SUM(p.amountPaise) FROM fine_payments p WHERE p.loanId=l.id),0) AS outstandingFinePaise,l.renewals
        FROM loans l JOIN books b ON b.id=l.bookId JOIN members m ON m.id=l.memberId
        WHERE l.memberId=:memberId ORDER BY l.issuedOn DESC,l.id DESC""")
    fun memberLoans(memberId: Long): Flow<List<LoanRow>>
    @Query("SELECT * FROM loans WHERE id=:id") suspend fun loan(id: Long): Loan?
    @Query("SELECT COUNT(*) FROM loans WHERE bookId=:bookId AND memberId=:memberId AND returnedOn IS NULL")
    suspend fun duplicateLoan(bookId: Long, memberId: Long): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertLoan(loan: Loan): Long
    @Update suspend fun updateLoan(loan: Loan): Int

    @Query("SELECT COUNT(*) FROM books WHERE archived=0") suspend fun titleCount(): Int
    @Query("SELECT COALESCE(SUM(totalCopies),0) FROM books WHERE archived=0") suspend fun totalCopies(): Int
    @Query("SELECT COUNT(DISTINCT memberId) FROM loans WHERE returnedOn IS NULL") suspend fun activeBorrowers(): Int
    @Query("SELECT COUNT(*) FROM loans WHERE returnedOn IS NULL AND dueOn<:today") suspend fun overdueCount(today: String): Int
    @Query("SELECT settingValue FROM settings WHERE settingKey=:key") suspend fun setting(key: String): String?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSetting(setting: Setting)
    @Query("SELECT * FROM settings") suspend fun settings(): List<Setting>
    @Insert suspend fun insertFinePayment(payment: FinePayment): Long
    @Query("SELECT COALESCE(SUM(amountPaise),0) FROM fine_payments WHERE loanId=:loanId")
    suspend fun paidFine(loanId: Long): Long
    @Insert suspend fun insertAudit(entry: AuditEntry): Long
    @Query("SELECT DISTINCT category FROM books WHERE category!='' AND archived=0 ORDER BY category COLLATE NOCASE")
    fun categories(): Flow<List<String>>
    @Query("SELECT COUNT(*) FROM books") suspend fun allBookCount(): Int
}

typealias OrreryDao = OrreryRepositoryDao
