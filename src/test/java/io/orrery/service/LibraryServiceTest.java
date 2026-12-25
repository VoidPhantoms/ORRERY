package io.orrery.service;

import io.orrery.db.SqliteDatabase;
import io.orrery.domain.Book;
import io.orrery.domain.BookDraft;
import io.orrery.domain.Loan;
import io.orrery.domain.MemberDraft;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class LibraryServiceTest {
    @TempDir
    Path directory;

    private SqliteDatabase database;
    private LibraryService service;

    @BeforeEach
    void setUp() throws Exception {
        database = new SqliteDatabase(directory.resolve("orrery.db"));
        database.initialize();
        service = serviceOn(LocalDate.of(2025, 1, 20));
    }

    @Test
    void createsSearchesAndUpdatesBooksAndMembers() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 2);
        service.saveMember(new MemberDraft(0, "ST-001", "Ada Lovelace", "ada@example.org", "123", "Physics", "Class 9", "A"));

        assertEquals(1, service.books("Cosm", "", false, "Title").size());
        assertEquals(1, service.members("ada", false).size());
        Book book = service.books("", "", false, "Title").getFirst();
        service.saveBook(new BookDraft(book.id(), book.isbn(), "Cosmos Revised", book.author(),
                book.publisher(), book.category(), book.shelf(), 3, book.coverPath()));
        assertEquals("Cosmos Revised", service.books("", "", false, "Title").getFirst().title());
    }

    @Test
    void rejectsDuplicateIsbnAndMemberCodeAndInvalidInputs() throws Exception {
        addBook("9780306406157", "Cosmos", 1);
        assertThrows(java.sql.SQLException.class, () -> addBook("9780306406157", "Duplicate", 1));
        assertThrows(IllegalArgumentException.class,
                () -> service.saveBook(new BookDraft(0, "bad-isbn", "Title", "Author", "", "", "", 1, "")));
        service.saveMember(new MemberDraft(0, "ST-001", "Ada Lovelace", "", "", "", "Class 9", "A"));
        assertThrows(java.sql.SQLException.class,
                () -> service.saveMember(new MemberDraft(0, "ST-001", "Grace Hopper", "", "", "", "Class 9", "B")));
        assertThrows(IllegalArgumentException.class,
                () -> service.saveMember(new MemberDraft(0, "X", "Short ID", "", "", "", "Class 9", "A")));
    }

    @Test
    void issuesRenewsReturnsAndCalculatesOverdueFine() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 1);
        long memberId = addMember("ST-001", "Ada Lovelace");
        Loan loan = service.issue(bookId, memberId);
        assertEquals(LocalDate.of(2025, 2, 3), loan.dueOn());
        assertEquals(0, service.books("", "", false, "Title").getFirst().availableCopies());
        assertThrows(IllegalStateException.class, () -> service.issue(bookId, memberId));
        long otherMember = addMember("ST-002", "Grace Hopper");
        assertThrows(IllegalStateException.class, () -> service.issue(bookId, otherMember));

        Loan renewed = service.renewLoan(loan.id());
        assertEquals(LocalDate.of(2025, 2, 17), renewed.dueOn());
        assertThrows(IllegalStateException.class, () -> service.renewLoan(loan.id()));

        LibraryService overdueService = serviceOn(LocalDate.of(2025, 2, 20));
        Loan returned = overdueService.returnLoan(loan.id());
        assertFalse(returned.active());
        assertEquals(1500, returned.finePaise());
        assertEquals(1, overdueService.books("", "", false, "Title").getFirst().availableCopies());
        assertThrows(IllegalStateException.class, () -> overdueService.returnLoan(loan.id()));

        assertEquals(500, overdueService.payFine(loan.id(), "10.00", "part payment"));
        assertEquals(500, overdueService.dashboard().outstandingFinePaise());
        assertEquals(0, overdueService.payFine(loan.id(), "5.00", "final payment"));
    }

    @Test
    void preventsArchiveOrRemovalThatWouldBreakCirculationHistory() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 1);
        long memberId = addMember("ST-001", "Ada Lovelace");
        service.issue(bookId, memberId);
        service.archiveBook(bookId, true);
        assertTrue(service.books("", "", true, "Title").getFirst().archived());
        assertThrows(IllegalStateException.class, () -> service.issue(bookId, memberId));
        assertThrows(IllegalStateException.class, () -> service.deleteBook(bookId));
        assertThrows(IllegalStateException.class, () -> service.setMemberActive(memberId, false));
        assertThrows(IllegalStateException.class, () -> service.deleteMember(memberId));
    }

    @Test
    void enforcesCopyCountAndOverdueBoundary() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 2);
        long firstMember = addMember("ST-001", "Ada Lovelace");
        long secondMember = addMember("ST-002", "Grace Hopper");
        Loan loan = service.issue(bookId, firstMember);
        service.issue(bookId, secondMember);
        Book book = service.books("", "", false, "Title").getFirst();
        assertThrows(IllegalArgumentException.class, () -> service.saveBook(new BookDraft(book.id(),
                book.isbn(), book.title(), book.author(), book.publisher(), book.category(), book.shelf(),
                1, book.coverPath())));

        assertEquals(0, serviceOn(loan.dueOn()).returnLoan(loan.id()).finePaise());
    }

    @Test
    void persistsDataAndRestoresAValidatedBackup() throws Exception {
        addBook("9780306406157", "Cosmos", 1);
        Path backup = directory.resolve("backup.db");
        service.backup(backup);
        service.saveMember(new MemberDraft(0, "ST-001", "Ada Lovelace", "", "", "", "Class 9", "A"));
        assertEquals(1, service.members("", false).size());

        service.restore(backup);
        LibraryService afterRestart = serviceOn(LocalDate.of(2025, 1, 20));
        assertEquals(1, afterRestart.books("", "", false, "Title").size());
        assertTrue(afterRestart.members("", false).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> afterRestart.backup(database.file()));
        assertThrows(IllegalArgumentException.class, () -> afterRestart.restore(database.file()));
        assertThrows(IllegalArgumentException.class, () -> afterRestart.restore(directory.resolve("missing.db")));
        Path invalid = directory.resolve("not-a-backup.db");
        Files.writeString(invalid, "not a database");
        assertThrows(java.sql.SQLException.class, () -> afterRestart.restore(invalid));
    }

    @Test
    void handlesEmptyDatabaseAndSettingsValidation() throws Exception {
        assertEquals(0, service.dashboard().titles());
        assertEquals(0, service.dashboard().availableCopies());
        assertThrows(IllegalArgumentException.class, () -> service.saveSettings(0, "5", 1, "dark"));
        assertThrows(IllegalArgumentException.class, () -> service.saveSettings(14, "1.001", 1, "dark"));
        service.saveSettings(30, "2.50", 2, "light");
        assertEquals("30", service.settings().get("loan_days"));
        assertEquals("250", service.settings().get("fine_per_day_paise"));
        assertEquals("crimson", service.settings().get("accent"));
        assertThrows(IllegalArgumentException.class, () -> service.saveSettings(14, "5", 1, "dark", "neon"));
    }

    @Test
    void removesUnreferencedRecordsAndArchivesHistorySafely() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 1);
        long memberId = addMember("ST-001", "Ada Lovelace");
        service.deleteBook(bookId);
        service.deleteMember(memberId);
        assertTrue(service.books("", "", true, "Title").isEmpty());
        assertTrue(service.members("", true).isEmpty());
    }

    @Test
    void loadsOptionalDemoDataOnlyIntoAnEmptyDatabase() throws Exception {
        service.seedDemoData();
        assertEquals(5, service.dashboard().titles());
        assertEquals(3, service.dashboard().activeBorrowers());
        assertTrue(service.dashboard().overdueLoans() > 0);
        assertEquals(5, service.books("", "", false, "Title").size());
        assertEquals(4, service.members("", true).size());
        assertThrows(IllegalStateException.class, service::seedDemoData);
    }

    @Test
    void activeOverdueLoansShowAccruedFineInLedgerAndFineReport() throws Exception {
        long bookId = addBook("9780306406157", "Cosmos", 1);
        long memberId = addMember("ST-001", "Ada Lovelace");
        Loan issued = service.issue(bookId, memberId);
        LocalDate afterThreeOverdueDays = issued.dueOn().plusDays(3);
        LibraryService overdueService = serviceOn(afterThreeOverdueDays);

        Loan activeOverdue = overdueService.loans("All", "ST-001").getFirst();
        assertTrue(activeOverdue.overdue(afterThreeOverdueDays));
        assertEquals(1500, activeOverdue.outstandingFinePaise());

        var fineReport = overdueService.report("Fines");
        assertEquals(2, fineReport.size());
        assertEquals(Long.toString(issued.id()), fineReport.get(1)[0]);
        assertEquals("15.00", fineReport.get(1)[5]);
        assertEquals("15.00", fineReport.get(1)[7]);
    }

    @Test
    void requiresClassAndSectionAndPreservesTheIssueTimeSnapshot() throws Exception {
        assertThrows(IllegalArgumentException.class, () ->
                service.saveMember(new MemberDraft(0, "ST-100", "Student One", "", "", "", "", "A")));
        assertThrows(IllegalArgumentException.class, () ->
                service.saveMember(new MemberDraft(0, "ST-101", "Student Two", "", "", "", "Class 8", "")));

        long bookId = addBook("9780306406157", "Cosmos", 1);
        long studentId = addMember("ST-102", "Aarav Sharma");
        Loan issued = service.issue(bookId, studentId);
        assertEquals("Aarav Sharma", issued.memberName());
        assertEquals("Class 9", issued.memberClass());
        assertEquals("A", issued.memberSection());

        var current = service.members("ST-102", false).getFirst();
        service.saveMember(new MemberDraft(current.id(), current.memberCode(), current.fullName(),
                current.email(), current.phone(), current.studentDetails(), "Class 10", "B"));
        Loan historical = service.loans("All", "ST-102").getFirst();
        assertEquals("Aarav Sharma", historical.memberName());
        assertEquals("Class 9", historical.memberClass());
        assertEquals("A", historical.memberSection());
        assertEquals("Class 10", service.members("ST-102", false).getFirst().className());
    }

    private long addBook(String isbn, String title, int copies) throws Exception {
        service.saveBook(new BookDraft(0, isbn, title, "Carl Sagan", "North Press",
                "Science", "A-12", copies, ""));
        return service.books(title, "", false, "Title").getFirst().id();
    }

    private long addMember(String code, String name) throws Exception {
        service.saveMember(new MemberDraft(0, code, name, "", "", "", "Class 9", "A"));
        return service.members(code, false).getFirst().id();
    }

    private LibraryService serviceOn(LocalDate date) {
        return new LibraryService(database, Clock.fixed(
                date.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }
}
