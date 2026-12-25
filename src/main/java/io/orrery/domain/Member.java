package io.orrery.domain;

public record Member(
        long id,
        String memberCode,
        String fullName,
        String email,
        String phone,
        String studentDetails,
        String className,
        String section,
        boolean active,
        int activeLoans) {
}
