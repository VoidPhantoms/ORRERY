CREATE TABLE books (
    id INTEGER PRIMARY KEY,
    isbn TEXT NOT NULL UNIQUE,
    title TEXT NOT NULL,
    author TEXT NOT NULL,
    publisher TEXT NOT NULL DEFAULT '',
    category TEXT NOT NULL DEFAULT '',
    shelf TEXT NOT NULL DEFAULT '',
    total_copies INTEGER NOT NULL CHECK (total_copies > 0),
    cover_path TEXT NOT NULL DEFAULT '',
    archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE members (
    id INTEGER PRIMARY KEY,
    member_code TEXT NOT NULL UNIQUE,
    full_name TEXT NOT NULL,
    email TEXT NOT NULL DEFAULT '',
    phone TEXT NOT NULL DEFAULT '',
    student_details TEXT NOT NULL DEFAULT '',
    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE loans (
    id INTEGER PRIMARY KEY,
    book_id INTEGER NOT NULL REFERENCES books(id) ON DELETE RESTRICT,
    member_id INTEGER NOT NULL REFERENCES members(id) ON DELETE RESTRICT,
    issued_on TEXT NOT NULL,
    due_on TEXT NOT NULL,
    returned_on TEXT,
    fine_paise INTEGER NOT NULL DEFAULT 0 CHECK (fine_paise >= 0),
    renewals INTEGER NOT NULL DEFAULT 0 CHECK (renewals >= 0),
    CHECK (returned_on IS NULL OR returned_on >= issued_on)
);

CREATE INDEX idx_books_title ON books(title COLLATE NOCASE);
CREATE INDEX idx_members_name ON members(full_name COLLATE NOCASE);
CREATE INDEX idx_loans_active ON loans(returned_on, due_on);
CREATE INDEX idx_loans_member ON loans(member_id, issued_on DESC);
CREATE UNIQUE INDEX idx_active_member_book ON loans(member_id, book_id) WHERE returned_on IS NULL;

CREATE TRIGGER books_copy_floor
BEFORE UPDATE OF total_copies ON books
WHEN NEW.total_copies < (
    SELECT COUNT(*) FROM loans WHERE book_id = OLD.id AND returned_on IS NULL
)
BEGIN
    SELECT RAISE(ABORT, 'copy count is lower than active loans');
END;

CREATE TRIGGER loans_issue_guard
BEFORE INSERT ON loans
WHEN (SELECT active FROM members WHERE id = NEW.member_id) <> 1
  OR (SELECT archived FROM books WHERE id = NEW.book_id) <> 0
  OR (SELECT COUNT(*) FROM loans WHERE book_id = NEW.book_id AND returned_on IS NULL)
     >= (SELECT total_copies FROM books WHERE id = NEW.book_id)
BEGIN
    SELECT RAISE(ABORT, 'member or book is unavailable for issue');
END;

CREATE TRIGGER loans_return_once
BEFORE UPDATE OF returned_on ON loans
WHEN OLD.returned_on IS NOT NULL AND NEW.returned_on IS NOT OLD.returned_on
BEGIN
    SELECT RAISE(ABORT, 'returned loans cannot be reopened');
END;

CREATE TABLE fine_payments (
    id INTEGER PRIMARY KEY,
    loan_id INTEGER NOT NULL REFERENCES loans(id) ON DELETE RESTRICT,
    amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
    paid_on TEXT NOT NULL,
    note TEXT NOT NULL DEFAULT ''
);

CREATE TRIGGER fine_payment_limit
BEFORE INSERT ON fine_payments
WHEN (SELECT returned_on FROM loans WHERE id = NEW.loan_id) IS NULL
  OR NEW.amount_paise + COALESCE((
      SELECT SUM(amount_paise) FROM fine_payments WHERE loan_id = NEW.loan_id
  ), 0) > (SELECT fine_paise FROM loans WHERE id = NEW.loan_id)
BEGIN
    SELECT RAISE(ABORT, 'payment exceeds a returned loan fine');
END;

CREATE TABLE settings (
    setting_key TEXT PRIMARY KEY,
    setting_value TEXT NOT NULL
);
INSERT INTO settings(setting_key, setting_value) VALUES
    ('loan_days', '14'),
    ('fine_per_day_paise', '500'),
    ('max_renewals', '1'),
    ('theme', 'dark');

CREATE TABLE audit_log (
    id INTEGER PRIMARY KEY,
    happened_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    action TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id INTEGER,
    details TEXT NOT NULL DEFAULT ''
);
