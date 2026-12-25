package com.psoriasis.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.model.PaymentOrder;
import com.psoriasis.repository.PaymentOrderRepository;
import com.psoriasis.service.AffiliateService;
import com.psoriasis.service.EbookDeliveryService;
import com.psoriasis.service.PricingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * CHIP Collect (chip-in.asia) gateway implementation.
 * Docs: https://docs.chip-in.asia/chip-collect/api-reference/purchases/create
 */
@Component
public class ChipPaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(ChipPaymentGateway.class);
    public static final String GATEWAY_ID = "CHIP";

    @Value("${chip.secret-key:}")
    private String secretKey;

    @Value("${chip.brand-id:}")
    private String brandId;

    @Value("${chip.base-url:https://gate.chip-in.asia/api/v1}")
    private String baseUrl;

    @Value("${chip.callback-url:http://localhost:8080/api/payment/chip-callback}")
    private String callbackUrl;

    @Value("${chip.public-key:}")
    private String configuredPublicKey;

    @Value("${frontend.url}")
    private String frontendUrl;

    private final PaymentOrderRepository orderRepository;
    private final EbookDeliveryService deliveryService;
    private final AffiliateService affiliateService;
    private final PricingService pricingService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile String cachedPublicKeyPem;

    public ChipPaymentGateway(PaymentOrderRepository orderRepository, EbookDeliveryService deliveryService,
                              AffiliateService affiliateService, PricingService pricingService) {
        this.orderRepository = orderRepository;
        this.deliveryService = deliveryService;
        this.affiliateService = affiliateService;
        this.pricingService = pricingService;
    }

    @Override
    public String gatewayId() {
        return GATEWAY_ID;
    }

    @Override
    public String createCheckout(PaymentCheckoutRequest request) throws Exception {
        String orderRef = "BM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        BigDecimal amount = pricingService.resolveOrderAmount(request.discountCode());
        String productName = pricingService.productName(request.discountCode());

        Map<String, Object> client = new LinkedHashMap<>();
        client.put("email", request.email());
        client.put("full_name", request.fullName());
        if (request.phone() != null && !request.phone().isBlank()) {
            client.put("phone", request.phone().trim());
        }

        Map<String, Object> product = new LinkedHashMap<>();
        product.put("name", productName);
        product.put("price", toCents(amount));
        product.put("quantity", 1);

        long dueEpochSeconds = Instant.now().plusSeconds(24 * 60 * 60).getEpochSecond();

        Map<String, Object> purchase = new LinkedHashMap<>();
        purchase.put("currency", "MYR");
        purchase.put("language", "ms");
        purchase.put("products", List.of(product));
        purchase.put("due", dueEpochSeconds);
        purchase.put("due_strict", true);
        purchase.put("success_redirect", frontendUrl + "/thank-you?ref=" + orderRef);
        purchase.put("failure_redirect", frontendUrl + "/payment-failed?ref=" + orderRef);
        purchase.put("success_callback", callbackUrl);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client", client);
        body.put("purchase", purchase);
        body.put("brand_id", brandId);
        body.put("reference", orderRef);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/purchases/"))
                .header("Authorization", "Bearer " + secretKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new RuntimeException("CHIP API error: " + response.statusCode() + " " + response.body());
        }

        JsonNode json = objectMapper.readTree(response.body());
        String purchaseId = json.path("id").asText(null);
        String checkoutUrl = json.path("checkout_url").asText(null);
        if (purchaseId == null || purchaseId.isBlank() || checkoutUrl == null || checkoutUrl.isBlank()) {
            throw new RuntimeException("CHIP failed to create purchase: " + response.body());
        }

        PaymentOrder order = new PaymentOrder();
        order.setOrderRef(orderRef);
        order.setPaymentMethod(GATEWAY_ID);
        order.setCustomerName(request.fullName());
        order.setCustomerEmail(request.email());
        order.setCustomerPhone(request.phone() == null || request.phone().isBlank()
                ? "0000000000" : request.phone().trim());
        order.setProductName(productName);
        order.setAmount(amount);
        order.setCurrency("RM");
        order.setPaymentStatus("Unpaid");
        order.setStatus("Active");
        order.setBillCode(purchaseId);
        order.setCreatedDate(LocalDateTime.now());
        order.setExpiredDate(LocalDateTime.ofInstant(Instant.ofEpochSecond(dueEpochSeconds), ZoneId.systemDefault()));
        if (request.referralCode() != null && !request.referralCode().isBlank()) {
            order.setReferralCode(request.referralCode());
        }
        orderRepository.save(order);

        return checkoutUrl;
    }

    @Override
    public PaymentOrder syncOrderStatus(String gatewayReference, boolean deliverEmail) throws Exception {
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/purchases/" + gatewayReference + "/"))
                .header("Authorization", "Bearer " + secretKey)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new RuntimeException("CHIP API error: " + response.statusCode());
        }

        PaymentOrder order = orderRepository.findByBillCode(gatewayReference)
                .orElseThrow(() -> new RuntimeException("Order not found: " + gatewayReference));

        JsonNode purchase = objectMapper.readTree(response.body());
        String status = purchase.path("status").asText("");
        boolean wasUnpaid = !"Paid".equals(order.getPaymentStatus());

        if (!"paid".equalsIgnoreCase(status)) {
            if (wasUnpaid) {
                order.setPaymentStatus("Unpaid");
                order.setStatusReason(status);
                if ("error".equalsIgnoreCase(status) || "failed".equalsIgnoreCase(status)) {
                    order.setDeclineReason(extractFailureMessage(purchase));
                }
            }
            orderRepository.save(order);
            return order;
        }

        order.setPaymentStatus("Paid");
        order.setStatus("Completed");
        order.setRefNo(purchase.path("id").asText(gatewayReference));

        JsonNode transactionData = purchase.path("transaction_data");
        String paymentMethod = transactionData.path("payment_method").asText("");
        if (!paymentMethod.isBlank()) {
            order.setPaymentChannel(paymentMethod);
        }

        JsonNode payment = purchase.path("payment");
        if (payment.hasNonNull("amount")) {
            order.setAmount(fromCents(payment.path("amount").asLong()));
        }
        if (payment.hasNonNull("fee_amount")) {
            order.setTransactionCharge(fromCents(payment.path("fee_amount").asLong()));
        }
        if (payment.hasNonNull("net_amount")) {
            order.setNettReceived(fromCents(payment.path("net_amount").asLong()));
        } else if (order.getAmount() != null && order.getTransactionCharge() != null) {
            order.setNettReceived(order.getAmount().subtract(order.getTransactionCharge()));
        }
        if (payment.hasNonNull("paid_on")) {
            order.setPaymentDate(LocalDateTime.ofInstant(
                    Instant.ofEpochSecond(payment.path("paid_on").asLong()), ZoneId.systemDefault()));
        }

        orderRepository.save(order);
        if (wasUnpaid && order.getReferralCode() != null && order.getAffiliateId() == null) {
            affiliateService.trackConversion(order.getReferralCode(), order);
        }
        if (deliverEmail && deliveryService.needsEmailDelivery(order)) {
            deliveryService.generateAndSend(order);
        } else if (!deliverEmail && deliveryService.needsFreshDownloadToken(order)) {
            deliveryService.generateDownloadToken(order);
        }

        return order;
    }

    @Override
    public Optional<PaymentOrder> findOrderByReference(String gatewayReference) {
        return orderRepository.findByBillCode(gatewayReference);
    }

    @Override
    public void handleCallback(PaymentCallbackRequest callback) throws Exception {
        String signature = callback.header("X-Signature");
        String rawBody = callback.rawBody();
        if (signature == null || signature.isBlank() || rawBody == null) {
            throw new SecurityException("Missing CHIP callback signature");
        }
        if (!verifySignature(rawBody, signature)) {
            throw new SecurityException("Invalid CHIP callback signature");
        }
        JsonNode payload = objectMapper.readTree(rawBody);
        String purchaseId = payload.path("id").asText(null);
        if (purchaseId == null || purchaseId.isBlank()) {
            throw new IllegalArgumentException("CHIP callback missing purchase id");
        }
        syncOrderStatus(purchaseId, true);
    }

    boolean verifySignature(String rawBody, String signatureBase64) throws Exception {
        PublicKey publicKey = loadPublicKey();
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(publicKey);
        signature.update(rawBody.getBytes(StandardCharsets.UTF_8));
        return signature.verify(Base64.getDecoder().decode(signatureBase64));
    }

    private PublicKey loadPublicKey() throws Exception {
        String pem = configuredPublicKey;
        if (pem == null || pem.isBlank()) {
            pem = cachedPublicKeyPem;
        }
        if (pem == null || pem.isBlank()) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/public_key/"))
                    .header("Authorization", "Bearer " + secretKey)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new RuntimeException("Failed to fetch CHIP public key: " + response.statusCode());
            }
            pem = objectMapper.readValue(response.body(), String.class);
            cachedPublicKeyPem = pem;
        }
        String base64 = pem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
    }

    private String extractFailureMessage(JsonNode purchase) {
        JsonNode attempts = purchase.path("transaction_data").path("attempts");
        if (attempts.isArray() && !attempts.isEmpty()) {
            JsonNode last = attempts.get(attempts.size() - 1);
            String message = last.path("error").path("message").asText("");
            if (!message.isBlank()) {
                return message;
            }
        }
        return purchase.path("status").asText("Payment failed");
    }

    @Override
    public PaymentReconcileResponseDTO reconcilePendingOrders() {
        List<PaymentOrder> pending = orderRepository
                .findByPaymentMethodAndPaymentStatusAndBillCodeIsNotNull(GATEWAY_ID, "Unpaid");

        List<PaymentReconcileResponseDTO.Item> items = new ArrayList<>();
        int paid = 0;
        int skippedTests = 0;
        int errors = 0;

        for (PaymentOrder order : pending) {
            String purchaseId = order.getBillCode();
            try {
                syncOrderStatus(purchaseId, true);
                PaymentOrder updated = orderRepository.findByBillCode(purchaseId).orElse(order);
                if ("Paid".equals(updated.getPaymentStatus())) {
                    paid++;
                    items.add(new PaymentReconcileResponseDTO.Item(
                            order.getOrderRef(), purchaseId, order.getCustomerEmail(),
                            "PAID", "Paid and delivered"));
                } else {
                    items.add(new PaymentReconcileResponseDTO.Item(
                            order.getOrderRef(), purchaseId, order.getCustomerEmail(),
                            "UNPAID", "Still unpaid on CHIP"));
                }
            } catch (Exception e) {
                errors++;
                log.error("CHIP reconcile failed for order {} (purchase {}): {}", order.getOrderRef(), purchaseId, e.getMessage());
                items.add(new PaymentReconcileResponseDTO.Item(
                        order.getOrderRef(), purchaseId, order.getCustomerEmail(),
                        "ERROR", e.getMessage()));
            }
        }

        return new PaymentReconcileResponseDTO(items.size(), paid, errors, skippedTests, items);
    }

    private static long toCents(BigDecimal amount) {
        return amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
