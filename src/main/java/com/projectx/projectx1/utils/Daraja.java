package com.projectx.projectx1.utils;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Client for Safaricom Daraja M-Pesa APIs handling cached OAuth tokens, STK Push requests, and status queries.
 */
@Service
public class Daraja {

    private static final ParameterizedTypeReference<Map<String, Object>>
            MAP_TYPE = new ParameterizedTypeReference<>() {
    };

    private final RestClient client;

    private final String key;

    private final String secret;

    private final String shortcode;

    private final String passkey;

    private final String callback;

    private volatile CachedAccessToken accessToken;

    private record CachedAccessToken(String value, Instant expiresAt) {
    }

    public Daraja(
            @Value("${mpesa.consumer-key}") String key,
            @Value("${mpesa.consumer-secret}") String secret,
            @Value("${mpesa.shortcode}") String shortcode,
            @Value("${mpesa.passkey}") String passkey,
            @Value("${mpesa.callback-url}") String callback) {

        if (callback == null || !callback.startsWith("https://") || !callback.endsWith("/mpesa/callback")) {

            throw new IllegalArgumentException("Set a public HTTPS callback ending in /mpesa/callback");
        }

        this.key = key;
        this.secret = secret;
        this.shortcode = shortcode;
        this.passkey = passkey;
        this.callback = callback;

        var factory = new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);

        this.client = RestClient.builder()
                .baseUrl("https://sandbox.safaricom.co.ke")
                .requestFactory(factory)
                .build();
    }

    // Generate OAuth access token
    private String getAccessToken() {
        var cached = accessToken;
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.value();
        }
        return refreshAccessToken();
    }

    private synchronized String refreshAccessToken() {
        var cached = accessToken;
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.value();
        }

        Map<String, Object> auth = client.get()
                .uri("/oauth/v1/generate?grant_type=client_credentials")
                .headers(h -> h.setBasicAuth(key, secret))
                .retrieve()
                .body(MAP_TYPE);

        if (auth == null || !(auth.get("access_token") instanceof String token) || token.isBlank()) {
            throw new IllegalStateException("Failed to obtain Daraja access token");
        }

        long lifetimeSeconds = 3599;
        if (auth.get("expires_in") instanceof Number expiresIn) {
            lifetimeSeconds = expiresIn.longValue();
        } else if (auth.get("expires_in") instanceof String expiresIn) {
            try {
                lifetimeSeconds = Long.parseLong(expiresIn);
            } catch (NumberFormatException ignored) {
                // Daraja may omit or vary the expiry value; keep the conservative default.
            }
        }
        lifetimeSeconds = Math.max(60, lifetimeSeconds - 60);
        accessToken = new CachedAccessToken(token, Instant.now().plusSeconds(lifetimeSeconds));
        return token;
    }

    // Send authenticated requests to Safaricom
    private Map<String, Object> send(
            String path,
            Map<String, Object> data) {

        var token = getAccessToken();

        var time = ZonedDateTime.now(ZoneId.of("Africa/Nairobi")).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));

        var password = Base64.getEncoder().encodeToString((shortcode + passkey + time).getBytes(UTF_8));

        Map<String, Object> payload = new LinkedHashMap<>(data);

        payload.put("BusinessShortCode", shortcode);
        payload.put("Timestamp", time);
        payload.put("Password", password);

        return client.post()
                .uri(path)
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(MAP_TYPE);
    }

    // Initiate M-Pesa STK Push
    public Map<String, Object> push(
            String phone,
            int amount,
            String ref) {

        return send("/mpesa/stkpush/v1/processrequest", Map.of(
                "TransactionType", "CustomerPayBillOnline",
                "Amount", amount,
                "PartyA", phone,
                "PartyB", shortcode,
                "PhoneNumber", phone,
                "CallBackURL", callback,
                "AccountReference", ref,
                "TransactionDesc", "Rent and deposit payment"
        ));
    }

    // Query M-Pesa transaction status
    public Map<String, Object> query(String checkoutRequestId) {

        return send("/mpesa/stkpushquery/v1/query", Map.of(
                "CheckoutRequestID", checkoutRequestId
        ));
    }
}