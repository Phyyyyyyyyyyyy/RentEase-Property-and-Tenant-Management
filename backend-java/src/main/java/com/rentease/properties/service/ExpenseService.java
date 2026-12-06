package com.rentease.properties.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.properties.entity.Expense;
import com.rentease.properties.entity.FinancialReport.Period;
import com.rentease.properties.entity.Property;
import com.rentease.properties.repository.ExpenseRepository;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.util.Fmt;

/** Expenses: what an owner spent on each property. Owners only see and change their own. */
@Service
public class ExpenseService {
    private final ExpenseRepository expenses;
    private final PropertyRepository properties;

    public ExpenseService(ExpenseRepository expenses, PropertyRepository properties) {
        this.expenses = expenses;
        this.properties = properties;
    }

    /** A whole number from text of digits only, or -1 (matches nothing) when it's too big. */
    static long digits(String text) {
        return text.length() <= 18 ? Long.parseLong(text) : -1;
    }

    /**
     * The owner's expenses in a period, newest first. `propertyFilter` is the ?property= text:
     * digits filter to that property, anything else shows all.
     */
    public List<Row> list(User user, Period period, String propertyFilter) {
        Long propertyId = propertyFilter.matches("\\d+") ? digits(propertyFilter) : null;
        return expenses.findViews(user.id(), period.start(), period.end(), propertyId);
    }

    /** Records an expense. Returns the message to show. */
    public String add(User user, Form form) {
        String propertyId = form.text("property");
        String category = form.choice("category", Expense.CATEGORIES);
        Long amount = form.money("amount", true, 1);
        String spentOn = form.date("spent_on");
        String note = form.optionalText("note", 255);
        Property prop = null;
        if (!propertyId.isEmpty()) {
            // Only the owner's own properties can be chosen.
            if (propertyId.matches("\\d+")) prop = properties.findOwned(digits(propertyId), user.id()).orElse(null);
            if (prop == null) form.error("property", PropertyService.INVALID_CHOICE);
        }
        if (spentOn != null && spentOn.compareTo(Fmt.today()) > 0) form.error("spent_on", "The expense date cannot be in the future.");
        form.check();
        expenses.insert(prop.id(), category, amount, spentOn, note, Fmt.nowIso());
        return Expense.CATEGORY_LABEL.get(category) + " expense of " + Fmt.peso(amount) + " recorded for " + prop.name() + ".";
    }

    /** Deletes one of the owner's expenses. Returns the message to show. */
    public String delete(long id, User user) {
        Expense expense = expenses.findOwned(id, user.id()).orElseThrow(ApiException::notFound);
        expenses.delete(expense.id());
        return "Expense of " + Fmt.peso(expense.amount()) + " deleted.";
    }
}
