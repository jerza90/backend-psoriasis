package com.psoriasis.service;

import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.payment.PaymentGatewayRouter;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentReconcileSchedulerTest {

    @Test
    void scheduledRunInvokesReconciliation() {
        PaymentGatewayRouter router = mock(PaymentGatewayRouter.class);
        when(router.reconcileAll())
                .thenReturn(new PaymentReconcileResponseDTO(0, 0, 0, 0, java.util.List.of()));
        PaymentReconcileScheduler scheduler = new PaymentReconcileScheduler(router);

        scheduler.reconcilePaidOrders();

        verify(router).reconcileAll();
    }
}
