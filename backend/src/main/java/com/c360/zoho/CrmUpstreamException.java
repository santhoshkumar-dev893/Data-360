package com.c360.zoho;

import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * A failed call to the CRM, reduced to a kind. The message is generic on purpose: it never carries a token,
 * a value or a response body, so it is safe to log and to map to an HTTP error.
 */
public class CrmUpstreamException extends RuntimeException {
    public enum Kind { NO_PERMISSION, RATE_LIMITED, TIMEOUT, ERROR }

    private final Kind kind;

    public CrmUpstreamException(Kind kind) {
        super("CRM call failed: " + kind);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    /** Zoho answers 401/403 when the connection may not read, 429 when it is throttled; a stalled socket is a timeout. */
    public static CrmUpstreamException from(RestClientException e) {
        if (e instanceof RestClientResponseException r) {
            int s = r.getStatusCode().value();
            if (s == 401 || s == 403) return new CrmUpstreamException(Kind.NO_PERMISSION);
            if (s == 429) return new CrmUpstreamException(Kind.RATE_LIMITED);
            return new CrmUpstreamException(Kind.ERROR);
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SocketTimeoutException || t instanceof HttpTimeoutException) return new CrmUpstreamException(Kind.TIMEOUT);
        }
        return new CrmUpstreamException(Kind.ERROR);
    }
}
