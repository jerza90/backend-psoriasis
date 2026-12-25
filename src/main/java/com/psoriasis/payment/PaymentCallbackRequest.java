package com.psoriasis.payment;

import java.util.Map;
import java.util.TreeMap;

public record PaymentCallbackRequest(
        Map<String, String> params,
        Map<String, String> headers,
        String rawBody
) {
    public PaymentCallbackRequest {
        params = params == null ? Map.of() : params;
        headers = headers == null ? Map.of() : headers;
    }

    public String param(String name) {
        String value = params.get(name);
        if (value != null) {
            return value;
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public String header(String name) {
        Map<String, String> caseInsensitive = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        caseInsensitive.putAll(headers);
        return caseInsensitive.get(name);
    }
}
