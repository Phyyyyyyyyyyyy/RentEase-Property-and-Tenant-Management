package com.rentease.properties.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.db.Row;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Query;
import com.rentease.properties.entity.Expense;
import com.rentease.properties.entity.FinancialReport;
import com.rentease.properties.entity.FinancialReport.Period;
import com.rentease.properties.entity.FinancialReport.PropertyTotals;
import com.rentease.properties.service.FinancialReportService;
import com.rentease.util.Csv;
import com.rentease.util.Fmt;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Financial reports API for owners: income vs expenses for a date range, the monthly chart, and
 * the CSV download. HTTP only; the numbers are worked out in FinancialReportService.
 */
@RestController
@Endpoint(roles = "owner")
public class FinancialReportsController {
    private final FinancialReportService reports;

    public FinancialReportsController(FinancialReportService reports) {
        this.reports = reports;
    }

    /** The report's date range from ?start=&end= (default: curr/this month so far). */
    private static Period period(HttpServletRequest req) {
        return FinancialReportService.period(Query.text(req, "start"), Query.text(req, "end"));
    }

    @GetMapping("/api/owner/reports/")
    public Map<String, Object> report(@CurrentUser User user, HttpServletRequest req) {
        FinancialReport r = reports.report(user.id(), period(req));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("start", r.start());
        result.put("end", r.end());
        result.put("total_income", Fmt.money(r.totalIncome()));
        result.put("total_expenses", Fmt.money(r.totalExpenses()));
        result.put("net", Fmt.money(r.net()));
        result.put("properties", r.properties().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            m.put("name", p.name());
            m.put("income", Fmt.money(p.income()));
            m.put("payments", p.payments());
            m.put("expenses", Fmt.money(p.expenses()));
            m.put("net", Fmt.money(p.net()));
            return m;
        }).toList());
        result.put("categories", r.categories().stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("category", c.category());
            m.put("label", c.label());
            m.put("total", Fmt.money(c.total()));
            return m;
        }).toList());
        result.put("today", Fmt.today());
        return result;
    }

    @GetMapping("/api/owner/reports/monthly/")
    public Map<String, Object> monthly(@CurrentUser User user, HttpServletRequest req) {
        // 6 or 12 months (the default).
        String requested = Query.text(req, "months").strip();
        int count = 12;
        try {
            if (!requested.isEmpty() && Double.parseDouble(requested) == 6) count = 6;
        } catch (NumberFormatException notNumber) {
            // not a number: the default
        }
        List<Map<String, Object>> months = reports.monthlyTotals(user.id(), count, Fmt.today()).stream().map(m -> {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("month", m.month());
            data.put("income", Fmt.money(m.income()));
            data.put("expenses", Fmt.money(m.expenses()));
            data.put("net", Fmt.money(m.net()));
            return data;
        }).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("months", months);
        result.put("today", Fmt.today());
        return result;
    }

    /** The report as a CSV file (opens in Excel or Google Sheets). */
    @GetMapping("/api/owner/reports/export/")
    public ResponseEntity<byte[]> export(@CurrentUser User user, HttpServletRequest req) {
        Period period = period(req);
        FinancialReport r = reports.report(user.id(), period);
        List<Row> expenses = reports.expensesForExport(user.id(), period);
        List<List<Object>> lines = new ArrayList<>();
        lines.add(Csv.row("RentEase financial report", r.start() + " to " + r.end()));
        lines.add(List.of());
        lines.add(Csv.row("Property", "Payments received (PHP)", "Payments", "Expenses (PHP)", "Net (PHP)"));
        for (PropertyTotals p : r.properties()) {
            lines.add(Csv.row(p.name(), Fmt.money(p.income()), p.payments(), Fmt.money(p.expenses()), Fmt.money(p.net())));
        }
        lines.add(Csv.row("Total", Fmt.money(r.totalIncome()), r.properties().stream().mapToLong(PropertyTotals::payments).sum(),
            Fmt.money(r.totalExpenses()), Fmt.money(r.net())));
        lines.add(List.of());
        lines.add(Csv.row("Expenses"));
        lines.add(Csv.row("Date", "Property", "Category", "Amount (PHP)", "Note"));
        for (Row e : expenses) {
            lines.add(Csv.row(e.get("spent_on"), e.get("property_name"), Expense.CATEGORY_LABEL.get(e.str("category")),
                Fmt.money(e.lng("amount")), e.get("note")));
        }
        return Csv.download(lines, "rentease-report-" + r.start() + "-to-" + r.end() + ".csv");
    }
}
