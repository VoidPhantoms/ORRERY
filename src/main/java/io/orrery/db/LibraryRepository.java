package io.orrery.db;

import io.orrery.domain.Book;
import io.orrery.domain.BookDraft;
import io.orrery.domain.DashboardStats;
import io.orrery.domain.Loan;
import io.orrery.domain.Member;
import io.orrery.domain.MemberDraft;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class LibraryRepository {
    private final SqliteDatabase database;

    public LibraryRepository(SqliteDatabase database) {
        this.database = database;
    }

    public List<Book> findBooks(String search, String category, boolean includeArchived, String sort)
            throws SQLException {
        String order = switch (sort) {
            case "Author" -> "b.author COLLATE NOCASE, b.title COLLATE NOCASE";
            case "Category" -> "b.category COLLATE NOCASE, b.title COLLATE NOCASE";
            case "Availability" -> "(b.total_copies - COUNT(l.id)) DESC, b.title COLLATE NOCASE";
            default -> "b.title COLLATE NOCASE";
        };
        String query = """
                SELECT b.*, b.total_copies - COUNT(l.id) AS available_copies
                FROM books b
                LEFT JOIN loans l ON l.book_id = b.id AND l.returned_on IS NULL
                WHERE (? = '' OR b.title LIKE ? OR b.author LIKE ? OR b.isbn LIKE ?
                       OR b.category LIKE ? OR b.publisher LIKE ? OR b.shelf LIKE ?)
                  AND (? = '' OR b.category = ?)
                  AND (? = 1 OR b.archived = 0)
                GROUP BY b.id
                ORDER BY %s
                """.formatted(order);
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {
            String pattern = "%" + search.trim() + "%";
            statement.setString(1, search.trim());
            for (int i = 2; i <= 7; i++) {
                statement.setString(i, pattern);
            }
            statement.setString(8, category);
            statement.setString(9, category);
            statement.setInt(10, includeArchived ? 1 : 0);
            try (ResultSet results = statement.executeQuery()) {
                List<Book> books = new ArrayList<>();
                while (results.next()) {
                    books.add(mapBook(results));
                }
                return books;
            }
        }
    }

    public List<String> categories() throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT DISTINCT category FROM books WHERE category <> '' AND archived = 0 ORDER BY category COLLATE NOCASE");
             ResultSet results = statement.executeQuery()) {
            List<String> categories = new ArrayList<>();
            while (results.next()) {
                categories.add(results.getString(1));
            }
            return categories;
        }
    }

    public void saveBook(BookDraft book) throws SQLException {
        transaction(connection -> {
            if (book.id() == 0) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO books(isbn, title, author, publisher, category, shelf, total_copies, cover_path)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    bindBook(statement, book, 1);
                    statement.executeUpdate();
                    long id;
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Book creation did not return an ID");
                        }
                        id = keys.getLong(1);
                    }
                    audit(connection, "created", "book", id, book.title());
                }
            } else {
                try (PreparedStatement check = connection.prepareStatement("""
                        SELECT COUNT(*) FROM loans WHERE book_id=? AND returned_on IS NULL
                        """)) {
                    check.setLong(1, book.id());
                    try (ResultSet result = check.executeQuery()) {
                        result.next();
                        if (book.totalCopies() < result.getInt(1)) {
                            throw new IllegalArgumentException(
                                    "Copy count cannot be lower than the number currently on loan");
                        }
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE books SET isbn=?, title=?, author=?, publisher=?, category=?, shelf=?,
                            total_copies=?, cover_path=?, updated_at=CURRENT_TIMESTAMP WHERE id=?
                        """)) {
                    bindBook(statement, book, 1);
                    statement.setLong(9, book.id());
                    if (statement.executeUpdate() != 1) {
                        throw new IllegalArgumentException("The selected book no longer exists");
                    }
                    audit(connection, "updated", "book", book.id(), book.title());
                }
            }
            return null;
        });
    }

    public void archiveBook(long id, boolean archived) throws SQLException {
        transaction(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE books SET archived=?, updated_at=CURRENT_TIMESTAMP WHERE id=?")) {
                statement.setInt(1, archived ? 1 : 0);
                statement.setLong(2, id);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalArgumentException("The selected book no longer exists");
                }
                audit(connection, archived ? "archived" : "restored", "book", id, "");
            }
            return null;
        });
    }

    public void deleteBook(long id) throws SQLException {
        transaction(connection -> {
            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT COUNT(*) FROM loans WHERE book_id=?")) {
                check.setLong(1, id);
                try (ResultSet result = check.executeQuery()) {
                    if (result.next() && result.getInt(1) > 0) {
                        throw new IllegalStateException("Books with circulation history must be archived, not removed");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM books WHERE id=?")) {
                statement.setLong(1, id);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalArgumentException("The selected book no longer exists");
                }
            }
            audit(connection, "deleted", "book", id, "");
            return null;
        });
    }

    public List<Member> findMembers(String search, boolean includeInactive) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT m.*, (SELECT COUNT(*) FROM loans l WHERE l.member_id=m.id AND l.returned_on IS NULL) AS active_loans
                     FROM members m
                     WHERE (? = '' OR m.member_code LIKE ? OR m.full_name LIKE ? OR m.email LIKE ?
                            OR m.phone LIKE ? OR m.student_details LIKE ? OR m.class_name LIKE ? OR m.section LIKE ?)
                       AND (? = 1 OR m.active = 1)
                     ORDER BY m.full_name COLLATE NOCASE
                     """)) {
            String text = search.trim();
            String pattern = "%" + text + "%";
            statement.setString(1, text);
            for (int i = 2; i <= 8; i++) {
                statement.setString(i, pattern);
            }
            statement.setInt(9, includeInactive ? 1 : 0);
            try (ResultSet results = statement.executeQuery()) {
                List<Member> members = new ArrayList<>();
                while (results.next()) {
                    members.add(mapMember(results));
                }
                return members;
            }
        }
    }

    public void saveMember(MemberDraft member) throws SQLException {
        transaction(connection -> {
            if (member.id() == 0) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO members(member_code, full_name, email, phone, student_details, class_name, section)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    bindMember(statement, member, 1);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (keys.next()) {
                            audit(connection, "created", "member", keys.getLong(1), member.fullName());
                        }
                    }
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE members SET member_code=?, full_name=?, email=?, phone=?, student_details=?,
                            class_name=?, section=?, updated_at=CURRENT_TIMESTAMP WHERE id=?
                        """)) {
                    bindMember(statement, member, 1);
                    statement.setLong(8, member.id());
                    if (statement.executeUpdate() != 1) {
                        throw new IllegalArgumentException("The selected member no longer exists");
                    }
                    audit(connection, "updated", "member", member.id(), member.fullName());
                }
            }
            return null;
        });
    }

    public void setMemberActive(long id, boolean active) throws SQLException {
        transaction(connection -> {
            if (!active) {
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT COUNT(*) FROM loans WHERE member_id=? AND returned_on IS NULL")) {
                    check.setLong(1, id);
                    try (ResultSet result = check.executeQuery()) {
                        if (result.next() && result.getInt(1) > 0) {
                            throw new IllegalStateException("Return the member's active loans before archiving");
                        }
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE members SET active=?, updated_at=CURRENT_TIMESTAMP WHERE id=?")) {
                statement.setInt(1, active ? 1 : 0);
                statement.setLong(2, id);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalArgumentException("The selected member no longer exists");
                }
                audit(connection, active ? "activated" : "archived", "member", id, "");
            }
            return null;
        });
    }

    public void deleteMember(long id) throws SQLException {
        transaction(connection -> {
            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT COUNT(*) FROM loans WHERE member_id=?")) {
                check.setLong(1, id);
                try (ResultSet result = check.executeQuery()) {
                    if (result.next() && result.getInt(1) > 0) {
                        throw new IllegalStateException("Members with circulation history must be archived, not removed");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM members WHERE id=?")) {
                statement.setLong(1, id);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalArgumentException("The selected member no longer exists");
                }
            }
            audit(connection, "deleted", "member", id, "");
            return null;
        });
    }

    public Loan issue(long bookId, long memberId, LocalDate today) throws SQLException {
        return transaction(connection -> {
            ensureMemberActive(connection, memberId);
            int loanDays = Integer.parseInt(setting(connection, "loan_days"));
            int available;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT b.total_copies - (SELECT COUNT(*) FROM loans l WHERE l.book_id=b.id AND l.returned_on IS NULL),
                           b.archived FROM books b WHERE b.id=?
                    """)) {
                statement.setLong(1, bookId);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        throw new IllegalArgumentException("The selected book no longer exists");
                    }
                    if (result.getInt(2) != 0) {
                        throw new IllegalStateException("Archived books cannot be issued");
                    }
                    available = result.getInt(1);
                }
            }
            if (available < 1) {
                throw new IllegalStateException("No copies of this title are currently available");
            }
            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT 1 FROM loans WHERE book_id=? AND member_id=? AND returned_on IS NULL")) {
                check.setLong(1, bookId);
                check.setLong(2, memberId);
                try (ResultSet result = check.executeQuery()) {
                    if (result.next()) {
                        throw new IllegalStateException("This member already has an active loan for this title");
                    }
                }
            }
            String studentName;
            String className;
            String section;
            try (PreparedStatement identity = connection.prepareStatement(
                    "SELECT full_name, class_name, section FROM members WHERE id=?")) {
                identity.setLong(1, memberId);
                try (ResultSet result = identity.executeQuery()) {
                    if (!result.next()) throw new IllegalArgumentException("The selected student no longer exists");
                    studentName = result.getString("full_name");
                    className = result.getString("class_name");
                    section = result.getString("section");
                }
            }
            LocalDate due = today.plusDays(loanDays);
            long id;
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO loans(book_id, member_id, issued_on, due_on,
                        student_name_snapshot, class_snapshot, section_snapshot)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, bookId);
                statement.setLong(2, memberId);
                statement.setString(3, today.toString());
                statement.setString(4, due.toString());
                statement.setString(5, studentName);
                statement.setString(6, className);
                statement.setString(7, section);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Loan creation did not return an ID");
                    }
                    id = keys.getLong(1);
                }
            }
            audit(connection, "issued", "loan", id,
                    "student " + studentName + " · " + className + " · section " + section + " · due " + due);
            return findLoan(connection, id);
        });
    }

    public Loan returnLoan(long loanId, LocalDate today) throws SQLException {
        return transaction(connection -> {
            Loan loan = findLoan(connection, loanId);
            if (!loan.active()) {
                throw new IllegalStateException("This loan has already been returned");
            }
            long overdueDays = Math.max(0, ChronoUnit.DAYS.between(loan.dueOn(), today));
            long dailyFine = Long.parseLong(setting(connection, "fine_per_day_paise"));
            long fine = Math.multiplyExact(overdueDays, dailyFine);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE loans SET returned_on=?, fine_paise=? WHERE id=? AND returned_on IS NULL")) {
                statement.setString(1, today.toString());
                statement.setLong(2, fine);
                statement.setLong(3, loanId);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalStateException("This loan was already returned");
                }
            }
            audit(connection, "returned", "loan", loanId, "fine paise " + fine);
            return findLoan(connection, loanId);
        });
    }

    public Loan renewLoan(long loanId, LocalDate today) throws SQLException {
        return transaction(connection -> {
            Loan loan = findLoan(connection, loanId);
            if (!loan.active()) {
                throw new IllegalStateException("Returned loans cannot be renewed");
            }
            if (loan.dueOn().isBefore(today)) {
                throw new IllegalStateException("Overdue loans cannot be renewed");
            }
            int limit = Integer.parseInt(setting(connection, "max_renewals"));
            if (loan.renewals() >= limit) {
                throw new IllegalStateException("This loan has reached its renewal limit");
            }
            int loanDays = Integer.parseInt(setting(connection, "loan_days"));
            LocalDate due = loan.dueOn().plusDays(loanDays);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE loans SET due_on=?, renewals=renewals+1 WHERE id=? AND returned_on IS NULL")) {
                statement.setString(1, due.toString());
                statement.setLong(2, loanId);
                if (statement.executeUpdate() != 1) {
                    throw new IllegalStateException("This loan is no longer active");
                }
            }
            audit(connection, "renewed", "loan", loanId, "new due date " + due);
            return findLoan(connection, loanId);
        });
    }

    public List<Loan> findLoans(String filter, String search, LocalDate today) throws SQLException {
        String state = switch (filter) {
            case "Active" -> "l.returned_on IS NULL";
            case "Overdue" -> "l.returned_on IS NULL AND l.due_on < ?";
            case "Returned" -> "l.returned_on IS NOT NULL";
            default -> "1=1";
        };
        String assessedFine = """
                CASE WHEN l.returned_on IS NULL AND l.due_on < ?
                     THEN CAST(julianday(?) - julianday(l.due_on) AS INTEGER) *
                          CAST(COALESCE((SELECT setting_value FROM settings WHERE setting_key='fine_per_day_paise'),'500') AS INTEGER)
                     ELSE l.fine_paise END
                """;
        String query = """
                SELECT l.*, b.title AS book_title,
                       l.student_name_snapshot AS member_name,
                       l.class_snapshot AS member_class,
                       l.section_snapshot AS member_section,
                       %s - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p
                           WHERE p.loan_id=l.id),0) AS outstanding_fine_paise
                FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
                WHERE %s AND (? = '' OR b.title LIKE ? OR l.student_name_snapshot LIKE ?
                    OR m.member_code LIKE ? OR l.class_snapshot LIKE ? OR l.section_snapshot LIKE ?)
                ORDER BY l.issued_on DESC, l.id DESC
                """.formatted(assessedFine, state);
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setString(1, today.toString());
            statement.setString(2, today.toString());
            int offset = 3;
            if (filter.equals("Overdue")) {
                statement.setString(offset++, today.toString());
            }
            String text = search.trim();
            String pattern = "%" + text + "%";
            statement.setString(offset++, text);
            statement.setString(offset++, pattern);
            statement.setString(offset++, pattern);
            statement.setString(offset++, pattern);
            statement.setString(offset++, pattern);
            statement.setString(offset, pattern);
            try (ResultSet result = statement.executeQuery()) {
                List<Loan> loans = new ArrayList<>();
                while (result.next()) loans.add(mapLoan(result));
                return loans;
            }
        }
    }

    public List<Loan> findLoansForMember(long memberId, LocalDate today) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT l.*, b.title AS book_title,
                       l.student_name_snapshot AS member_name,
                       l.class_snapshot AS member_class,
                       l.section_snapshot AS member_section,
                       CASE WHEN l.returned_on IS NULL AND l.due_on < ?
                            THEN CAST(julianday(?) - julianday(l.due_on) AS INTEGER) *
                                 CAST(COALESCE((SELECT setting_value FROM settings WHERE setting_key='fine_per_day_paise'),'500') AS INTEGER)
                            ELSE l.fine_paise END
                            - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p
                                WHERE p.loan_id=l.id),0) AS outstanding_fine_paise
                     FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
                     WHERE l.member_id=? ORDER BY l.issued_on DESC, l.id DESC
                     """)) {
            statement.setString(1, today.toString());
            statement.setString(2, today.toString());
            statement.setLong(3, memberId);
            try (ResultSet result = statement.executeQuery()) {
                List<Loan> loans = new ArrayList<>();
                while (result.next()) loans.add(mapLoan(result));
                return loans;
            }
        }
    }

    public DashboardStats dashboard(LocalDate today) throws SQLException {
        try (Connection connection = database.openConnection()) {
            int titles;
            int total;
            int available;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COUNT(*), COALESCE(SUM(total_copies),0),
                      COALESCE(SUM(total_copies - (SELECT COUNT(*) FROM loans l
                        WHERE l.book_id=books.id AND l.returned_on IS NULL)),0)
                    FROM books WHERE archived=0
                    """);
                 ResultSet result = statement.executeQuery()) {
                result.next();
                titles = result.getInt(1);
                total = result.getInt(2);
                available = result.getInt(3);
            }
            int borrowers;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(DISTINCT member_id) FROM loans WHERE returned_on IS NULL");
                 ResultSet result = statement.executeQuery()) {
                result.next();
                borrowers = result.getInt(1);
            }
            int overdue;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM loans WHERE returned_on IS NULL AND due_on < ?")) {
                statement.setString(1, today.toString());
                try (ResultSet result = statement.executeQuery()) {
                    result.next();
                    overdue = result.getInt(1);
                }
            }
            List<Loan> recent = recentLoans(connection, today);
            List<DashboardStats.PopularBook> popular = popularBooks(connection);
            List<DashboardStats.DailyActivity> trend = activityTrend(connection, today);
            return new DashboardStats(titles, available, total, borrowers, overdue,
                    outstandingFine(connection, today), recent, popular, trend);
        }
    }

    public Map<String, String> settings() throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT setting_key, setting_value FROM settings");
             ResultSet result = statement.executeQuery()) {
            java.util.LinkedHashMap<String, String> values = new java.util.LinkedHashMap<>();
            while (result.next()) {
                values.put(result.getString(1), result.getString(2));
            }
            return Map.copyOf(values);
        }
    }

    public void saveSettings(int loanDays, long dailyFinePaise, int maxRenewals, String theme)
            throws SQLException {
        saveSettings(loanDays, dailyFinePaise, maxRenewals, theme, "crimson");
    }

    public void saveSettings(int loanDays, long dailyFinePaise, int maxRenewals, String theme, String accent)
            throws SQLException {
        transaction(connection -> {
            Map<String, String> values = Map.of(
                    "loan_days", Integer.toString(loanDays),
                    "fine_per_day_paise", Long.toString(dailyFinePaise),
                    "max_renewals", Integer.toString(maxRenewals),
                    "theme", theme,
                    "accent", accent);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO settings(setting_key, setting_value) VALUES (?, ?) " +
                            "ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value")) {
                for (Map.Entry<String, String> entry : values.entrySet()) {
                    statement.setString(1, entry.getKey());
                    statement.setString(2, entry.getValue());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            audit(connection, "settings-updated", "system", null, "");
            return null;
        });
    }

    public void seedDemoData(LocalDate today) throws SQLException {
        transaction(connection -> {
            try (PreparedStatement count = connection.prepareStatement(
                    "SELECT (SELECT COUNT(*) FROM books) + (SELECT COUNT(*) FROM members) + (SELECT COUNT(*) FROM loans)");
                 ResultSet result = count.executeQuery()) {
                if (!result.next() || result.getInt(1) != 0) {
                    throw new IllegalStateException("Demo data can only be loaded into a completely empty library");
                }
            }
            long[] books = {
                    insertBook(connection, "9780132350884", "Clean Code", "Robert C. Martin",
                            "Prentice Hall", "Engineering", "A-01", 3),
                    insertBook(connection, "9780201616224", "The Pragmatic Programmer", "David Thomas",
                            "Addison-Wesley", "Engineering", "A-02", 2),
                    insertBook(connection, "9781491950357", "Designing Data-Intensive Applications", "Martin Kleppmann",
                            "O'Reilly Media", "Computing", "B-14", 2),
                    insertBook(connection, "9780134685991", "Effective Java", "Joshua Bloch",
                            "Addison-Wesley", "Engineering", "A-08", 2),
                    insertBook(connection, "9780135957059", "The Elements of Computing Systems", "Noam Nisan",
                            "MIT Press", "Computing", "B-07", 1)
            };
            long[] members = {
                    insertMember(connection, "ST-2401", "Aarav Mehta", "aarav@example.org", "Physics", "Class 11", "A"),
                    insertMember(connection, "ST-2402", "Mira Shah", "mira@example.org", "Computer Science", "Class 11", "B"),
                    insertMember(connection, "ST-2403", "Ishaan Rao", "ishaan@example.org", "Mathematics", "Class 10", "A"),
                    insertMember(connection, "ST-2404", "Leela Nair", "leela@example.org", "Engineering", "Class 10", "B")
            };
            int loanDays = Integer.parseInt(setting(connection, "loan_days"));
            long dailyFine = Long.parseLong(setting(connection, "fine_per_day_paise"));
            long returnedId = insertLoan(connection, books[0], members[0],
                    today.minusDays(loanDays + 5), today.minusDays(5), today.minusDays(2), dailyFine * 3);
            insertLoan(connection, books[2], members[1],
                    today.minusDays(loanDays + 10), today.minusDays(10), null, 0);
            insertLoan(connection, books[1], members[2],
                    today.minusDays(Math.max(1, loanDays / 2)), today.plusDays((loanDays + 1L) / 2), null, 0);
            insertLoan(connection, books[3], members[0],
                    today.minusDays(loanDays + 2), today.minusDays(2), today, dailyFine * 2);
            insertLoan(connection, books[4], members[3], today, today.plusDays(loanDays), null, 0);
            audit(connection, "demo-data-loaded", "system", returnedId, "Sample records added");
            return null;
        });
    }

    public long payFine(long loanId, long amountPaise, LocalDate today, String note) throws SQLException {
        return transaction(connection -> {
            Loan loan = findLoan(connection, loanId);
            if (loan.active()) {
                throw new IllegalStateException("Return the book before settling its fine");
            }
            long paid;
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COALESCE(SUM(amount_paise),0) FROM fine_payments WHERE loan_id=?")) {
                statement.setLong(1, loanId);
                try (ResultSet result = statement.executeQuery()) {
                    result.next();
                    paid = result.getLong(1);
                }
            }
            long outstanding = loan.finePaise() - paid;
            if (amountPaise < 1 || amountPaise > outstanding) {
                throw new IllegalArgumentException("Payment must be between ₹0.01 and the outstanding fine");
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO fine_payments(loan_id, amount_paise, paid_on, note) VALUES (?, ?, ?, ?)")) {
                statement.setLong(1, loanId);
                statement.setLong(2, amountPaise);
                statement.setString(3, today.toString());
                statement.setString(4, note);
                statement.executeUpdate();
            }
            audit(connection, "fine-paid", "loan", loanId, "paise " + amountPaise);
            return outstanding - amountPaise;
        });
    }

    public long outstandingFineForLoan(long loanId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT l.fine_paise - COALESCE(SUM(p.amount_paise),0)
                     FROM loans l LEFT JOIN fine_payments p ON p.loan_id=l.id
                     WHERE l.id=? GROUP BY l.id
                     """)) {
            statement.setLong(1, loanId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalArgumentException("The selected loan no longer exists");
                }
                return result.getLong(1);
            }
        }
    }

    public List<String[]> inventoryReport() throws SQLException {
        List<Book> books = findBooks("", "", true, "Title");
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"ISBN", "Title", "Author", "Publisher", "Category", "Shelf",
                "Total copies", "Available copies", "Archived"});
        for (Book book : books) {
            rows.add(new String[]{book.isbn(), book.title(), book.author(), book.publisher(),
                    book.category(), book.shelf(), Integer.toString(book.totalCopies()),
                    Integer.toString(book.availableCopies()), Boolean.toString(book.archived())});
        }
        return rows;
    }

    public List<String[]> loanReport(LocalDate today, String filter) throws SQLException {
        List<Loan> loans = findLoans(filter, "", today);
        long dailyFine = Long.parseLong(settings().getOrDefault("fine_per_day_paise", "500"));
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Loan ID", "Title", "Student", "Class", "Section", "Issued", "Due", "Returned", "Fine (INR)", "Status"});
        for (Loan loan : loans) {
            long fine = loan.overdue(today)
                    ? Math.multiplyExact(ChronoUnit.DAYS.between(loan.dueOn(), today), dailyFine)
                    : loan.finePaise();
            rows.add(new String[]{Long.toString(loan.id()), loan.bookTitle(), loan.memberName(),
                    loan.memberClass(), loan.memberSection(), loan.issuedOn().toString(), loan.dueOn().toString(),
                    loan.returnedOn() == null ? "" : loan.returnedOn().toString(),
                    String.format(java.util.Locale.ROOT, "%.2f", fine / 100.0),
                    loan.overdue(today) ? "Overdue" : loan.active() ? "Active" : "Returned"});
        }
        return rows;
    }

    public List<String[]> fineReport(LocalDate today) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT l.id, b.title, l.student_name_snapshot,
                            COALESCE(NULLIF(l.class_snapshot, ''), 'Not recorded') AS student_class,
                            COALESCE(NULLIF(l.section_snapshot, ''), 'Not recorded') AS student_section,
                            CASE WHEN l.returned_on IS NULL AND l.due_on < ?
                                 THEN CAST(julianday(?) - julianday(l.due_on) AS INTEGER) *
                                      CAST(COALESCE((SELECT setting_value FROM settings WHERE setting_key='fine_per_day_paise'),'500') AS INTEGER)
                                 ELSE l.fine_paise END AS assessed_fine,
                            COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p WHERE p.loan_id=l.id),0) paid
                     FROM loans l JOIN books b ON b.id=l.book_id
                     WHERE l.fine_paise > 0 OR (l.returned_on IS NULL AND l.due_on < ?)
                     ORDER BY l.returned_on DESC, l.due_on ASC, l.id DESC
                     """)) {
            statement.setString(1, today.toString());
            statement.setString(2, today.toString());
            statement.setString(3, today.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<String[]> rows = new ArrayList<>();
                rows.add(new String[]{"Loan ID", "Title", "Student", "Class", "Section", "Fine (INR)", "Paid (INR)", "Outstanding (INR)"});
                while (result.next()) {
                    long fine = result.getLong("assessed_fine");
                    long paid = result.getLong("paid");
                    rows.add(new String[]{Long.toString(result.getLong("id")), result.getString("title"),
                            result.getString("student_name_snapshot"), result.getString("student_class"),
                            result.getString("student_section"), money(fine), money(paid), money(fine - paid)});
                }
                return rows;
            }
        }
    }

    public List<String[]> memberActivityReport(LocalDate today) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT m.member_code, m.full_name, m.class_name, m.section, COUNT(l.id) AS loans,
                            SUM(CASE WHEN l.returned_on IS NULL THEN 1 ELSE 0 END) AS active
                     FROM members m LEFT JOIN loans l ON l.member_id=m.id
                     GROUP BY m.id ORDER BY m.class_name, m.section, m.full_name COLLATE NOCASE
                     """);
             ResultSet result = statement.executeQuery()) {
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{"Student ID", "Student", "Class", "Section", "Lifetime loans", "Active loans"});
            while (result.next()) {
                rows.add(new String[]{result.getString("member_code"), result.getString("full_name"),
                        result.getString("class_name"), result.getString("section"),
                        Integer.toString(result.getInt("loans")), Integer.toString(result.getInt("active"))});
            }
            return rows;
        }
    }

    public List<String[]> auditHistory() throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT happened_at, action, entity_type, entity_id, details FROM audit_log ORDER BY id DESC LIMIT 500");
             ResultSet result = statement.executeQuery()) {
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{"Time", "Action", "Entity", "ID", "Details"});
            while (result.next()) {
                rows.add(new String[]{result.getString(1), result.getString(2), result.getString(3),
                        result.getString(4) == null ? "" : result.getString(4), result.getString(5)});
            }
            return rows;
        }
    }

    private long outstandingFine(Connection connection, LocalDate today) throws SQLException {
        long closedFine;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(SUM(l.fine_paise - COALESCE(p.paid,0)),0)
                FROM loans l LEFT JOIN (
                    SELECT loan_id, SUM(amount_paise) paid FROM fine_payments GROUP BY loan_id
                ) p ON p.loan_id=l.id WHERE l.returned_on IS NOT NULL
                """);
             ResultSet result = statement.executeQuery()) {
            result.next();
            closedFine = result.getLong(1);
        }
        long dailyFine = Long.parseLong(setting(connection, "fine_per_day_paise"));
        long activeFine;
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT due_on FROM loans WHERE returned_on IS NULL AND due_on < ?")) {
            statement.setString(1, today.toString());
            try (ResultSet result = statement.executeQuery()) {
                activeFine = 0;
                while (result.next()) {
                    activeFine = Math.addExact(activeFine,
                            Math.multiplyExact(ChronoUnit.DAYS.between(
                                    LocalDate.parse(result.getString(1)), today), dailyFine));
                }
            }
        }
        return Math.addExact(closedFine, activeFine);
    }

    private List<Loan> recentLoans(Connection connection, LocalDate today) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT l.*, b.title AS book_title,
                       l.student_name_snapshot AS member_name,
                       l.class_snapshot AS member_class,
                       l.section_snapshot AS member_section,
                       CASE WHEN l.returned_on IS NULL AND l.due_on < ?
                            THEN CAST(julianday(?) - julianday(l.due_on) AS INTEGER) *
                                 CAST(COALESCE((SELECT setting_value FROM settings WHERE setting_key='fine_per_day_paise'),'500') AS INTEGER)
                            ELSE l.fine_paise END
                            - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p
                                WHERE p.loan_id=l.id),0) AS outstanding_fine_paise
                FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id
                ORDER BY COALESCE(l.returned_on, l.issued_on) DESC, l.id DESC LIMIT 7
                """)) {
            statement.setString(1, today.toString());
            statement.setString(2, today.toString());
            try (ResultSet result = statement.executeQuery()) {
                List<Loan> loans = new ArrayList<>();
                while (result.next()) loans.add(mapLoan(result));
                return loans;
            }
        }
    }

    private List<DashboardStats.PopularBook> popularBooks(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT b.title, b.author, COUNT(l.id) AS borrow_count
                FROM books b LEFT JOIN loans l ON l.book_id=b.id
                WHERE b.archived=0 GROUP BY b.id ORDER BY borrow_count DESC, b.title COLLATE NOCASE LIMIT 5
                """);
             ResultSet result = statement.executeQuery()) {
            List<DashboardStats.PopularBook> books = new ArrayList<>();
            while (result.next()) {
                books.add(new DashboardStats.PopularBook(
                        result.getString(1), result.getString(2), result.getInt(3)));
            }
            return books;
        }
    }

    private List<DashboardStats.DailyActivity> activityTrend(Connection connection, LocalDate today)
            throws SQLException {
        LocalDate start = today.minusDays(13);
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT day, SUM(issues) AS issues, SUM(returns) AS returns FROM (
                    SELECT issued_on AS day, COUNT(*) AS issues, 0 AS returns
                    FROM loans WHERE issued_on >= ? AND issued_on <= ? GROUP BY issued_on
                    UNION ALL
                    SELECT returned_on AS day, 0 AS issues, COUNT(*) AS returns
                    FROM loans WHERE returned_on >= ? AND returned_on <= ? GROUP BY returned_on
                ) GROUP BY day ORDER BY day
                """)) {
            statement.setString(1, start.toString());
            statement.setString(2, today.toString());
            statement.setString(3, start.toString());
            statement.setString(4, today.toString());
            try (ResultSet result = statement.executeQuery()) {
                java.util.Map<LocalDate, int[]> counts = new java.util.HashMap<>();
                while (result.next()) {
                    counts.put(LocalDate.parse(result.getString("day")),
                            new int[]{result.getInt("issues"), result.getInt("returns")});
                }
                List<DashboardStats.DailyActivity> days = new ArrayList<>();
                for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
                    int[] count = counts.getOrDefault(day, new int[2]);
                    days.add(new DashboardStats.DailyActivity(day, count[0], count[1]));
                }
                return days;
            }
        }
    }

    private String setting(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT setting_value FROM settings WHERE setting_key=?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Required setting is missing: " + key);
                }
                return result.getString(1);
            }
        }
    }

    private void ensureMemberActive(Connection connection, long memberId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT active, class_name, section FROM members WHERE id=?")) {
            statement.setLong(1, memberId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalArgumentException("The selected member no longer exists");
                }
                if (result.getInt(1) != 1) {
                    throw new IllegalStateException("Inactive students cannot borrow books");
                }
                if (result.getString("class_name").isBlank() || result.getString("section").isBlank()) {
                    throw new IllegalStateException("Add the student's class and section before issuing a book");
                }
            }
        }
    }

    private Loan findLoan(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT l.*, b.title AS book_title,
                       l.student_name_snapshot AS member_name,
                       l.class_snapshot AS member_class,
                       l.section_snapshot AS member_section,
                       l.fine_paise - COALESCE((SELECT SUM(p.amount_paise) FROM fine_payments p
                           WHERE p.loan_id=l.id),0) AS outstanding_fine_paise
                FROM loans l JOIN books b ON b.id=l.book_id JOIN members m ON m.id=l.member_id WHERE l.id=?
                """)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalArgumentException("The selected loan no longer exists");
                }
                return mapLoan(result);
            }
        }
    }

    private static Book mapBook(ResultSet result) throws SQLException {
        return new Book(result.getLong("id"), result.getString("isbn"), result.getString("title"),
                result.getString("author"), result.getString("publisher"), result.getString("category"),
                result.getString("shelf"), result.getInt("total_copies"),
                result.getInt("available_copies"), result.getString("cover_path"),
                result.getInt("archived") == 1);
    }

    private static Member mapMember(ResultSet result) throws SQLException {
        return new Member(result.getLong("id"), result.getString("member_code"),
                result.getString("full_name"), result.getString("email"), result.getString("phone"),
                result.getString("student_details"), result.getString("class_name"),
                result.getString("section"), result.getInt("active") == 1,
                result.getInt("active_loans"));
    }

    private static Loan mapLoan(ResultSet result) throws SQLException {
        String returned = result.getString("returned_on");
        return new Loan(result.getLong("id"), result.getLong("book_id"), result.getLong("member_id"),
                result.getString("book_title"), result.getString("member_name"),
                result.getString("member_class"), result.getString("member_section"),
                LocalDate.parse(result.getString("issued_on")), LocalDate.parse(result.getString("due_on")),
                returned == null ? null : LocalDate.parse(returned), result.getLong("fine_paise"),
                result.getLong("outstanding_fine_paise"), result.getInt("renewals"));
    }

    private static void bindBook(PreparedStatement statement, BookDraft book, int start) throws SQLException {
        statement.setString(start, book.isbn());
        statement.setString(start + 1, book.title());
        statement.setString(start + 2, book.author());
        statement.setString(start + 3, book.publisher());
        statement.setString(start + 4, book.category());
        statement.setString(start + 5, book.shelf());
        statement.setInt(start + 6, book.totalCopies());
        statement.setString(start + 7, book.coverPath());
    }

    private static void bindMember(PreparedStatement statement, MemberDraft member, int start) throws SQLException {
        statement.setString(start, member.memberCode());
        statement.setString(start + 1, member.fullName());
        statement.setString(start + 2, member.email());
        statement.setString(start + 3, member.phone());
        statement.setString(start + 4, member.studentDetails());
        statement.setString(start + 5, member.className());
        statement.setString(start + 6, member.section());
    }

    private static void audit(Connection connection, String action, String type, Long id, String details)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO audit_log(action, entity_type, entity_id, details) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, action);
            statement.setString(2, type);
            if (id == null) {
                statement.setNull(3, java.sql.Types.BIGINT);
            } else {
                statement.setLong(3, id);
            }
            statement.setString(4, details);
            statement.executeUpdate();
        }
    }

    private static long insertBook(Connection connection, String isbn, String title, String author,
                                   String publisher, String category, String shelf, int copies)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO books(isbn, title, author, publisher, category, shelf, total_copies)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, isbn);
            statement.setString(2, title);
            statement.setString(3, author);
            statement.setString(4, publisher);
            statement.setString(5, category);
            statement.setString(6, shelf);
            statement.setInt(7, copies);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Demo title creation did not return an ID");
                }
                return keys.getLong(1);
            }
        }
    }

    private static long insertMember(Connection connection, String code, String name,
                                     String email, String details, String className, String section) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO members(member_code, full_name, email, student_details, class_name, section)
                VALUES (?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, code);
            statement.setString(2, name);
            statement.setString(3, email);
            statement.setString(4, details);
            statement.setString(5, className);
            statement.setString(6, section);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Demo member creation did not return an ID");
                }
                return keys.getLong(1);
            }
        }
    }

    private static long insertLoan(Connection connection, long bookId, long memberId,
                                   LocalDate issued, LocalDate due, LocalDate returned, long finePaise)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO loans(book_id, member_id, issued_on, due_on, returned_on, fine_paise,
                    student_name_snapshot, class_snapshot, section_snapshot)
                SELECT ?, ?, ?, ?, ?, ?, full_name, class_name, section FROM members WHERE id=?
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, bookId);
            statement.setLong(2, memberId);
            statement.setString(3, issued.toString());
            statement.setString(4, due.toString());
            if (returned == null) {
                statement.setNull(5, java.sql.Types.VARCHAR);
            } else {
                statement.setString(5, returned.toString());
            }
            statement.setLong(6, finePaise);
            statement.setLong(7, memberId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Demo loan creation did not return an ID");
                }
                return keys.getLong(1);
            }
        }
    }

    private static String money(long paise) {
        return String.format(java.util.Locale.ROOT, "%.2f", paise / 100.0);
    }

    private <T> T transaction(SqlWork<T> work) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T apply(Connection connection) throws SQLException;
    }
}
