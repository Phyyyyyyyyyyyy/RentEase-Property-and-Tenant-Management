package com.rentease.properties.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.properties.entity.Expense;
import com.rentease.properties.entity.FinancialReport;
import com.rentease.properties.entity.FinancialReport.CategoryTotal;
import com.rentease.properties.entity.FinancialReport.MonthTotals;
import com.rentease.properties.entity.FinancialReport.Period;
import com.rentease.properties.entity.FinancialReport.PropertyTotals;
import com.rentease.properties.entity.Property;
import com.rentease.properties.repository.ExpenseRepository;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.util.Fmt;

/**
 * Financial reports for owners. Income is rent actually received: confirmed payments, by the date
 * they were paid. Expenses are what the owner recorded. Net = income - expenses.
 */
@Service
public class FinancialReportService {
    private final ExpenseRepository expenses;
    private final PropertyRepository properties;

    public FinancialReportService(ExpenseRepository expenses, PropertyRepository properties) {
        this.expenses = expenses;
        this.properties = properties;
    }

    /** The report's date range from ?start=&end= (default: this month so far). */
    public static Period period(String start, String end) {
        String day = Fmt.today();
        start = Fmt.isValidDate(start) ? start : day.substring(0, 8) + "01";
        end = Fmt.isValidDate(end) ? end : day;
        if (start.compareTo(end) > 0) {
            throw ApiException.formErrors(Map.of("end", List.of("The end date must be on or after the start date.")));
        }
        return new Period(start, end);
    }

    /** "YYYY-MM" for each of the last `count` months, oldest first, ending with the month of `day`. */
    public static List<String> lastMonths(String day, int count) {
        LocalDate first = LocalDate.parse(day).withDayOfMonth(1);
        List<String> months = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) months.add(first.minusMonths(i).toString().substring(0, 7));
        return months;
    }

    /** Income, expenses, and net for the owner's properties in the period. */
    public FinancialReport report(long ownerId, Period period) {
        List<Property> owned = properties.findByOwner(ownerId);
        Map<Long, long[]> byProperty = new LinkedHashMap<>(); // income, payments, expenses
        for (Property p : owned) byProperty.put(p.id(), new long[3]);
        for (Row row : expenses.incomeByProperty(ownerId, period.start(), period.end())) {
            long[] t = byProperty.get(row.num("property_id"));
            t[0] = row.num("total");
            t[1] = row.num("n");
        }
        Map<String, Long> byCategory = new HashMap<>();
        for (Row row : expenses.totalsByPropertyAndCategory(ownerId, period.start(), period.end())) {
            byProperty.get(row.num("property_id"))[2] += row.num("total");
            byCategory.merge(row.str("category"), row.num("total"), Long::sum);
        }
        List<PropertyTotals> rows = new ArrayList<>();
        for (Property p : owned) {
            long[] t = byProperty.get(p.id());
            rows.add(new PropertyTotals(p.id(), p.name(), t[0], t[1], t[2]));
        }
        List<CategoryTotal> categories = Expense.CATEGORIES.stream().filter(c -> byCategory.containsKey(c[0]))
            .map(c -> new CategoryTotal(c[0], c[1], byCategory.get(c[0]))).toList();
        return new FinancialReport(period.start(), period.end(), rows.stream().mapToLong(PropertyTotals::income).sum(),
            rows.stream().mapToLong(PropertyTotals::expenses).sum(), rows, categories);
    }

    /** Income and expenses for each of the owner's last `count` months (this month so far included). */
    public List<MonthTotals> monthlyTotals(long ownerId, int count, String day) {
        List<String> months = lastMonths(day, count);
        String start = months.get(0) + "-01";
        Map<String, Long> income = new HashMap<>();
        for (Row r : expenses.incomeByMonth(ownerId, start, day)) income.put(r.str("month"), r.num("total"));
        Map<String, Long> spent = new HashMap<>();
        for (Row r : expenses.totalsByMonth(ownerId, start, day)) spent.put(r.str("month"), r.num("total"));
        return months.stream().map(m -> new MonthTotals(m, income.getOrDefault(m, 0L), spent.getOrDefault(m, 0L))).toList();
    }

    /** The owner's expenses in the period, oldest first, for the CSV export. */
    public List<Row> expensesForExport(long ownerId, Period period) {
        return expenses.findViewsOldestFirst(ownerId, period.start(), period.end());
    }
}
