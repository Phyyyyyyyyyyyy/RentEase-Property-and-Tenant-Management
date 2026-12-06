package com.rentease.payments.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.payments.service.ReceiptService;

/** Official receipts API: GET /api/payments/{payment}/receipt/ for any confirmed payment. See ReceiptService. */
@RestController
public class ReceiptsController {
    private final ReceiptService receipts;

    public ReceiptsController(ReceiptService receipts) {
        this.receipts = receipts;
    }

    @Endpoint(roles = {"tenant", "owner", "manager"})
    @GetMapping("/api/payments/{id}/receipt/")
    public Map<String, Object> receipt(@PathVariable String id, @CurrentUser User user) {
        return Map.of("receipt", receipts.receipt(Ids.parse(id), user));
    }
}
