package io.orrery.domain;

public record Member(
        long id,
        String memberCode,
        String fullName,
        String email,
        String phone,
        String studentDetails,
        boolean active,
        int activeLoans) {
}
