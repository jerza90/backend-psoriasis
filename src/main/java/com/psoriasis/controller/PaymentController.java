package com.psoriasis.controller;

import com.psoriasis.dto.response.DownloadUrlResponseDTO;
import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.dto.response.PaymentStatusResponseDTO;
import com.psoriasis.model.PaymentOrder;
import com.psoriasis.payment.PaymentCallbackRequest;
import com.psoriasis.payment.PaymentGateway;
import com.psoriasis.payment.PaymentGatewayRouter;
import com.psoriasis.repository.PaymentOrderRepository;
import com.psoriasis.service.EbookDeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentGatewayRouter gatewayRouter;
    private final PaymentOrderRepository orderRepository;
    private final EbookDeliveryService deliveryService;

    @Value("${app.debug-email-token:}")
    private String debugToken;

    public PaymentController(PaymentGatewayRouter gatewayRouter, PaymentOrderRepository orderRepository, EbookDeliveryService deliveryService) {
        this.gatewayRouter = gatewayRouter;
        this.orderRepository = orderRepository;
        this.deliveryService = deliveryService;
    }

    // ── CHIP endpoints ─────────────────────────────────────────────────────

    @PostMapping("/chip-callback")
    public ResponseEntity<String> handleChipCallback(
            @RequestBody(required = false) String rawBody,
            @RequestHeader Map<String, String> headers) {
        try {
            gatewayRouter.byId("chip").handleCallback(new PaymentCallbackRequest(Map.of(), headers, rawBody));
            return ResponseEntity.ok("OK");
        } catch (SecurityException e) {
            log.warn("Rejected CHIP callback: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid signature");
        } catch (Exception e) {
            log.error("CHIP callback failed: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("ERROR");
        }
    }

    /** Frontend thank-you page calls this with ?ref=<orderRef>. */
    @GetMapping("/chip-status")
    public PaymentStatusResponseDTO getChipStatus(@RequestParam String ref) {
        PaymentOrder order = findOrderByRef(ref, "chip");
        return buildStatus("chip", order.getBillCode());
    }

    /** Frontend thank-you page calls this with ?ref=<orderRef>. */
    @PostMapping("/chip-download")
    public DownloadUrlResponseDTO requestChipDownload(@RequestParam String ref) {
        PaymentOrder order = findOrderByRef(ref, "chip");
        return buildDownload("chip", order.getBillCode());
    }

    // ── Generic endpoints ──────────────────────────────────────────────────

    @PostMapping("/reconcile")
    public PaymentReconcileResponseDTO reconcile(@RequestHeader(value = "X-Debug-Token", required = false) String token) {
        if (debugToken == null || debugToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Debug token is not configured");
        }
        if (token == null || !debugToken.equals(token)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid debug token");
        }
        return gatewayRouter.reconcileAll();
    }

    private PaymentOrder findOrderByRef(String orderRef, String gatewayId) {
        PaymentOrder order = orderRepository.findByOrderRef(orderRef)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!gatewayRouter.byId(gatewayId).gatewayId().equalsIgnoreCase(order.getPaymentMethod())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Order was not paid via " + gatewayId);
        }
        return order;
    }

    private PaymentStatusResponseDTO buildStatus(String gatewayId, String reference) {
        try {
            PaymentGateway gateway = gatewayRouter.byId(gatewayId);
            PaymentOrder order = gateway.syncOrderStatus(reference, true);
            String status = "Paid".equals(order.getPaymentStatus()) ? "paid" : "unpaid";
            return new PaymentStatusResponseDTO(status, order.getDownloadToken() != null);
        } catch (Exception e) {
            return new PaymentStatusResponseDTO("unknown", false);
        }
    }

    private DownloadUrlResponseDTO buildDownload(String gatewayId, String reference) {
        PaymentGateway gateway = gatewayRouter.byId(gatewayId);
        PaymentOrder order = gateway.findOrderByReference(reference)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!"Paid".equals(order.getPaymentStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment not completed");
        }
        if (deliveryService.needsFreshDownloadToken(order) || deliveryService.needsEmailDelivery(order)) {
            deliveryService.generateAndSend(order);
        }
        return new DownloadUrlResponseDTO(order.getDownloadToken());
    }
}
