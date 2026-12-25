package io.orrery.domain;

public record MemberDraft(
        long id,
        String memberCode,
        String fullName,
        String email,
        String phone,
        String studentDetails,
        String className,
        String section) {
}
