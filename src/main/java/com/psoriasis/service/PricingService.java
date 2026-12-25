package com.psoriasis.service;

import com.psoriasis.dto.response.DiscountValidationResponseDTO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * BM pricing + discount rules shared by all BM payment gateways.
 */
@Service
public class PricingService {

    private static final BigDecimal BM_BASE_PRICE = new BigDecimal("39.00");
    private static final BigDecimal SST_RATE = new BigDecimal("0.08");
    private static final BigDecimal PROCESSING_FEE = new BigDecimal("1.00");

    public static final BigDecimal BM_TOTAL_AMOUNT = BM_BASE_PRICE
            .add(BM_BASE_PRICE.multiply(SST_RATE))
            .add(PROCESSING_FEE)
            .setScale(2, RoundingMode.HALF_UP);

    public static final String BM_DEFAULT_PRODUCT_NAME = "Panduan Sokongan Psoriasis";

    @Value("${payment.bm.test-discount-code:}")
    private String testDiscountCode;

    @Value("${payment.bm.test-total-amount:5.00}")
    private BigDecimal testTotalAmount;

    @Value("${payment.bm.owner-discount-code:}")
    private String ownerDiscountCode;

    @Value("${payment.bm.owner-total-amount:5.00}")
    private BigDecimal ownerTotalAmount;

    public BigDecimal getBmTotalAmount() {
        return BM_TOTAL_AMOUNT;
    }

    public BigDecimal resolveOrderAmount(String discountCode) {
        if (discountCode == null || discountCode.isBlank()) {
            return BM_TOTAL_AMOUNT;
        }
        String matched = matchingDiscountCode(discountCode);
        if (matched == null) {
            throw new IllegalArgumentException("Invalid discount code");
        }
        return discountTotalAmount(matched);
    }

    public String productName(String discountCode) {
        return matchingDiscountCode(discountCode) != null
                ? BM_DEFAULT_PRODUCT_NAME + " (Test Discount)"
                : BM_DEFAULT_PRODUCT_NAME;
    }

    public DiscountValidationResponseDTO validateDiscountCode(String discountCode) {
        String matched = matchingDiscountCode(discountCode);
        if (matched != null) {
            return new DiscountValidationResponseDTO(
                    true,
                    discountCode,
                    discountTotalAmount(matched),
                    BM_TOTAL_AMOUNT,
                    "RM"
            );
        }
        return new DiscountValidationResponseDTO(
                false,
                discountCode,
                null,
                BM_TOTAL_AMOUNT,
                "RM"
        );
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
}
