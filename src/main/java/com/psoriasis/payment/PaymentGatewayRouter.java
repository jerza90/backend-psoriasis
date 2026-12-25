package com.psoriasis.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves which configured payment gateway should handle a product.
 *
 * Switch gateways via config, no code change needed:
 *   payment.gateway.bm=chip
 *   payment.gateway.en=stripe
 */
@Service
public class PaymentGatewayRouter {

    private final Map<String, PaymentGateway> gateways = new HashMap<>();

    @Value("${payment.gateway.bm:chip}")
    private String bmGatewayId = "chip";

    @Value("${payment.gateway.en:stripe}")
    private String enGatewayId = "stripe";

    public PaymentGatewayRouter(List<PaymentGateway> gatewayList) {
        for (PaymentGateway gateway : gatewayList) {
            gateways.put(normalize(gateway.gatewayId()), gateway);
        }
    }

    public PaymentGateway forProduct(String product) {
        String configuredId = "en".equalsIgnoreCase(product) ? enGatewayId : bmGatewayId;
        return byId(configuredId);
    }

    public PaymentGateway byId(String gatewayId) {
        String key = normalize(gatewayId);
        PaymentGateway gateway = gateways.get(key);
        if (gateway == null) {
            throw new IllegalStateException("Unknown or unregistered payment gateway: " + gatewayId
                    + " (available: " + gateways.keySet() + ")");
        }
        return gateway;
    }

    public Optional<PaymentGateway> findById(String gatewayId) {
        return Optional.ofNullable(gateways.get(normalize(gatewayId)));
    }

    public Collection<PaymentGateway> all() {
        return gateways.values();
    }

    /** Runs reconciliation for every registered gateway and merges the results. */
    public com.psoriasis.dto.response.PaymentReconcileResponseDTO reconcileAll() {
        int total = 0, paid = 0, errors = 0, skippedTests = 0;
        java.util.List<com.psoriasis.dto.response.PaymentReconcileResponseDTO.Item> items = new java.util.ArrayList<>();
        for (PaymentGateway gateway : gateways.values()) {
            com.psoriasis.dto.response.PaymentReconcileResponseDTO result = gateway.reconcilePendingOrders();
            total += result.getTotal();
            paid += result.getPaid();
            errors += result.getErrors();
            skippedTests += result.getSkippedTests();
            if (result.getItems() != null) {
                items.addAll(result.getItems());
            }
        }
        return new com.psoriasis.dto.response.PaymentReconcileResponseDTO(total, paid, errors, skippedTests, items);
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }
}
