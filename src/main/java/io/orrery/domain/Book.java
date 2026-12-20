package io.orrery.domain;

public record Book(
        long id,
        String isbn,
        String title,
        String author,
        String publisher,
        String category,
        String shelf,
        int totalCopies,
        int availableCopies,
        String coverPath,
        boolean archived) {
}
