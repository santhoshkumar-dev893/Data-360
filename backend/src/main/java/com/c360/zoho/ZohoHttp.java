package com.c360.zoho;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds the RestClient used for every call to Zoho (CRM and token), with timeouts so a slow Zoho cannot hang a request. */
public final class ZohoHttp {
    private ZohoHttp() {}

    public static RestClient client(RestClient.Builder builder, String baseUrl, int connectTimeoutMs, int readTimeoutMs) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return builder.baseUrl(baseUrl).requestFactory(factory).build();
    }
}
