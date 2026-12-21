package com.c360.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.c360.zoho.CrmUpstreamException;
import com.c360.zoho.CrmUpstreamException.Kind;
import org.junit.jupiter.api.Test;

class ApiErrorsTest {
    private final ApiErrors errors = new ApiErrors();

    @Test
    void zohoRefusalsAndThrottlingKeepTheirMeaning() {
        assertThat(errors.upstream(new CrmUpstreamException(Kind.NO_PERMISSION)).getStatus()).isEqualTo(403);
        assertThat(errors.upstream(new CrmUpstreamException(Kind.RATE_LIMITED)).getStatus()).isEqualTo(429);
    }

    @Test
    void otherUpstreamFailuresAreBadGatewayWithAGenericMessage() {
        for (var kind : new Kind[] {Kind.ERROR, Kind.TIMEOUT}) {
            var p = errors.upstream(new CrmUpstreamException(kind));
            assertThat(p.getStatus()).isEqualTo(502);
            assertThat(p.getDetail()).isNotBlank().doesNotContain("CRM call failed").doesNotContain("ERROR").doesNotContain("TIMEOUT");
        }
    }
}
