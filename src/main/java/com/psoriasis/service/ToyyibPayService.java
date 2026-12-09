package com.psoriasis.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.psoriasis.dto.response.PaymentReconcileResponseDTO;
import com.psoriasis.model.PaymentOrder;
import com.psoriasis.repository.PaymentOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ToyyibPayService {
    private static final Logger log = LoggerFactory.getLogger(ToyyibPayService.class);
    private static final BigDecimal BM_BASE_PRICE = new BigDecimal("39.00");
    private static final BigDecimal SST_RATE = new BigDecimal("0.08");
    private static final BigDecimal PROCESSING_FEE = new BigDecimal("1.00");
    private static final BigDecimal BM_TOTAL_AMOUNT = BM_BASE_PRICE
            .add(BM_BASE_PRICE.multiply(SST_RATE))
            .add(PROCESSING_FEE)
            .setScale(2, RoundingMode.HALF_UP);
    private static final String BM_BILL_AMOUNT_SEN = BM_TOTAL_AMOUNT
            .movePointRight(2)
            .setScale(0, RoundingMode.UNNECESSARY)
            .toPlainString();

    @Value("${toyyipay.user-secret-key}")
    private String userSecretKey;

    @Value("${toyyipay.category-code}")
    private String categoryCode;

    @Value("${toyyipay.base-url}")
    private String baseUrl;

    @Value("${toyyipay.callback-url}")
    private String callbackUrl;

    @Value("${toyyipay.test-discount-code:}")
    private String testDiscountCode;

    @Value("${toyyipay.test-total-amount:5.00}")
    private BigDecimal testTotalAmount;

    @Value("${toyyipay.owner-discount-code:}")
    private String ownerDiscountCode;

    @Value("${toyyipay.owner-total-amount:5.00}")
    private BigDecimal ownerTotalAmount;

    @Value("${frontend.url}")
    private String frontendUrl;

    private final PaymentOrderRepository orderRepository;
    private final EbookDeliveryService deliveryService;
    private final AffiliateService affiliateService;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ToyyibPayService(PaymentOrderRepository orderRepository, EbookDeliveryService deliveryService, AffiliateService affiliateService) {
        this.orderRepository = orderRepository;
        this.deliveryService = deliveryService;
        this.affiliateService = affiliateService;
    }

    public String createBill(String fullName, String email) throws Exception {
        return createBill(fullName, email, "0000000000", null);
    }

    public String createBill(String fullName, String email, String referralCode) throws Exception {
        return createBill(fullName, email, "0000000000", referralCode);
    }

    public String createBill(String fullName, String email, String phone, String referralCode) throws Exception {
        return createBill(fullName, email, phone, referralCode, null);
    }

    public String createBill(String fullName, String email, String phone, String referralCode, String discountCode) throws Exception {
        String billRef = "BM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String returnUrl = frontendUrl + "/thank-you?billcode={billcode}&status_id={status_id}";
        BigDecimal orderAmount = resolveOrderAmount(discountCode);
        String billAmount = toSen(orderAmount);
        String customerPhone = phone == null || phone.isBlank() ? "0000000000" : phone.trim();

        String body = "userSecretKey=" + encode(userSecretKey)
                + "&categoryCode=" + encode(categoryCode)
                + "&billName=" + encode("Panduan Sokongan Psoriasis")
                + "&billDescription=" + encode("PDF ebook — akses segera")
                + "&billAmount=" + encode(billAmount)
                + "&billPayorInfo=" + encode("1")
                + "&billReturnUrl=" + encode(returnUrl)
                + "&billCallbackUrl=" + encode(callbackUrl)
                + "&billExternalReferenceNo=" + encode(billRef)
                + "&billTo=" + encode(fullName)
                + "&billEmail=" + encode(email)
                + "&billPhone=" + encode(customerPhone)
                + "&billPriceSetting=" + encode("1")
                + "&billPaymentChannel=" + encode("0");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/index.php/api/createBill"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("ToyyibPay API error: " + response.statusCode());
        }

        String raw = response.body().trim();

        if (raw.startsWith("{")) {
            Map<String, Object> err = objectMapper.readValue(raw, Map.class);
            throw new RuntimeException("ToyyibPay error: " + err.getOrDefault("msg", raw));
        }

        List<Map<String, Object>> result = objectMapper.readValue(raw, List.class);

        if (result.isEmpty() || result.get(0).get("BillCode") == null) {
            throw new RuntimeException("ToyyibPay failed to create bill: " + raw);
        }

        String billCode = (String) result.get(0).get("BillCode");

        PaymentOrder order = new PaymentOrder();
        order.setOrderRef(billRef);
        order.setPaymentMethod("TOYYIBPAY");
        order.setCustomerName(fullName);
        order.setCustomerEmail(email);
        order.setCustomerPhone(customerPhone);
        order.setProductName(matchingDiscountCode(discountCode) != null ? "Panduan Sokongan Psoriasis (Test Discount)" : "Panduan Sokongan Psoriasis");
        order.setAmount(orderAmount);
        order.setCurrency("RM");
        order.setPaymentStatus("Unpaid");
        order.setStatus("Active");
        order.setBillCode(billCode);
        order.setCreatedDate(LocalDateTime.now());
        order.setExpiredDate(LocalDateTime.now().plusDays(1));
        if (referralCode != null && !referralCode.isBlank()) {
            order.setReferralCode(referralCode);
        }
        orderRepository.save(order);

        return baseUrl + "/" + billCode;
    }

    public com.psoriasis.dto.response.DiscountValidationResponseDTO validateDiscountCode(String discountCode) {
        String matched = matchingDiscountCode(discountCode);
        if (matched != null) {
            return new com.psoriasis.dto.response.DiscountValidationResponseDTO(
                    true,
                    discountCode,
                    discountTotalAmount(matched),
                    BM_TOTAL_AMOUNT,
                    "RM"
            );
        }
        return new com.psoriasis.dto.response.DiscountValidationResponseDTO(
                false,
                discountCode,
                null,
                BM_TOTAL_AMOUNT,
                "RM"
        );
    }

    private BigDecimal resolveOrderAmount(String discountCode) {
        if (discountCode == null || discountCode.isBlank()) {
            return BM_TOTAL_AMOUNT;
        }
        String matched = matchingDiscountCode(discountCode);
        if (matched == null) {
            throw new IllegalArgumentException("Invalid discount code");
        }
        return discountTotalAmount(matched);
    }

    private String matchingDiscountCode(String discountCode) {
        if (discountCode == null || discountCode.isBlank()) {
            return null;
        }
        String trimmed = discountCode.trim();
        if (ownerDiscountCode != null && !ownerDiscountCode.isBlank()
                && ownerDiscountCode.trim().equalsIgnoreCase(trimmed)) {
            return ownerDiscountCode;
        }
        if (testDiscountCode != null && !testDiscountCode.isBlank()
                && testDiscountCode.trim().equalsIgnoreCase(trimmed)) {
            return testDiscountCode;
        }
        return null;
    }

    private BigDecimal discountTotalAmount(String matchedCode) {
        if (ownerDiscountCode != null && !ownerDiscountCode.isBlank()
                && ownerDiscountCode.trim().equalsIgnoreCase(matchedCode.trim())) {
            return ownerTotalAmount.setScale(2, RoundingMode.HALF_UP);
        }
        return testTotalAmount.setScale(2, RoundingMode.HALF_UP);
    }

    private String toSen(BigDecimal amount) {
        return amount.movePointRight(2)
                .setScale(0, RoundingMode.UNNECESSARY)
                .toPlainString();
    }

    public PaymentOrder checkPaymentStatus(String billCode) throws Exception {
        return checkPaymentStatus(billCode, true);
    }

    public PaymentOrder checkPaymentStatus(String billCode, boolean deliverEmail) throws Exception {
        String body = "userSecretKey=" + encode(userSecretKey)
                + "&billCode=" + encode(billCode);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/index.php/api/getBillTransactions"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("ToyyibPay API error: " + response.statusCode());
        }

        String raw = response.body().trim();

        PaymentOrder order = orderRepository.findByBillCode(billCode)
                .orElseThrow(() -> new RuntimeException("Order not found: " + billCode));

        if (raw.startsWith("No") || raw.startsWith("{")) {
            log.warn("ToyyibPay getBillTransactions returned no transaction for bill {}: {}", billCode, raw);
            return order;
        }

        List<Map<String, Object>> transactions = objectMapper.readValue(raw, new TypeReference<List<Map<String, Object>>>() {});

        if (transactions.isEmpty()) {
            return order;
        }

        Map<String, Object> tx = selectSuccessfulTransaction(transactions);
        boolean wasUnpaid = !"Paid".equals(order.getPaymentStatus());

        if (tx == null) {
            log.info("ToyyibPay bill {} has no successful transaction yet; available transaction count={}", billCode, transactions.size());
            if (wasUnpaid) {
                order.setPaymentStatus("Unpaid");
            }
            orderRepository.save(order);
            return order;
        }

        order.setRefNo((String) tx.get("billpaymentInvoiceNo"));
        order.setPaymentChannel((String) tx.get("billpaymentChannel"));

        Object paidAmount = tx.get("billpaymentAmount");
        if (paidAmount != null) {
            order.setAmount(new BigDecimal(paidAmount.toString()));
        }

        Object charge = tx.get("transactionCharge");
        if (charge != null) {
            order.setTransactionCharge(new BigDecimal(charge.toString()));
        }

        order.setPaymentStatus("Paid");

        if (tx.containsKey("billTo")) order.setCustomerName((String) tx.get("billTo"));
        if (tx.containsKey("billEmail")) order.setCustomerEmail((String) tx.get("billEmail"));
        if (tx.containsKey("billPhone")) order.setCustomerPhone((String) tx.get("billPhone"));

        Object paymentDateObj = tx.get("billPaymentDate");
        if (paymentDateObj != null) {
            String paymentDate = paymentDateObj.toString();
            if (!paymentDate.isEmpty()) {
                try {
                    order.setPaymentDate(LocalDateTime.parse(paymentDate, DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")));
                } catch (Exception ignored) {}
            }
        }

        order.setStatus("Completed");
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

    static Map<String, Object> selectSuccessfulTransaction(List<Map<String, Object>> transactions) {
        Map<String, Object> selected = null;
        LocalDateTime selectedDate = null;
        for (Map<String, Object> transaction : transactions) {
            if (!"1".equals(String.valueOf(transaction.getOrDefault("billpaymentStatus", "0")))) {
                continue;
            }
            LocalDateTime transactionDate = parsePaymentDate(transaction.get("billPaymentDate"));
            if (selected == null || (transactionDate != null && (selectedDate == null || transactionDate.isAfter(selectedDate)))) {
                selected = transaction;
                selectedDate = transactionDate;
            }
        }
        return selected;
    }

    private static LocalDateTime parsePaymentDate(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.toString(), DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss"));
        } catch (Exception ignored) {
            return null;
        }
    }

    public PaymentReconcileResponseDTO reconcilePendingOrders() {
        List<PaymentOrder> pending = orderRepository
                .findByPaymentMethodAndPaymentStatusAndBillCodeIsNotNull("TOYYIBPAY", "Unpaid");

        List<PaymentReconcileResponseDTO.Item> items = new ArrayList<>();
        int paid = 0;
        int skippedTests = 0;
        int errors = 0;

        for (PaymentOrder order : pending) {
            String billCode = order.getBillCode();
            try {
                checkPaymentStatus(billCode, true);
                PaymentOrder updated = orderRepository.findByBillCode(billCode).orElse(order);
                if ("Paid".equals(updated.getPaymentStatus())) {
                    paid++;
                    items.add(new PaymentReconcileResponseDTO.Item(
                            order.getOrderRef(), billCode, order.getCustomerEmail(),
                            "PAID", "Paid and delivered"));
                } else {
                    items.add(new PaymentReconcileResponseDTO.Item(
                            order.getOrderRef(), billCode, order.getCustomerEmail(),
                            "UNPAID", "Still unpaid on ToyyibPay"));
                }
            } catch (Exception e) {
                errors++;
                log.error("ToyyibPay reconcile failed for order {} (bill {}): {}", order.getOrderRef(), billCode, e.getMessage());
                items.add(new PaymentReconcileResponseDTO.Item(
                        order.getOrderRef(), billCode, order.getCustomerEmail(),
                        "ERROR", e.getMessage()));
            }
        }

        return new PaymentReconcileResponseDTO(items.size(), paid, errors, skippedTests, items);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
