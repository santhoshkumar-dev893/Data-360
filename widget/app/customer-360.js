// <customer-360> : framework-free Web Component. Knows nothing about Zoho or any domain.
// It fetches the layout and the data from the API and renders the panels the layout asks for.
(function () {
  const esc = (v) => String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  // Never prints "null"/"undefined" or "[object Object]": missing and non-scalar values show a dash.
  const scalar = (v) => (v == null || typeof v === "object") ? "" : v;
  // panel.currency is an ISO code from the layout; INR stays the default. An invalid code falls back to INR.
  const fmt = (v, f, currency) => {
    if (v == null || typeof v === "object" || v === "") return "—";
    if (f === "inr" && typeof v === "number") {
      const code = /^[A-Za-z]{3}$/.test(currency || "") ? String(currency).toUpperCase() : "INR";
      try { return esc(new Intl.NumberFormat("en-IN", { style: "currency", currency: code, maximumFractionDigits: 0 }).format(v)); }
      catch (e) { return esc(v); }
    }
    return esc(v);
  };
  const get = (obj, path) => path.split(".").reduce((o, k) => (o == null ? o : o[k]), obj);
  const FIELD_LABELS = { displayName: "Name", organisation: "Organisation", segment: "Segment", email: "Email", phone: "Phone" };

  function section(title, inner, partial) {
    const el = document.createElement("section");
    el.className = "c360-panel";
    el.innerHTML = `<h3>${esc(title)}${partial ? ` <span class="c360-badge">partial</span>` : ""}</h3>${inner}`;
    return el;
  }

  // Per-source states from the 360 JSON "sources" array. Failed sources are never shown as "nothing found".
  const FAILED = { TIMEOUT: 1, SOURCE_ERROR: 1, RATE_LIMITED: 1 };
  const names = (list) => list.map((s) => esc(s.label || s.id)).join(", ");

  // Status notes for one panel ("holdings" | "timeline"); shown = rows actually displayed.
  function sourceStatus(data, panelName, shown) {
    const all = Array.isArray(data.sources) ? data.sources : [];
    const mine = all.filter((s) => s && s.panel === panelName);
    const denied = mine.filter((s) => s.state === "NO_PERMISSION");
    const failed = mine.filter((s) => FAILED[s.state]);
    const trunc = mine.filter((s) => s.truncated);
    const notes = [];
    if (denied.length) notes.push(`<p class="c360-note" data-kind="denied">No access to ${names(denied)}.</p>`);
    if (failed.length) notes.push(`<p class="error c360-note" data-kind="failed">Couldn't load ${names(failed)}. <button type="button" class="c360-retry" data-c360-retry>Retry</button></p>`);
    if (trunc.length) notes.push(`<p class="c360-note" data-kind="truncated">Showing the first ${esc(shown)}, more exist (${names(trunc)}).</p>`);
    const problem = denied.length + failed.length > 0;
    return { notes: notes.join(""), problem, partial: shown > 0 && problem };
  }

  // Rows, or the right message when there are none. "None found" only when no source failed.
  function body(rowsHtml, shown, st, emptyText) {
    if (shown > 0) return rowsHtml + st.notes;
    return (st.problem ? "" : `<p class="empty">${esc(emptyText)}</p>`) + st.notes;
  }

  const PANELS = {
    "profile-card": (panel, data, labels) => section(labels.customer || "Customer",
      `<dl>${panel.fields.map((f) => `<dt>${esc(FIELD_LABELS[f] || f)}</dt><dd>${esc(get(data.profile, f) || "—")}</dd>`).join("")}</dl>`),

    "holdings-table": (panel, data, labels) => {
      const rows = Array.isArray(data.holdings) ? data.holdings : [];
      const st = sourceStatus(data, "holdings", rows.length);
      const table = rows.length === 0 ? "" :
        `<table><thead><tr>${panel.columns.map((c) => `<th>${esc(c.title)}</th>`).join("")}</tr></thead>
       <tbody>${rows.map((h) => `<tr>${panel.columns.map((c) => `<td>${fmt(get(h, c.key), c.format, panel.currency)}</td>`).join("")}</tr>`).join("")}</tbody></table>`;
      return section(labels.holdings || "Holdings", body(table, rows.length, st, "None found."), st.partial);
    },

    "timeline": (panel, data, labels) => {
      const rows = (Array.isArray(data.timeline) ? data.timeline : []).slice(0, panel.limit || 20);
      const st = sourceStatus(data, "timeline", rows.length);
      const list = rows.length === 0 ? "" :
        `<ul class="timeline">${rows.map((e) =>
          `<li><span class="chip">${esc(scalar(e.channel))}</span> ${esc(scalar(e.summary))}<time>${esc([String(scalar(e.at)).slice(0, 10), String(scalar(e.kind))].filter(Boolean).join(" · "))}</time></li>`).join("")}</ul>`;
      return section(labels.timeline || "Timeline", body(list, rows.length, st, "No interactions found."), st.partial);
    },
  };

  const REQUEST_TIMEOUT_MS = 20000;
  // A tenant or customer id that was never resolved can arrive as the text "undefined" or "null".
  const usable = (v) => !!v && v !== "undefined" && v !== "null";

  class Customer360 extends HTMLElement {
    static get observedAttributes() { return ["customer-id", "tenant"]; }
    // How API calls are made. Inside Zoho CRM, widget.html swaps this for a call through the Zoho connection,
    // which adds the signed-in user's Zoho token. The plain fetch below only works against a local dev engine.
    request = fetchJson;
    attributeChangedCallback() { if (this.isConnected) this.load(); }
    connectedCallback() { this.load(); }
    disconnectedCallback() { this._seq = (this._seq || 0) + 1; if (this._abort) this._abort.abort(); }

    async load() {
      const apiBase = this.getAttribute("api-base");
      const customerId = this.getAttribute("customer-id");
      const tenant = this.getAttribute("tenant");
      if (!apiBase || !usable(customerId) || !usable(tenant)) {
        // Still invalidate any in-flight load so its older response cannot render over this state.
        this._seq = (this._seq || 0) + 1;
        if (this._abort) this._abort.abort();
        return;
      }
      // Sequence number: a slow older response must never overwrite a newer one.
      const seq = (this._seq = (this._seq || 0) + 1);
      if (this._abort) this._abort.abort();
      const ctl = (this._abort = new AbortController());
      const base = `${apiBase}/api/v1/tenants/${encodeURIComponent(tenant)}`;
      this.innerHTML = `<p class="loading" role="status" aria-live="polite">Loading…</p>`;
      try {
        const [config, data] = await withTimeout(Promise.all([
          this.request(`${base}/ui-config`, { signal: ctl.signal }),
          this.request(`${base}/customers/${encodeURIComponent(customerId)}/360`, { signal: ctl.signal }),
        ]), REQUEST_TIMEOUT_MS, ctl);
        if (seq !== this._seq) return;
        if (!config || !Array.isArray(config.panels) || !data || typeof data !== "object") throw new Error("Unexpected response from the engine");
        this.innerHTML = "";
        for (const panel of config.panels) {
          const render = PANELS[panel.type];
          if (render) this.append(render(panel, data, config.labels || {}));
        }
        for (const btn of this.querySelectorAll("[data-c360-retry]")) btn.addEventListener("click", () => this.load());
      } catch (err) {
        if (seq !== this._seq) return;
        if (err.status === 409) {
          this.innerHTML = `<p class="empty" role="status">Customer 360 isn't set up for this CRM yet. An admin can set it up from the Customer 360 settings page.</p>`;
        } else {
          this.innerHTML = `<p class="error" role="alert">Couldn't load the customer view. ${esc(err.message)} <button type="button" class="c360-retry" data-c360-retry>Retry</button></p>`;
          this.querySelector("[data-c360-retry]").addEventListener("click", () => this.load());
        }
      }
    }
  }

  // Rejects (and aborts the request) when the call takes too long. The Zoho connection hook cannot be aborted,
  // so the race is what guarantees the widget stops waiting.
  function withTimeout(promise, ms, controller) {
    let timer;
    const timeout = new Promise((_, reject) => {
      timer = setTimeout(() => { controller.abort(); const e = new Error("The request timed out"); e.status = 0; reject(e); }, ms);
    });
    return Promise.race([promise, timeout]).finally(() => clearTimeout(timer));
  }

  async function fetchJson(url, opts) {
    const r = await fetch(url, { headers: { Accept: "application/json" }, signal: opts && opts.signal });
    if (!r.ok) { const e = new Error(`${r.status} ${r.statusText}`); e.status = r.status; throw e; }
    return r.json();
  }

  customElements.define("customer-360", Customer360);
})();
