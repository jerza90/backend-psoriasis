package com.psoriasis.service;

import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentReconcileSchedulerTest {

    @Test
    void scheduledRunInvokesReconciliation() {
        ToyyibPayService service = mock(ToyyibPayService.class);
        when(service.reconcilePendingOrders())
                .thenReturn(new PaymentReconcileResponseDTO(0, 0, 0, 0, java.util.List.of()));
        PaymentReconcileScheduler scheduler = new PaymentReconcileScheduler(service);

        scheduler.reconcilePaidOrders();

        verify(service).reconcilePendingOrders();
    }
}
