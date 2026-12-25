package com.psoriasis.payment;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChipPaymentGatewayTest {

    @Test
    void verifiesValidRsaSignature() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                        .encodeToString(keyPair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----\n";

        String body = "{\"id\":\"purchase-1\",\"status\":\"paid\"}";
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(keyPair.getPrivate());
        signer.update(body.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signer.sign());

        ChipPaymentGateway gateway = new ChipPaymentGateway(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(gateway, "configuredPublicKey", pem);

        assertTrue(gateway.verifySignature(body, signature));
        assertFalse(gateway.verifySignature(body + "tampered", signature));
    }

    @Test
    void callbackWithoutSignatureIsRejected() {
        ChipPaymentGateway gateway = new ChipPaymentGateway(null, null, null, null);
        PaymentCallbackRequest request = new PaymentCallbackRequest(Map.of(), Map.of(), "{}");
        assertThrows(SecurityException.class, () -> gateway.handleCallback(request));
    }
}
