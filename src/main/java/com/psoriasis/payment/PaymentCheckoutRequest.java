package com.psoriasis.payment;

public record PaymentCheckoutRequest(
        String fullName,
        String email,
        String phone,
        String product,
        String referralCode,
        String discountCode
) {
}
