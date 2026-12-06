package com.rentease.properties.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.db.Row;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.Query;
import com.rentease.http.RequestData;
import com.rentease.properties.entity.Expense;
import com.rentease.properties.entity.FinancialReport.Period;
import com.rentease.properties.service.ExpenseService;
import com.rentease.properties.service.FinancialReportService;
import com.rentease.util.Fmt;

import jakarta.servlet.http.HttpServletRequest;

/** Expenses API for owners (list, add, delete). HTTP only; the rules are in ExpenseService. */
@RestController
@Endpoint(roles = "owner")
public class ExpensesController {
    private final ExpenseService expenses;

    public ExpensesController(ExpenseService expenses) {
        this.expenses = expenses;
    }

    @GetMapping("/api/owner/expenses/")
    public Map<String, Object> list(@CurrentUser User user, HttpServletRequest req) {
        Period p = FinancialReportService.period(Query.text(req, "start"), Query.text(req, "end"));
        List<Row> found = expenses.list(user, p, Query.text(req, "property"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("start", p.start());
        result.put("end", p.end());
        result.put("expenses", found.stream().map(PropertyJson::expense).toList());
        result.put("total", Fmt.money(found.stream().mapToLong(e -> e.num("amount")).sum()));
        result.put("categories", PropertyJson.choices(Expense.CATEGORIES));
        return result;
    }

    @PostMapping("/api/owner/expenses/")
    public ResponseEntity<Map<String, Object>> add(@CurrentUser User user, RequestData body) {
        return ResponseEntity.status(201).body(Map.of("message", expenses.add(user, body.form())));
    }

    @DeleteMapping("/api/owner/expenses/{id}/")
    public Map<String, Object> delete(@PathVariable String id, @CurrentUser User user) {
        return Map.of("message", expenses.delete(Ids.parse(id), user));
    }
}
