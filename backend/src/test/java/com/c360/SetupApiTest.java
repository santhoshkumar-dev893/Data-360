package com.c360;

import static org.assertj.core.api.Assertions.assertThat;

import com.c360.security.ApiAccessException;
import com.c360.security.Caller;
import com.c360.security.CallerVerifier;
import com.c360.setup.SetupService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The setup API over HTTP: admin-only, ProblemDetail errors, the draft / publish / rollback flow. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SetupApiTest {
    @LocalServerPort int port;
    @Autowired SetupService setup;
    @Autowired com.c360.pack.PackStore packs;
    private final JsonMapper json = JsonMapper.builder().build();

    @TestConfiguration
    static class StubZoho {
        @Bean @Primary
        CallerVerifier stubVerifier() {
            return token -> switch (token) {
                case "admin-flow" -> new Caller("orgflow", "u1", true, token);
                case "user-flow" -> new Caller("orgflow", "u2", false, token);
                case "admin-empty" -> new Caller("orgempty", "u3", true, token);
                case "user-empty" -> new Caller("orgempty", "u4", false, token);
                case "user-nolayout" -> new Caller("orgnolayout", "u5", false, token);
                default -> throw ApiAccessException.unauthorized("Your Zoho sign-in could not be verified.");
            };
        }
    }

    private HttpResponse<String> call(String method, String path, String token, String body) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/tenants" + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json");
        if (token != null) b.header("Authorization", "Zoho-oauthtoken " + token);
        return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ok(HttpResponse<String> r, int status) throws Exception {
        assertThat(r.statusCode()).as(r.body()).isEqualTo(status);
        return r.body() == null || r.body().isBlank() ? null : json.readTree(r.body());
    }

    @Test
    void setupEndpointsAreAdminOnlyAndOrgChecked() throws Exception {
        for (var p : new String[][] {{"GET", "/orgempty/setup/draft"}, {"PATCH", "/orgempty/setup/draft/overrides"},
                {"POST", "/orgempty/setup/draft/overrides"}, {"POST", "/orgempty/setup/draft/validate"},
                {"POST", "/orgempty/setup/draft/publish"}, {"DELETE", "/orgempty/setup/draft/discard"},
                {"POST", "/orgempty/setup/draft/discard"}, {"GET", "/orgempty/setup/versions"},
                {"POST", "/orgempty/setup/versions/1/activate"}, {"GET", "/orgempty/setup/audit"}}) {
            assertThat(call(p[0], p[1], null, "{}").statusCode()).as(p[0] + p[1]).isEqualTo(401);
            assertThat(call(p[0], p[1], "user-empty", "{}").statusCode()).as(p[0] + p[1]).isEqualTo(403);
            assertThat(call(p[0], p[1].replace("orgempty", "someoneelse"), "admin-empty", "{}").statusCode()).as(p[0] + p[1]).isEqualTo(403);
        }
    }

    @Test
    void draftIsAConflictBeforeAnyScan() throws Exception {
        var r = call("GET", "/orgempty/setup/draft", "admin-empty", null);
        assertThat(r.statusCode()).isEqualTo(409);
        assertThat(r.body()).contains("not set up");
    }

    @Test
    void draftOverridesPublishRollbackAndAuditFlow() throws Exception {
        setup.scan("orgflow", SetupConfigTest.bank());
        var loans = "Loans|lookup:Borrower";

        var draft = ok(call("GET", "/orgflow/setup/draft", "admin-flow", null), 200);
        var rev = draft.get("revision").asLong();
        assertThat(draft.get("domain").asText()).isEqualTo("banking");
        assertThat(draft.get("pack").get("holdings").size()).isEqualTo(1);
        assertThat(draft.get("liveVersion").isNull()).isTrue();
        assertThat(draft.get("validation").get("ok").asBoolean()).isTrue();
        assertThat(draft.get("maskFloor").toString()).contains("Contacts.Email");
        assertThat(draft.get("schema").get("customerCandidates").toString()).contains("Accounts");
        assertThat(draft.get("sources").get(0).get("id").asText()).isEqualTo(loans);

        // PATCH, then the POST alias; a stale revision is a 409; an unknown op or source is a 400.
        var patched = ok(call("PATCH", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev + ",\"ops\":[{\"op\":\"SET_LABEL\",\"sourceId\":\"" + loans + "\",\"label\":\"Credit\"}]}"), 200);
        var rev2 = patched.get("revision").asLong();
        assertThat(rev2).isGreaterThan(rev);
        assertThat(patched.get("pack").get("holdings").get(0).get("label").asText()).isEqualTo("Credit");
        assertThat(call("PATCH", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev + ",\"ops\":[{\"op\":\"SET_LABEL\",\"sourceId\":\"" + loans + "\",\"label\":\"X\"}]}").statusCode()).isEqualTo(409);
        assertThat(call("POST", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev2 + ",\"ops\":[{\"op\":\"EXPLODE\"}]}").statusCode()).isEqualTo(400);
        assertThat(call("POST", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev2 + ",\"ops\":[{\"op\":\"DISABLE_SOURCE\",\"sourceId\":\"Nope|Nope\"}]}").statusCode()).isEqualTo(400);
        var viaPost = ok(call("POST", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev2 + ",\"ops\":[{\"op\":\"ADD_MASK\",\"field\":\"Loans.EMI\"}]}"), 200);
        var rev3 = viaPost.get("revision").asLong();

        // An invalid draft: 422 with the validation list in `validation`.
        var bad = ok(call("POST", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev3 + ",\"ops\":[{\"op\":\"SET_FIELD\",\"sourceId\":\"" + loans + "\",\"role\":\"valueField\",\"field\":\"Loan_Type\"}]}"), 200);
        assertThat(bad.get("validation").get("ok").asBoolean()).isFalse();
        var rev4 = bad.get("revision").asLong();
        assertThat(ok(call("POST", "/orgflow/setup/draft/validate", "admin-flow", null), 200).get("errors").get(0).get("where").asText())
                .isEqualTo("holdings[" + loans + "].valueField");
        var refused = ok(call("POST", "/orgflow/setup/draft/publish", "admin-flow", "{\"revision\":" + rev4 + ",\"note\":\"n\"}"), 422);
        assertThat(refused.get("validation").get("errors").get(0).get("where").asText()).isEqualTo("holdings[" + loans + "].valueField");

        // Fix it, publish, and the widget config carries the version.
        var fixed = ok(call("POST", "/orgflow/setup/draft/overrides", "admin-flow",
                "{\"revision\":" + rev4 + ",\"ops\":[{\"op\":\"SET_FIELD\",\"sourceId\":\"" + loans + "\",\"role\":\"valueField\",\"field\":\"Outstanding_Amount\"}]}"), 200);
        var publish = "{\"revision\":" + fixed.get("revision").asLong() + ",\"note\":\"go live\"}";
        var published = ok(call("POST", "/orgflow/setup/draft/publish", "admin-flow", publish), 200);
        assertThat(published.get("version").asLong()).isEqualTo(1);
        assertThat(published.get("publishedBy").asText()).isEqualTo("u1");
        assertThat(call("POST", "/orgflow/setup/draft/publish", "admin-flow", publish).statusCode()).isEqualTo(409);
        var ui = ok(call("GET", "/orgflow/ui-config", "user-flow", null), 200);
        assertThat(ui.get("configVersion").asLong()).isEqualTo(1);
        assertThat(ui.has("panels")).isTrue();

        // A second version, then roll back to the first (same masks, so the rollback is allowed).
        var again = ok(call("GET", "/orgflow/setup/draft", "admin-flow", null), 200);
        assertThat(again.get("liveVersion").asLong()).isEqualTo(1);
        ok(call("POST", "/orgflow/setup/draft/publish", "admin-flow", "{\"revision\":" + again.get("revision").asLong() + ",\"note\":\"second\"}"), 200);
        var versions = ok(call("GET", "/orgflow/setup/versions", "admin-flow", null), 200);
        assertThat(versions.size()).isEqualTo(2);
        assertThat(versions.get(0).get("version").asLong()).isEqualTo(2);
        assertThat(versions.get(0).get("active").asBoolean()).isTrue();
        assertThat(ok(call("POST", "/orgflow/setup/versions/1/activate", "admin-flow", null), 200).get("version").asLong()).isEqualTo(1);
        assertThat(call("POST", "/orgflow/setup/versions/9/activate", "admin-flow", null).statusCode()).isEqualTo(404);

        var audit = ok(call("GET", "/orgflow/setup/audit?limit=50", "admin-flow", null), 200);
        assertThat(audit.toString()).contains("SCAN", "OVERRIDE", "PUBLISH", "ACTIVATE");
        assertThat(audit.get(0).has("at")).isTrue();

        // Discard: DELETE or the POST alias, both 204; the live version stays.
        assertThat(call("DELETE", "/orgflow/setup/draft/discard", "admin-flow", null).statusCode()).isEqualTo(204);
        assertThat(call("POST", "/orgflow/setup/draft/discard", "admin-flow", null).statusCode()).isEqualTo(204);
        assertThat(call("GET", "/orgflow/setup/draft", "admin-flow", null).statusCode()).isEqualTo(409);
        assertThat(call("GET", "/orgflow/ui-config", "user-flow", null).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/orgflow/setup/pack", "admin-flow", null).statusCode()).isEqualTo(200);
    }

    /** F6: a live pack saved without a layout must not turn ui-config into a 500. */
    @Test
    void uiConfigToleratesAPackWithoutALayout() throws Exception {
        packs.save(new com.c360.pack.DomainPack("orgnolayout", "generic", 0.5, com.c360.pack.DomainPack.Status.APPROVED,
                new com.c360.pack.DomainPack.CustomerSource("Contacts", java.util.Map.of("displayName", "Full_Name")),
                java.util.List.of(), java.util.List.of(), java.util.Set.of(), null, java.util.List.of()));
        var ui = ok(call("GET", "/orgnolayout/ui-config", "user-nolayout", null), 200);
        assertThat(ui.has("configVersion")).isTrue();
    }
}
