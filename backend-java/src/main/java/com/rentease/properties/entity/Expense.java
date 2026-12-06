package com.rentease.properties.entity;

import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;

/**
 * A row of the expenses table: money an owner spent on a property. The financial report
 * subtracts expenses from the rent received.
 *
 * @param amount  in centavos, always above zero
 * @param spentOn the date it was spent (YYYY-MM-DD), never in the future
 */
public record Expense(long id, long propertyId, String category, long amount, String spentOn, String note, String createdAt) {
    public static final List<String[]> CATEGORIES = List.of(
        new String[] {"maintenance", "Maintenance"},
        new String[] {"repairs", "Repairs"},
        new String[] {"utilities", "Utilities"},
        new String[] {"taxes", "Taxes & fees"},
        new String[] {"insurance", "Insurance"},
        new String[] {"salaries", "Salaries & services"},
        new String[] {"cleaning", "Cleaning"},
        new String[] {"other", "Other"});
    public static final Map<String, String> CATEGORY_LABEL = Users.labels(CATEGORIES);

    public static Expense from(Row row) {
        if (row == null) return null;
        return new Expense(row.id(), row.num("property_id"), row.text("category"), row.num("amount"), row.text("spent_on"),
            row.text("note"), row.str("created_at"));
    }

    public String categoryLabel() {
        return CATEGORY_LABEL.get(category);
    }
}
