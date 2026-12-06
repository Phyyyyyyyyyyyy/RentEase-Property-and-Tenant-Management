package com.rentease.properties.entity;

import java.util.List;

/**
 * An owner's income and expenses between two dates (inclusive). Not stored: it is worked out from
 * the payments and expenses tables each time. Amounts are in centavos.
 *
 * @param totalIncome confirmed payments received
 */
public record FinancialReport(String start, String end, long totalIncome, long totalExpenses, List<PropertyTotals> properties,
        List<CategoryTotal> categories) {

    public long net() {
        return totalIncome - totalExpenses;
    }

    /** One property's line: income, number of payments, expenses. */
    public record PropertyTotals(long id, String name, long income, long payments, long expenses) {
        public long net() {
            return income - expenses;
        }
    }

    /** Total spent in one expense category. */
    public record CategoryTotal(String category, String label, long total) {}

    /** One month of the income-vs-expenses chart ("YYYY-MM"). */
    public record MonthTotals(String month, long income, long expenses) {
        public long net() {
            return income - expenses;
        }
    }

    /** A date range (YYYY-MM-DD, inclusive). */
    public record Period(String start, String end) {}
}
