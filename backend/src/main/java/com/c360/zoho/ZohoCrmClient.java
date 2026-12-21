package com.c360.zoho;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Read-only calls to Zoho CRM with one access token. Built per request by CrmClients. */
public class ZohoCrmClient implements CrmClient {
    private final RestClient http;
    private final Supplier<String> token;

    public ZohoCrmClient(RestClient http, Supplier<String> token) {
        this.http = http;
        this.token = token;
    }

    @Override
    public Optional<Map<String, Object>> getRecord(String module, String id, String fields) {
        return fetch("data", "/{module}/{id}?fields={fields}", module, id, fields).stream().findFirst();
    }

    @Override
    public List<Map<String, Object>> related(String module, String id, String relatedList, String fields) {
        return relatedPage(module, id, relatedList, fields).rows();
    }

    /** 200 is Zoho's maximum page size; info.more_records says whether the list holds more than came back. */
    @Override
    public RowPage relatedPage(String module, String id, String relatedList, String fields) {
        return page(get("/{module}/{id}/{related}?fields={fields}&per_page=200", module, id, relatedList, fields), "data");
    }

    @Override
    public List<Map<String, Object>> byLookup(String module, String lookupField, String id, String fields, int limit) {
        return byLookupPage(module, lookupField, id, fields, limit, null).rows();
    }

    @Override
    public RowPage byLookupPage(String module, String lookupField, String id, String fields, int limit, String orderByDesc) {
        // Names come from org metadata and ids from Zoho; check both before they go into a query.
        var names = module + "," + lookupField + "," + fields + (orderByDesc == null ? "" : "," + orderByDesc);
        for (var name : names.split(",")) {
            if (!name.matches("[A-Za-z][A-Za-z0-9_]*")) throw new IllegalArgumentException("Bad field or module name: " + name);
        }
        if (!id.matches("\\d{1,25}")) throw new IllegalArgumentException("Bad record id");
        var query = "select " + fields + " from " + module + " where " + lookupField + " = '" + id + "'"
                + (orderByDesc == null ? "" : " order by " + orderByDesc + " desc") + " limit " + limit;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = http.post().uri("/coql")
                    .header("Authorization", "Zoho-oauthtoken " + token.get())
                    .body(Map.of("select_query", query))
                    .retrieve()
                    .body(Map.class);           // 204 when nothing matches
            return page(body, "data");
        } catch (RestClientException e) {
            throw CrmUpstreamException.from(e);
        }
    }

    @Override
    public List<Map<String, Object>> modules() {
        return fetch("modules", "/settings/modules");
    }

    @Override
    public List<Map<String, Object>> fields(String module) {
        return fetch("fields", "/settings/fields?module={module}&type=used", module);
    }

    @Override
    public List<Map<String, Object>> relatedLists(String module) {
        return fetch("related_lists", "/settings/related_lists?module={module}", module);
    }

    private List<Map<String, Object>> fetch(String key, String uri, Object... vars) {
        return page(get(uri, vars), key).rows();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> get(String uri, Object... vars) {
        try {
            return http.get().uri(uri, vars)
                    .header("Authorization", "Zoho-oauthtoken " + token.get())
                    .retrieve()
                    .body(Map.class);           // Zoho returns 204 (null body) when nothing is found
        } catch (RestClientException e) {
            throw CrmUpstreamException.from(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static RowPage page(Map<String, Object> body, String key) {
        if (body == null || !(body.get(key) instanceof List<?> list)) return new RowPage(List.of(), false);
        boolean more = body.get("info") instanceof Map<?, ?> info && Boolean.TRUE.equals(info.get("more_records"));
        return new RowPage((List<Map<String, Object>>) list, more);
    }
}
