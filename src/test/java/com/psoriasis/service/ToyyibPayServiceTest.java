package com.psoriasis.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ToyyibPayServiceTest {

    @Test
    void selectsSuccessfulTransactionInsteadOfFirstFailedTransaction() {
        Map<String, Object> failed = transaction("4", "TP-failed", "29-11-2026 13:45:30");
        Map<String, Object> successful = transaction("1", "TP-success", "29-11-2026 13:47:41");

        Map<String, Object> selected = ToyyibPayService.selectSuccessfulTransaction(List.of(failed, successful));

        assertEquals("TP-success", selected.get("billpaymentInvoiceNo"));
    }

    @Test
    void selectsLatestSuccessfulTransactionWhenSeveralExist() {
        Map<String, Object> earlier = transaction("1", "TP-earlier", "29-11-2026 13:47:41");
        Map<String, Object> latest = transaction("1", "TP-latest", "29-11-2026 13:49:00");

        Map<String, Object> selected = ToyyibPayService.selectSuccessfulTransaction(List.of(latest, earlier));

        assertEquals("TP-latest", selected.get("billpaymentInvoiceNo"));
    }

    @Test
    void returnsNullWhenNoSuccessfulTransactionExists() {
        Map<String, Object> failed = transaction("4", "TP-failed", "29-11-2026 13:45:30");

        assertNull(ToyyibPayService.selectSuccessfulTransaction(List.of(failed)));
    }

    private Map<String, Object> transaction(String status, String invoice, String date) {
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("billpaymentStatus", status);
        transaction.put("billpaymentInvoiceNo", invoice);
        transaction.put("billPaymentDate", date);
        return transaction;
    }
}
