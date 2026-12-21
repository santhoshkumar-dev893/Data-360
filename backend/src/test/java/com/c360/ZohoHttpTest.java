package com.c360;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.c360.config.ZohoProperties;
import com.c360.zoho.CrmUpstreamException;
import com.c360.zoho.CrmUpstreamException.Kind;
import com.c360.zoho.ZohoCrmClient;
import com.c360.zoho.ZohoHttp;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** A stub Zoho on localhost: proves timeouts, paging and COQL ordering on the real HTTP client. */
class ZohoHttpTest {
    private HttpServer server;
    private final CopyOnWriteArrayList<String> requests = new CopyOnWriteArrayList<>();

    private ZohoCrmClient start(int status, String body, long delayMs, int readTimeoutMs) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            requests.add(ex.getRequestMethod() + " " + ex.getRequestURI() + " " + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try { Thread.sleep(delayMs); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
        RestClient http = ZohoHttp.client(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), 2000, readTimeoutMs);
        return new ZohoCrmClient(http, () -> "tok");
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    @Test
    void defaultsAreTwoSecondConnectAndFiveSecondRead() {
        var p = new ZohoProperties("a", "b", "c", "d", "e");
        assertThat(p.connectTimeoutMs()).isEqualTo(2000);
        assertThat(p.readTimeoutMs()).isEqualTo(5000);
    }

    @Test
    void slowUpstreamFailsFastAsATimeout() throws IOException {
        var crm = start(200, "{\"data\":[]}", 3000, 300);
        long start = System.nanoTime();
        assertThatThrownBy(() -> crm.relatedPage("Contacts", "1", "Loans", "Name"))
                .isInstanceOfSatisfying(CrmUpstreamException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TIMEOUT));
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(2000);
    }

    @Test
    void relatedListsAskForTheZohoMaximumPageAndReadTheMoreRecordsFlag() throws IOException {
        var crm = start(200, "{\"data\":[{\"id\":\"1\"}],\"info\":{\"more_records\":true}}", 0, 2000);
        var page = crm.relatedPage("Contacts", "1", "Loans", "Name");
        assertThat(requests.get(0)).contains("per_page=200");
        assertThat(page.rows()).hasSize(1);
        assertThat(page.truncated()).isTrue();
        assertThat(crm.related("Contacts", "1", "Loans", "Name")).hasSize(1);   // old method still delegates
    }

    @Test
    void coqlOrdersNewestFirstAndReadsMoreRecords() throws IOException {
        var crm = start(200, "{\"data\":[{\"id\":\"1\"}],\"info\":{\"more_records\":true}}", 0, 2000);
        var page = crm.byLookupPage("Calls", "Who_Id", "123", "Subject,Start", 200, "Start");
        assertThat(requests.get(0)).contains("order by Start desc");
        assertThat(page.truncated()).isTrue();
        assertThatThrownBy(() -> crm.byLookupPage("Calls", "Who_Id", "123", "Subject", 200, "Start; drop"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zohoStatusesBecomeKinds() throws IOException {
        for (var pair : new Object[][] {{401, Kind.NO_PERMISSION}, {403, Kind.NO_PERMISSION}, {429, Kind.RATE_LIMITED}, {500, Kind.ERROR}}) {
            var crm = start((Integer) pair[0], "{\"code\":\"X\"}", 0, 2000);
            assertThatThrownBy(() -> crm.relatedPage("Contacts", "1", "Loans", "Name"))
                    .isInstanceOfSatisfying(CrmUpstreamException.class, e -> assertThat(e.kind()).isEqualTo(pair[1]));
            stop();
        }
    }
}
