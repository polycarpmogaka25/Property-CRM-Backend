package com.projectx.projectx1.utils;

import module java.base;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import static java.nio.charset.StandardCharsets.UTF_8;

@Service
public class Daraja {

     private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
             new ParameterizedTypeReference<>() {
             };

    private final RestClient client;
    private final String key;
    private final String secret;
    private final String shortcode;
    private final String passkey;
    private final String callback;

    public Daraja(
            @Value("${MPESA_KEY}") String key,
            @Value("${MPESA_SECRET}") String secret,
            @Value("${MPESA_SHORTCODE}") String shortcode,
            @Value("${MPESA_PASSKEY}") String passkey,
            @Value("${MPESA_CALLBACK}") String callback) {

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

    private Map<String, Object> send(String path, Map<String, Object> data) {
        Map<String, Object> auth = (Map<String, Object>) client.get()
                .uri("/oauth/v1/generate?grant_type=client_credentials")
                .headers(h -> h.setBasicAuth(key, secret))
                .retrieve()
                .body(MAP_TYPE);

        if (auth == null || !auth.containsKey("access_token")) {
            throw new IllegalStateException("Failed to obtain Daraja access_token");
        }
        String token = String.valueOf(auth.get("access_token"));

        String time = ZonedDateTime.now(ZoneId.of("Africa/Nairobi"))
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String password = Base64.getEncoder()
                .encodeToString((shortcode + passkey + time).getBytes(UTF_8));

        Map<String, Object> payload = new LinkedHashMap<>(data);
        payload.put("BusinessShortCode", shortcode);
        payload.put("Timestamp", time);
        payload.put("Password", password);

        return client.post()
                .uri(path)
                .headers(h -> h.setBearerAuth(token))
                .body(payload)
                .retrieve()
                .body(MAP_TYPE);
    }

    public Map<String, Object> push(String phone, int amount, String ref) {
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

    public Map<String, Object> query(String checkoutRequestId) {
        return send("/mpesa/stkpushquery/v1/query", Map.of(
                "CheckoutRequestID", checkoutRequestId
        ));
    }
}