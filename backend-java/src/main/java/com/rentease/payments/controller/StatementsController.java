package com.rentease.payments.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.payments.service.StatementService;
import com.rentease.util.Csv;

/** Statement of account API: as JSON, or as a CSV download. The statement is built in StatementService. */
@RestController
public class StatementsController {
    private final StatementService statements;

    public StatementsController(StatementService statements) {
        this.statements = statements;
    }

    @Endpoint(roles = {"tenant", "owner", "manager"})
    @GetMapping("/api/payments/{id}/statement/")
    public Map<String, Object> statement(@PathVariable String id, @CurrentUser User user) {
        return Map.of("statement", statements.buildStatement(statements.visibleTenancy(Ids.parse(id), user)));
    }

    @SuppressWarnings("unchecked")
    @Endpoint(roles = {"tenant", "owner", "manager"})
    @GetMapping("/api/payments/{id}/statement/export/")
    public ResponseEntity<byte[]> export(@PathVariable String id, @CurrentUser User user) {
        Map<String, Object> s = statements.buildStatement(statements.visibleTenancy(Ids.parse(id), user));
        Map<String, Object> l = (Map<String, Object>) s.get("lease");
        Map<String, Object> to = (Map<String, Object>) s.get("to");
        Map<String, Object> property = (Map<String, Object>) s.get("property");
        Map<String, Object> totals = (Map<String, Object>) s.get("totals");
        boolean rentToOwn = (Boolean) s.get("is_rent_to_own");

        List<List<Object>> lines = new ArrayList<>();
        lines.add(List.of("Statement of Account"));
        lines.add(List.of());
        lines.add(List.of("Date", "As of " + s.get("as_of")));
        lines.add(List.of("To", to.get("full_name") + " (" + to.get("email") + ")"));
        lines.add(List.of("Re", s.get("unit") + ", " + property.get("name") + ", " + property.get("address") + ", " + property.get("city")));
        if (l != null) {
            lines.add(List.of("Type", l.get("type_display")));
            if (rentToOwn) {
                lines.add(List.of("Term", l.get("term_years") + " yrs / Rent to Own"));
                lines.add(Csv.row("Contract price (PHP)", l.get("contract_price")));
                lines.add(List.of("Interest rate", l.get("interest_rate") == null ? "" : l.get("interest_rate") + "% per annum"));
                lines.add(Csv.row("Reservation fee (PHP)", l.get("reservation_fee")));
            }
            lines.add(List.of("Payment terms", l.get("payment_terms") + ", PHP " + l.get("amount_per_payment") + " per payment"));
            lines.add(List.of("Lease", l.get("start_date") + " to " + l.get("end_date") + " (" + l.get("status_display") + ")"));
        }
        lines.add(List.of());
        lines.add(List.of("No.", "Payment", "Date", "Amount (PHP)", "Mode of payment", "Reference no.", "Note"));
        for (Map<String, Object> p : (List<Map<String, Object>>) s.get("payments")) {
            lines.add(Csv.row(p.get("no"), p.get("description"), p.get("date"), p.get("amount"), p.get("mode"),
                p.get("reference_number"), p.get("note")));
        }
        lines.add(List.of());
        lines.add(Csv.row("Total paid (PHP)", totals.get("total_paid")));
        if (rentToOwn) {
            lines.add(Csv.row("Remaining balance (PHP)", totals.get("remaining_balance")));
            lines.add(List.of("Paid so far", totals.get("percent_paid") + "%"));
        }
        lines.add(Csv.row("Balance due now (PHP)", totals.get("balance_due")));

        String safeName = (property.get("name") + "-" + s.get("unit")).replaceAll("[^\\w-]+", "-");
        if (safeName.length() > 60) safeName = safeName.substring(0, 60);
        return Csv.download(lines, "statement-" + safeName + "-" + s.get("as_of") + ".csv");
    }
}
