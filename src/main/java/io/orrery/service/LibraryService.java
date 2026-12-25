package io.orrery.service;

import io.orrery.db.LibraryRepository;
import io.orrery.db.SqliteDatabase;
import io.orrery.domain.Book;
import io.orrery.domain.BookDraft;
import io.orrery.domain.DashboardStats;
import io.orrery.domain.Loan;
import io.orrery.domain.Member;
import io.orrery.domain.MemberDraft;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class LibraryService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern ISBN_CHARS = Pattern.compile("^[0-9Xx-]+$");
    private final LibraryRepository repository;
    private final SqliteDatabase database;
    private final Clock clock;

    public LibraryService(SqliteDatabase database) {
        this(database, Clock.systemDefaultZone());
    }

    public LibraryService(SqliteDatabase database, Clock clock) {
        this.database = database;
        this.repository = new LibraryRepository(database);
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public List<Book> books(String query, String category, boolean includeArchived, String sort)
            throws SQLException {
        return repository.findBooks(clean(query), clean(category), includeArchived, sort);
    }

    public List<String> categories() throws SQLException {
        return repository.categories();
    }

    public void saveBook(BookDraft draft) throws SQLException {
        String isbn = clean(draft.isbn()).replaceAll("\\s+", "");
        if (!validIsbn(isbn)) {
            throw new IllegalArgumentException("Enter a valid ISBN-10 or ISBN-13");
        }
        String title = required(draft.title(), "Title");
        String author = required(draft.author(), "Author");
        if (draft.totalCopies() < 1 || draft.totalCopies() > 100_000) {
            throw new IllegalArgumentException("Copy count must be between 1 and 100,000");
        }
        String cover = clean(draft.coverPath());
        if (!cover.isEmpty()) {
            Path image = Path.of(cover);
            String name = image.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (!Files.isRegularFile(image) || !name.matches(".*\\.(png|jpe?g|gif|webp)$")) {
                throw new IllegalArgumentException("Choose an existing PNG, JPEG, GIF, or WebP cover image");
            }
        }
        if (draft.id() > 0) {
            List<Book> existing = repository.findBooks("", "", true, "Title");
            Book selected = existing.stream().filter(book -> book.id() == draft.id()).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("The selected book no longer exists"));
            int borrowed = selected.totalCopies() - selected.availableCopies();
            if (draft.totalCopies() < borrowed) {
                throw new IllegalArgumentException("Copy count cannot be lower than the number currently on loan");
            }
        }
        repository.saveBook(new BookDraft(draft.id(), isbn, title, author, clean(draft.publisher()),
                clean(draft.category()), clean(draft.shelf()), draft.totalCopies(), cover));
    }

    public void archiveBook(long id, boolean archived) throws SQLException {
        repository.archiveBook(id, archived);
    }

    public void deleteBook(long id) throws SQLException {
        repository.deleteBook(id);
    }

    public List<Member> members(String query, boolean includeInactive) throws SQLException {
        return repository.findMembers(clean(query), includeInactive);
    }

    public void saveMember(MemberDraft draft) throws SQLException {
        String code = required(draft.memberCode(), "Member ID").toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z0-9][A-Z0-9._-]{1,39}")) {
            throw new IllegalArgumentException("Member ID must be 2–40 letters, numbers, dots, underscores, or hyphens");
        }
        String name = required(draft.fullName(), "Full name");
        String className = required(draft.className(), "Class");
        String section = required(draft.section(), "Section");
        if (className.length() > 40 || section.length() > 40) {
            throw new IllegalArgumentException("Class and section must each be 40 characters or fewer");
        }
        String email = clean(draft.email());
        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) {
            throw new IllegalArgumentException("Enter a valid email address");
        }
        if (email.length() > 254 || clean(draft.phone()).length() > 40 ||
                clean(draft.studentDetails()).length() > 500) {
            throw new IllegalArgumentException("Member details exceed the allowed length");
        }
        repository.saveMember(new MemberDraft(draft.id(), code, name, email,
                clean(draft.phone()), clean(draft.studentDetails()), className, section));
    }

    public void setMemberActive(long id, boolean active) throws SQLException {
        repository.setMemberActive(id, active);
    }

    public void deleteMember(long id) throws SQLException {
        repository.deleteMember(id);
    }

    public Loan issue(long bookId, long memberId) throws SQLException {
        return repository.issue(bookId, memberId, today());
    }

    public Loan returnLoan(long loanId) throws SQLException {
        return repository.returnLoan(loanId, today());
    }

    public Loan renewLoan(long loanId) throws SQLException {
        return repository.renewLoan(loanId, today());
    }

    public List<Loan> loans(String filter, String query) throws SQLException {
        return repository.findLoans(filter, clean(query), today());
    }

    public List<Loan> memberLoans(long memberId) throws SQLException {
        return repository.findLoansForMember(memberId, today());
    }

    public DashboardStats dashboard() throws SQLException {
        return repository.dashboard(today());
    }

    public Map<String, String> settings() throws SQLException {
        return repository.settings();
    }

    public void saveSettings(int loanDays, String fineRupees, int maxRenewals, String theme)
            throws SQLException {
        saveSettings(loanDays, fineRupees, maxRenewals, theme, "crimson");
    }

    public void saveSettings(int loanDays, String fineRupees, int maxRenewals, String theme, String accent)
            throws SQLException {
        if (loanDays < 1 || loanDays > 365) {
            throw new IllegalArgumentException("Loan period must be between 1 and 365 days");
        }
        if (maxRenewals < 0 || maxRenewals > 10) {
            throw new IllegalArgumentException("Renewal limit must be between 0 and 10");
        }
        BigDecimal rupees;
        try {
            rupees = new BigDecimal(fineRupees.trim()).setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IllegalArgumentException("Enter a fine rate with up to two decimal places", exception);
        }
        if (rupees.signum() < 0 || rupees.compareTo(new BigDecimal("10000")) > 0) {
            throw new IllegalArgumentException("Fine rate must be between ₹0 and ₹10,000 per day");
        }
        if (!"dark".equals(theme) && !"light".equals(theme)) {
            throw new IllegalArgumentException("Choose a supported appearance");
        }
        if (!List.of("crimson", "teal", "cyan", "amber", "rose").contains(accent)) {
            throw new IllegalArgumentException("Choose a supported accent colour");
        }
        long paise = rupees.movePointRight(2).longValueExact();
        repository.saveSettings(loanDays, paise, maxRenewals, theme, accent);
    }

    public void seedDemoData() throws SQLException {
        repository.seedDemoData(today());
    }

    public long payFine(long loanId, String amountRupees, String note) throws SQLException {
        BigDecimal amount;
        try {
            amount = new BigDecimal(amountRupees.trim()).setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException exception) {
            throw new IllegalArgumentException("Enter a payment with up to two decimal places", exception);
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Payment must be greater than ₹0");
        }
        return repository.payFine(loanId, amount.movePointRight(2).longValueExact(), today(), clean(note));
    }

    public long outstandingFine(long loanId) throws SQLException {
        return repository.outstandingFineForLoan(loanId);
    }

    public List<String[]> report(String type) throws SQLException {
        return switch (type) {
            case "Inventory" -> repository.inventoryReport();
            case "Overdue" -> repository.loanReport(today(), "Overdue");
            case "Borrowing" -> repository.loanReport(today(), "All");
            case "Fines" -> repository.fineReport(today());
            case "Member activity" -> repository.memberActivityReport(today());
            case "Audit history" -> repository.auditHistory();
            default -> throw new IllegalArgumentException("Unknown report type");
        };
    }

    public void backup(Path destination) throws SQLException, IOException {
        database.backupTo(destination);
    }

    public void restore(Path source) throws SQLException, IOException {
        database.restoreFrom(source);
    }

    private static boolean validIsbn(String isbn) {
        if (!ISBN_CHARS.matcher(isbn).matches()) {
            return false;
        }
        String digits = isbn.replace("-", "").toUpperCase(java.util.Locale.ROOT);
        if (digits.length() == 10) {
            int sum = 0;
            for (int i = 0; i < 10; i++) {
                int value = i == 9 && digits.charAt(i) == 'X' ? 10 :
                        Character.isDigit(digits.charAt(i)) ? digits.charAt(i) - '0' : -1;
                if (value < 0) {
                    return false;
                }
                sum += value * (10 - i);
            }
            return sum % 11 == 0;
        }
        if (digits.length() == 13 && digits.chars().allMatch(Character::isDigit)) {
            int sum = 0;
            for (int i = 0; i < 12; i++) {
                sum += (digits.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
            }
            return (10 - sum % 10) % 10 == digits.charAt(12) - '0';
        }
        return false;
    }

    private static String required(String value, String label) {
        String result = clean(value);
        if (result.isEmpty()) {
            throw new IllegalArgumentException(label + " is required");
        }
        if (result.length() > 300) {
            throw new IllegalArgumentException(label + " must be 300 characters or fewer");
        }
        return result;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
