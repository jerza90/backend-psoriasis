package com.psoriasis.payment;

import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.model.PaymentOrder;
import com.psoriasis.repository.PaymentOrderRepository;
import com.psoriasis.service.CheckoutService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class StripePaymentGateway implements PaymentGateway {

    public static final String GATEWAY_ID = "STRIPE";

    private final CheckoutService checkoutService;
    private final PaymentOrderRepository orderRepository;

    public StripePaymentGateway(CheckoutService checkoutService, PaymentOrderRepository orderRepository) {
        this.checkoutService = checkoutService;
        this.orderRepository = orderRepository;
    }

    @Override
    public String gatewayId() {
        return GATEWAY_ID;
    }

    @Override
    public String createCheckout(PaymentCheckoutRequest request) throws Exception {
        return checkoutService.createCheckoutSession(
                request.fullName(),
                request.email(),
                request.phone(),
                request.product(),
                request.referralCode()
        );
    }

    @Override
    public PaymentOrder syncOrderStatus(String gatewayReference, boolean deliverEmail) throws Exception {
        if (deliverEmail) {
            checkoutService.handlePaymentSuccess(gatewayReference);
        }
        return orderRepository.findByStripeSessionId(gatewayReference)
                .orElseThrow(() -> new RuntimeException("Order not found: " + gatewayReference));
    }

    @Override
    public Optional<PaymentOrder> findOrderByReference(String gatewayReference) {
        return orderRepository.findByStripeSessionId(gatewayReference);
    }

    @Override
    public PaymentReconcileResponseDTO reconcilePendingOrders() {
        // Stripe payments are reconciled by signed webhooks (/api/webhooks/stripe).
        return new PaymentReconcileResponseDTO(0, 0, 0, 0, List.of());
    }

    @Override
    public void handleCallback(PaymentCallbackRequest callback) {
        throw new UnsupportedOperationException("Stripe webhooks are handled by /api/webhooks/stripe");
    }
}
