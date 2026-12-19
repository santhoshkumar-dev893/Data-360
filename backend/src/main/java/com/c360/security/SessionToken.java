package com.c360.security;

/**
 * Who is calling, as vouched for by the CRM. Minted by the c360_session Deluge function,
 * verified by {@link SessionTokenVerifier}.
 *
 * @param org     tenant ID (the CRM org's zgid, or its id when zgid is absent)
 * @param uid     CRM user ID
 * @param email   CRM user email
 * @param profile CRM profile name, e.g. "Administrator"
 * @param role    CRM role name
 * @param rid     record ID the token was issued for; empty for pages without a record (setup)
 * @param expMs   expiry, epoch milliseconds
 */
public record SessionToken(String org, String uid, String email, String profile, String role, String rid, long expMs) {}
