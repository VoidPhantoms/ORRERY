package io.orrery.domain;

import java.time.LocalDate;

public record Loan(
        long id,
        long bookId,
        long memberId,
        String bookTitle,
        String memberName,
        String memberClass,
        String memberSection,
        LocalDate issuedOn,
        LocalDate dueOn,
        LocalDate returnedOn,
        long finePaise,
        long outstandingFinePaise,
        int renewals) {
    public boolean active() {
        return returnedOn == null;
    }

    public boolean overdue(LocalDate today) {
        return active() && dueOn.isBefore(today);
    }
}
