-- Structured school placement on student records and an issue-time identity snapshot.
ALTER TABLE members ADD COLUMN class_name TEXT NOT NULL DEFAULT '';
ALTER TABLE members ADD COLUMN section TEXT NOT NULL DEFAULT '';

ALTER TABLE loans ADD COLUMN student_name_snapshot TEXT NOT NULL DEFAULT '';
ALTER TABLE loans ADD COLUMN class_snapshot TEXT NOT NULL DEFAULT '';
ALTER TABLE loans ADD COLUMN section_snapshot TEXT NOT NULL DEFAULT '';

-- Preserve existing history. Backfill names, but never invent historical class or section data.
UPDATE loans
SET student_name_snapshot = COALESCE((SELECT full_name FROM members WHERE members.id = loans.member_id), ''),
    class_snapshot = COALESCE((SELECT class_name FROM members WHERE members.id = loans.member_id), ''),
    section_snapshot = COALESCE((SELECT section FROM members WHERE members.id = loans.member_id), '');

CREATE INDEX IF NOT EXISTS idx_members_class_section ON members(class_name, section);
