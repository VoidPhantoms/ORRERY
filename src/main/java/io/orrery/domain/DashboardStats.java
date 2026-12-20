package io.orrery.domain;

import java.util.List;

public record DashboardStats(
        int titles,
        int availableCopies,
        int totalCopies,
        int activeBorrowers,
        int overdueLoans,
        long outstandingFinePaise,
        List<Loan> recentActivity,
        List<PopularBook> popularBooks,
        List<DailyActivity> activityTrend) {
    public record PopularBook(String title, String author, int borrowCount) {}
    public record DailyActivity(java.time.LocalDate date, int issues, int returns) {}
}
