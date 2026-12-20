package io.orrery.domain;

public record BookDraft(
        long id,
        String isbn,
        String title,
        String author,
        String publisher,
        String category,
        String shelf,
        int totalCopies,
        String coverPath) {
}
