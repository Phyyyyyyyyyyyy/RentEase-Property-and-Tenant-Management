package com.rentease.payments.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.payments.service.WalletService;
import com.rentease.util.Fmt;

/** Sandbox wallet API: balance and history, top-ups, paying rent and utility bills. HTTP only; the rules are in WalletService. */
@RestController
public class WalletController {
    private final WalletService wallets;

    public WalletController(WalletService wallets) {
        this.wallets = wallets;
    }

    @Endpoint(roles = {"tenant", "owner"})
    @GetMapping("/api/wallet/")
    public Map<String, Object> wallet(@CurrentUser User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("balance", Fmt.money(wallets.balance(user.id())));
        result.put("sandbox", true);
        result.put("history", wallets.history(user.id()).stream().map(PaymentJson::transaction).toList());
        return result;
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/wallet/top-ups/")
    public Map<String, Object> topUp(@CurrentUser User user, RequestData body) {
        WalletService.TopUp done = wallets.topUp(user, body.form());
        return Map.of("message", "Sandbox top-up of " + Fmt.peso(done.amount()) + " completed.", "reference", done.reference());
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/wallet/rent/{id}/pay/")
    public Map<String, Object> payRent(@PathVariable String id, @CurrentUser User user, RequestData body) {
        wallets.payRent(Ids.parse(id), user, body.form());
        return Map.of("message", "Rent paid from your wallet. Your owner has been notified.");
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/wallet/tenancy/{id}/charges/pay/")
    public Map<String, Object> payTenantCharge(@PathVariable String id, @CurrentUser User user, RequestData body) {
        String category = wallets.payTenantCharge(Ids.parse(id), user, body.form());
        return Map.of("message", category + " payment completed from your wallet. Your owner has been notified.");
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/wallet/utilities/{id}/pay/")
    public Map<String, Object> payUtility(@PathVariable String id, @CurrentUser User user) {
        wallets.payUtilityBill(Ids.parse(id), user);
        return Map.of("message", "Utility bill paid from your wallet. Your owner has been notified.");
    }

    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/payments/tenancy/{id}/utilities/")
    public Map<String, Object> createUtilityBill(@PathVariable String id, @CurrentUser User user, RequestData body) {
        long billId = wallets.createUtilityBill(Ids.parse(id), user, body.form());
        return Map.of("message", "Utility bill added and tenant notified.", "id", billId);
    }
}
