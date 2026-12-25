package com.psoriasis.payment;

import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.model.PaymentOrder;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaymentGatewayRouterTest {

    @Test
    void routesProductToConfiguredGatewayAndCanBeSwitchedByConfig() {
        PaymentGateway chip = stubGateway("CHIP");
        PaymentGateway stripe = stubGateway("STRIPE");
        PaymentGatewayRouter router = new PaymentGatewayRouter(List.of(chip, stripe));
        ReflectionTestUtils.setField(router, "bmGatewayId", "chip");
        ReflectionTestUtils.setField(router, "enGatewayId", "stripe");

        assertSame(chip, router.forProduct("bm"));
        assertSame(stripe, router.forProduct("en"));
        assertSame(chip, router.byId("CHIP"));

        ReflectionTestUtils.setField(router, "bmGatewayId", "stripe");
        assertSame(stripe, router.forProduct("bm"));
    }

    @Test
    void unknownGatewayThrows() {
        PaymentGatewayRouter router = new PaymentGatewayRouter(List.of(stubGateway("CHIP")));
        assertThrows(IllegalStateException.class, () -> router.byId("nonexistent"));
    }

    @Test
    void reconcileAllMergesGatewayResults() {
        PaymentGateway first = stubGateway("CHIP");
        PaymentGateway second = stubGateway("STRIPE");
        when(first.reconcilePendingOrders()).thenReturn(new PaymentReconcileResponseDTO(2, 1, 0, 0, List.of()));
        when(second.reconcilePendingOrders()).thenReturn(new PaymentReconcileResponseDTO(3, 2, 1, 0, List.of()));
        PaymentGatewayRouter router = new PaymentGatewayRouter(List.of(first, second));

        PaymentReconcileResponseDTO result = router.reconcileAll();

        assertEquals(5, result.getTotal());
        assertEquals(3, result.getPaid());
        assertEquals(1, result.getErrors());
    }

    private PaymentGateway stubGateway(String id) {
        StubGateway gateway = mock(StubGateway.class);
        when(gateway.gatewayId()).thenReturn(id);
        return gateway;
    }

    static class StubGateway implements PaymentGateway {
        private final String id;

        StubGateway(String id) {
            this.id = id;
        }

        @Override public String gatewayId() { return id; }
        @Override public String createCheckout(PaymentCheckoutRequest request) { return "url"; }
        @Override public PaymentOrder syncOrderStatus(String ref, boolean deliver) { return new PaymentOrder(); }
        @Override public Optional<PaymentOrder> findOrderByReference(String ref) { return Optional.empty(); }
        @Override public PaymentReconcileResponseDTO reconcilePendingOrders() {
            return new PaymentReconcileResponseDTO(0, 0, 0, 0, List.of());
        }
        @Override public void handleCallback(PaymentCallbackRequest callback) { }
    }
}
