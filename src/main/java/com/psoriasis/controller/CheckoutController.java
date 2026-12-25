package com.psoriasis.controller;

import com.psoriasis.dto.CheckoutRequest;
import com.psoriasis.dto.response.CheckoutUrlResponseDTO;
import com.psoriasis.dto.response.DownloadUrlResponseDTO;
import com.psoriasis.dto.response.PaymentStatusResponseDTO;
import com.psoriasis.payment.PaymentCheckoutRequest;
import com.psoriasis.payment.PaymentGateway;
import com.psoriasis.payment.PaymentGatewayRouter;
import com.psoriasis.service.CheckoutService;
import com.psoriasis.service.PricingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/checkout")
public class CheckoutController {

    private final CheckoutService checkoutService;
    private final PaymentGatewayRouter gatewayRouter;
    private final PricingService pricingService;

    public CheckoutController(CheckoutService checkoutService, PaymentGatewayRouter gatewayRouter, PricingService pricingService) {
        this.checkoutService = checkoutService;
        this.gatewayRouter = gatewayRouter;
        this.pricingService = pricingService;
    }

    @PostMapping("/create-session")
    public CheckoutUrlResponseDTO createSession(@Valid @RequestBody CheckoutRequest request) {
        try {
            PaymentGateway gateway = gatewayRouter.forProduct(request.getProduct());
            String url = gateway.createCheckout(new PaymentCheckoutRequest(
                    request.getFullName(),
                    request.getEmail(),
                    request.getPhone(),
                    request.getProduct(),
                    request.getReferralCode(),
                    request.getDiscountCode()
            ));
            return new CheckoutUrlResponseDTO(url);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
        }
    }

    @GetMapping("/discount")
    public com.psoriasis.dto.response.DiscountValidationResponseDTO validateDiscount(@RequestParam String code) {
        return pricingService.validateDiscountCode(code);
    }

    @GetMapping("/session/{sessionId}")
    public PaymentStatusResponseDTO getSession(@PathVariable String sessionId) {
        return checkoutService.getSessionStatus(sessionId);
    }

    @PostMapping("/session/{sessionId}/request-download")
    public DownloadUrlResponseDTO requestDownload(@PathVariable String sessionId) {
        String downloadUrl = checkoutService.requestDownload(sessionId);
        return new DownloadUrlResponseDTO(downloadUrl);
    }
}
