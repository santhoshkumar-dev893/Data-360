package com.c360;

import static org.assertj.core.api.Assertions.assertThat;

import com.c360.security.TestTokens;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "c360.session.secret=test-secret")
class ApiTest {
    static final String SECRET = "test-secret";

    @LocalServerPort int port;
    final HttpClient http = HttpClient.newHttpClient();

    String token(String org, String profile, String rid) {
        return TestTokens.deluge(SECRET, org, profile, rid, System.currentTimeMillis() + 300_000);
    }

    HttpResponse<String> get(String path, String token) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> post(String path, String token) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) b.header("Authorization", "Bearer " + token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void healthIsUpWithoutToken() throws Exception {
        assertThat(get("/actuator/health", null).statusCode()).isEqualTo(200);
    }

    @Test
    void apiWithoutTokenIs401() throws Exception {
        var r = get("/api/v1/tenants/org1/ui-config", null);
        assertThat(r.statusCode()).isEqualTo(401);
        assertThat(r.body()).contains("MISSING");
    }

    @Test
    void forgedTokenIs401() throws Exception {
        var forged = TestTokens.deluge("wrong-secret", "org1", "Administrator", "", System.currentTimeMillis() + 60_000);
        var r = get("/api/v1/tenants/org1/ui-config", forged);
        assertThat(r.statusCode()).isEqualTo(401);
        assertThat(r.body()).contains("BAD_SIGNATURE");
    }

    @Test
    void unconfiguredTenantGetsSetupRequired() throws Exception {
        var r = get("/api/v1/tenants/org1/ui-config", token("org1", "Standard", ""));
        assertThat(r.statusCode()).isEqualTo(409);
        assertThat(r.body()).contains("not set up");
    }

    @Test
    void tokenForAnotherOrgIs403() throws Exception {
        var r = get("/api/v1/tenants/org1/ui-config", token("org2", "Administrator", ""));
        assertThat(r.statusCode()).isEqualTo(403);
        assertThat(r.body()).contains("WRONG_TENANT");
    }

    @Test
    void nonAdminCannotRunSetup() throws Exception {
        var r = post("/api/v1/tenants/org1/setup/scan", token("org1", "Standard", ""));
        assertThat(r.statusCode()).isEqualTo(403);
        assertThat(r.body()).contains("NOT_ADMIN");
    }

    @Test
    void tokenForAnotherRecordIs403() throws Exception {
        var r = get("/api/v1/tenants/org1/customers/C2/360", token("org1", "Standard", "C1"));
        assertThat(r.statusCode()).isEqualTo(403);
        assertThat(r.body()).contains("WRONG_RECORD");
    }

    @Test
    void preflightFromWidgetOriginIsAllowed() throws Exception {
        var r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tenants/org1/ui-config"))
                        .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                        .header("Origin", "https://crm.zoho.in")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization")
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.headers().firstValue("Access-Control-Allow-Origin")).hasValue("https://crm.zoho.in");
    }

    @Test
    void refusalStillCarriesCorsHeaders() throws Exception {
        var r = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tenants/org1/ui-config"))
                        .header("Origin", "https://crm.zoho.in").build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(401);
        assertThat(r.headers().firstValue("Access-Control-Allow-Origin")).hasValue("https://crm.zoho.in");
    }
}
