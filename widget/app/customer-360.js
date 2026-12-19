// <customer-360> : framework-free Web Component. Knows nothing about Zoho or any domain.
// It fetches the layout and the data from the API and renders the panels the layout asks for.
(function () {
  const esc = (v) => String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const fmt = (v, f) => (f === "inr" && typeof v === "number")
    ? new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(v)
    : esc(v);
  const get = (obj, path) => path.split(".").reduce((o, k) => (o == null ? o : o[k]), obj);
  const FIELD_LABELS = { displayName: "Name", organisation: "Organisation", segment: "Segment", email: "Email", phone: "Phone" };

  function section(title, inner) {
    const el = document.createElement("section");
    el.className = "c360-panel";
    el.innerHTML = `<h3>${esc(title)}</h3>${inner}`;
    return el;
  }

  const PANELS = {
    "profile-card": (panel, data, labels) => section(labels.customer || "Customer",
      `<dl>${panel.fields.map((f) => `<dt>${esc(FIELD_LABELS[f] || f)}</dt><dd>${esc(get(data.profile, f) || "—")}</dd>`).join("")}</dl>`),

    "holdings-table": (panel, data, labels) => section(labels.holdings || "Holdings",
      data.holdings.length === 0 ? `<p class="empty">Nothing to show.</p>` :
      `<table><thead><tr>${panel.columns.map((c) => `<th>${esc(c.title)}</th>`).join("")}</tr></thead>
       <tbody>${data.holdings.map((h) => `<tr>${panel.columns.map((c) => `<td>${fmt(get(h, c.key), c.format)}</td>`).join("")}</tr>`).join("")}</tbody></table>`),

    "timeline": (panel, data, labels) => section(labels.timeline || "Timeline",
      data.timeline.length === 0 ? `<p class="empty">No interactions yet.</p>` :
      `<ul class="timeline">${data.timeline.slice(0, panel.limit || 20).map((e) =>
        `<li><span class="chip">${esc(e.channel)}</span> ${esc(e.summary)}<time>${esc((e.at || "").slice(0, 10))} · ${esc(e.kind || "")}</time></li>`).join("")}</ul>`),
  };

  class Customer360 extends HTMLElement {
    static get observedAttributes() { return ["customer-id", "tenant"]; }
    attributeChangedCallback() { if (this.isConnected) this.load(); }
    connectedCallback() { this.load(); }

    async load() {
      const apiBase = this.getAttribute("api-base");
      const customerId = this.getAttribute("customer-id");
      const tenant = this.getAttribute("tenant");
      if (!apiBase || !customerId || !tenant) return;
      const base = `${apiBase}/api/v1/tenants/${encodeURIComponent(tenant)}`;
      this.innerHTML = `<p class="loading">Loading…</p>`;
      try {
        // The host page sets getSession(); it returns the signed token for this org, user and record.
        const session = typeof this.getSession === "function" ? await this.getSession() : null;
        const headers = session ? { Authorization: `Bearer ${session.token}` } : {};
        const [config, data] = await Promise.all([
          fetchJson(`${base}/ui-config`, headers),
          fetchJson(`${base}/customers/${encodeURIComponent(customerId)}/360`, headers),
        ]);
        this.innerHTML = "";
        for (const panel of config.panels) {
          const render = PANELS[panel.type];
          if (render) this.append(render(panel, data, config.labels || {}));
        }
      } catch (err) {
        this.innerHTML = err.status === 409
          ? `<p class="empty">Customer 360 isn't set up for this CRM yet. An admin can set it up from the Customer 360 settings page.</p>`
          : err.status === 401 || err.status === 403
            ? `<p class="error">Customer 360 couldn't confirm your session (${esc(err.code || err.status)}). Reload the page; if it keeps happening, ask your admin.</p>`
            : `<p class="error">Couldn't load the customer view. ${esc(err.message)}</p>`;
      }
    }
  }

  async function fetchJson(url, headers) {
    const r = await fetch(url, { headers: Object.assign({ Accept: "application/json" }, headers || {}) });
    if (!r.ok) {
      const e = new Error(`${r.status} ${r.statusText}`);
      e.status = r.status;
      try { e.code = (await r.json()).code; } catch (_) { /* body was not JSON */ }
      throw e;
    }
    return r.json();
  }

  customElements.define("customer-360", Customer360);
})();
