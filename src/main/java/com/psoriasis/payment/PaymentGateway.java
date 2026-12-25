package com.psoriasis.payment;

import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.model.PaymentOrder;

import java.util.Optional;

/**
 * Abstraction implemented by every payment gateway (CHIP, Stripe, ...).
 *
 * Adding a new gateway:
 *   1. Implement this interface as a Spring @Component.
 *   2. Add its config properties to application.properties.
 *   3. Point payment.gateway.bm / payment.gateway.en at its {@link #gatewayId()}.
 */
public interface PaymentGateway {

    /** Stable identifier stored in payment_orders.payment_method, e.g. "CHIP". */
    String gatewayId();

    /** Creates a payment and returns the URL the customer should be redirected to. */
    String createCheckout(PaymentCheckoutRequest request) throws Exception;

    /** Re-fetches payment state from the gateway and updates the stored order. */
    PaymentOrder syncOrderStatus(String gatewayReference, boolean deliverEmail) throws Exception;

    /** Looks up the local order by the gateway's reference (billcode / purchase id / session id). */
    Optional<PaymentOrder> findOrderByReference(String gatewayReference);

    /** Reconciles all pending (unpaid) orders belonging to this gateway. */
    PaymentReconcileResponseDTO reconcilePendingOrders();

    /** Handles an asynchronous gateway callback/webhook. */
    void handleCallback(PaymentCallbackRequest callback) throws Exception;
}
