// C360Session: gets a short-lived signed token from the CRM function c360_session and caches it.
// The token proves to the backend which org, user, profile and record this call is for.
window.C360Session = (function () {
  var cached = null;

  async function get(recordId) {
    var rid = recordId || "";
    if (cached && cached.rid === rid && cached.expMs - Date.now() > 60000) return cached;

    var resp = await ZOHO.CRM.FUNCTIONS.execute("c360_session", { arguments: JSON.stringify({ record_id: rid }) });
    var out = resp && resp.details && resp.details.output;
    var data;
    try {
      data = typeof out === "string" ? JSON.parse(out) : out;
    } catch (e) {
      throw new Error("The c360_session function returned something that is not JSON.");
    }
    if (!data || data.ok !== true) {
      throw new Error((data && data.error) || "The c360_session function failed. Is it saved in CRM under that name?");
    }
    cached = { tenant: data.tenant, token: data.token, user: data.user, expMs: Number(data.exp_ms), rid: rid };
    return cached;
  }

  function clear() { cached = null; }

  return { get: get, clear: clear };
})();
