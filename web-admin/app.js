(() => {
  const STORE_API = "retailpro_admin_api_base";
  const STORE_ACCESS = "retailpro_admin_access";
  const STORE_REFRESH = "retailpro_admin_refresh";
  const STORE_USER = "retailpro_admin_user";

  const $ = (id) => document.getElementById(id);
  let activeTab = "dashboard";

  function defaultApiBase() {
    const saved = localStorage.getItem(STORE_API);
    if (saved) return saved.replace(/\/+$/, "");
    if (window.RETAILPRO_API_BASE) return window.RETAILPRO_API_BASE.replace(/\/+$/, "");
    return window.location.origin + "/api";
  }

  function getApiBase() {
    return defaultApiBase();
  }

  function isCrossOriginHosting() {
    return window.location.pathname === "/" && !window.location.pathname.startsWith("/admin");
  }

  function clearSession() {
    sessionStorage.removeItem(STORE_ACCESS);
    sessionStorage.removeItem(STORE_REFRESH);
    sessionStorage.removeItem(STORE_USER);
  }

  function fmtINR(num) {
    const n = Number(num || 0);
    return "₹" + n.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  async function apiFetch(path, opts = {}, retry = true) {
    const headers = Object.assign({ "Accept": "application/json" }, opts.headers || {});
    if (opts.body && !(opts.body instanceof FormData)) {
      headers["Content-Type"] = "application/json";
    }
    const token = sessionStorage.getItem(STORE_ACCESS);
    if (token && !opts.skipAuth) {
      headers["Authorization"] = "Bearer " + token;
    }

    const res = await fetch(getApiBase() + path, Object.assign({}, opts, { headers }));
    if (res.status === 401 && retry && sessionStorage.getItem(STORE_REFRESH)) {
      const ok = await refreshAccessToken();
      if (ok) return apiFetch(path, opts, false);
      clearSession();
      showAuth();
      throw new Error("Session expired. Please sign in again.");
    }
    return res;
  }

  async function refreshAccessToken() {
    const rt = sessionStorage.getItem(STORE_REFRESH);
    if (!rt) return false;
    try {
      const res = await fetch(getApiBase() + "/auth/refresh", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Accept": "application/json" },
        body: JSON.stringify({ refresh_token: rt }),
      });
      if (!res.ok) return false;
      const body = await res.json();
      if (body && body.success && body.data) {
        sessionStorage.setItem(STORE_ACCESS, body.data.access_token || body.data.token);
        if (body.data.refresh_token) sessionStorage.setItem(STORE_REFRESH, body.data.refresh_token);
        return true;
      }
    } catch (_) {}
    return false;
  }

  async function apiJson(path, opts = {}) {
    const res = await apiFetch(path, opts);
    const body = await res.json().catch(() => ({ success: false, message: "Invalid server response" }));
    if (!res.ok || !body.success) {
      throw new Error(body.message || "Request failed (" + res.status + ")");
    }
    return body.data;
  }

  function renderTable(tableEl, columns, rows) {
    tableEl.textContent = "";
    const thead = document.createElement("thead");
    const hr = document.createElement("tr");
    columns.forEach((col) => {
      const th = document.createElement("th");
      th.textContent = col.label;
      hr.appendChild(th);
    });
    thead.appendChild(hr);
    tableEl.appendChild(thead);

    const tbody = document.createElement("tbody");
    if (!rows || rows.length === 0) {
      const tr = document.createElement("tr");
      const td = document.createElement("td");
      td.colSpan = columns.length;
      td.textContent = "No records found.";
      tr.appendChild(td);
      tbody.appendChild(tr);
    } else {
      rows.forEach((row) => {
        const tr = document.createElement("tr");
        columns.forEach((col) => {
          const td = document.createElement("td");
          if (col.render) {
            col.render(td, row);
          } else {
            td.textContent = row[col.key] ?? "";
          }
          tr.appendChild(td);
        });
        tbody.appendChild(tr);
      });
    }
    tableEl.appendChild(tbody);
  }

  function showAuth() {
    $("appView").classList.add("hidden");
    $("authView").classList.remove("hidden");
    if (isCrossOriginHosting() || localStorage.getItem(STORE_API)) {
      $("apiOverrideGroup").classList.remove("hidden");
    }
    $("apiBaseInput").value = getApiBase();
  }

  function showApp() {
    $("authView").classList.add("hidden");
    $("appView").classList.remove("hidden");
    const user = JSON.parse(sessionStorage.getItem(STORE_USER) || "{}");
    $("shopBadge").textContent = user.shop_name || "RetailPro Electricals";
    $("userBadge").textContent = (user.full_name || user.username || "User") + " (" + (user.role || "staff") + ")";
    checkHealth();
    loadActiveTab();
  }

  async function checkHealth() {
    const pill = $("healthPill");
    try {
      const data = await apiJson("/health", { skipAuth: true });
      pill.textContent = data.status === "healthy" ? "Cloud Connected" : "Degraded";
      pill.className = "pill ok";
    } catch (_) {
      pill.textContent = "Connection Error";
      pill.className = "pill err";
    }
  }

  async function loadDashboard() {
    const d = await apiJson("/analytics/dashboard");
    const grid = $("kpiGrid");
    grid.textContent = "";
    [
      ["Today Sales", fmtINR(d.today_sales)],
      ["Today Profit", fmtINR(d.today_profit)],
      ["Today Bills", String(d.today_bills_count || 0)],
      ["Customer Dues", fmtINR(d.outstanding_payments)],
      ["Active Products", String(d.total_products || 0)],
      ["Expiring Warranties", String(d.expiring_warranties_count || 0)],
    ].forEach(([label, val]) => {
      const card = document.createElement("div");
      card.className = "kpi-card";
      const lbl = document.createElement("div");
      lbl.className = "kpi-label";
      lbl.textContent = label;
      const v = document.createElement("div");
      v.className = "kpi-val";
      v.textContent = val;
      card.appendChild(lbl);
      card.appendChild(v);
      grid.appendChild(card);
    });

    renderTable($("lowStockTable"), [
      { key: "name", label: "Product" },
      { key: "brand", label: "Brand" },
      { key: "barcode", label: "Barcode" },
      { key: "quantity", label: "Stock" },
      { key: "stock_status", label: "Status" },
    ], d.low_stock_alerts || []);
  }

  async function loadProducts() {
    const q = encodeURIComponent($("productSearch").value.trim());
    const items = await apiJson("/products?page=1&per_page=100&search=" + q);
    renderTable($("productsTable"), [
      { key: "name", label: "Product" },
      { key: "brand", label: "Brand" },
      { key: "barcode", label: "Barcode" },
      { key: "selling_price", label: "Price", render: (td, r) => { td.textContent = fmtINR(r.selling_price); } },
      { key: "quantity", label: "Stock", render: (td, r) => { td.textContent = r.quantity + " " + (r.unit || "pcs"); } },
      { key: "stock_status", label: "Status" },
      {
        key: "actions", label: "Actions", render: (td, r) => {
          const btnAdd = document.createElement("button");
          btnAdd.className = "btn small secondary";
          btnAdd.textContent = "+5 Stock";
          btnAdd.onclick = async () => {
            await apiJson("/products/" + r.id, { method: "PUT", body: JSON.stringify({ add_stock: 5 }) });
            loadProducts();
          };
          const btnEdit = document.createElement("button");
          btnEdit.className = "btn small primary";
          btnEdit.style.marginLeft = "6px";
          btnEdit.textContent = "Edit";
          btnEdit.onclick = () => openProductModal(r);
          td.appendChild(btnAdd);
          td.appendChild(btnEdit);
        }
      }
    ], items);
  }

  async function loadBills() {
    const q = encodeURIComponent($("billSearch").value.trim());
    const items = await apiJson("/bills?page=1&per_page=50&search=" + q);
    renderTable($("billsTable"), [
      { key: "invoice_number", label: "Invoice #" },
      { key: "customer_name", label: "Customer" },
      { key: "payment_status", label: "Status" },
      { key: "total_amount", label: "Total", render: (td, r) => { td.textContent = fmtINR(r.total_amount); } },
      { key: "billed_at", label: "Date" },
      {
        key: "pdf", label: "PDF", render: (td, r) => {
          const b = document.createElement("button");
          b.className = "btn small secondary";
          b.textContent = "Download PDF";
          b.onclick = async () => {
            const res = await apiFetch("/bills/" + r.id + "/invoice?format=pdf");
            const blob = await res.blob();
            const url = URL.createObjectURL(blob);
            window.open(url, "_blank");
          };
          td.appendChild(b);
        }
      }
    ], items);
  }

  async function loadCustomers() {
    const items = await apiJson("/customers?page=1&per_page=100");
    renderTable($("customersTable"), [
      { key: "name", label: "Name" },
      { key: "phone", label: "Phone" },
      { key: "total_purchases", label: "Purchases", render: (td, r) => { td.textContent = fmtINR(r.total_purchases); } },
      { key: "outstanding_balance", label: "Due", render: (td, r) => { td.textContent = fmtINR(r.outstanding_balance); } },
      { key: "loyalty_points", label: "Points" },
    ], items);
  }

  async function loadSuppliers() {
    const items = await apiJson("/suppliers");
    renderTable($("suppliersTable"), [
      { key: "name", label: "Supplier" },
      { key: "contact_person", label: "Contact" },
      { key: "phone", label: "Phone" },
      { key: "product_count", label: "Products" },
      { key: "outstanding_balance", label: "Payable", render: (td, r) => { td.textContent = fmtINR(r.outstanding_balance); } },
    ], items);
  }

  async function loadOperations() {
    const w = await apiJson("/warranties");
    renderTable($("warrantiesTable"), [
      { key: "product_name", label: "Product" },
      { key: "serial_number", label: "Serial #" },
      { key: "customer_name", label: "Customer" },
      { key: "expiry_date", label: "Expiry" },
      { key: "status", label: "Status" },
    ], w);
    try {
      const logs = await apiJson("/settings/audit-logs?page=1&per_page=50");
      renderTable($("auditTable"), [
        { key: "created_at", label: "Time" },
        { key: "user_name", label: "User" },
        { key: "action", label: "Action" },
        { key: "details", label: "Details" },
      ], logs);
    } catch (ex) {
      renderTable($("auditTable"), [{ key: "msg", label: "Notice" }], [{ msg: ex.message }]);
    }
  }

  function loadActiveTab() {
    if (activeTab === "dashboard") return loadDashboard();
    if (activeTab === "products") return loadProducts();
    if (activeTab === "bills") return loadBills();
    if (activeTab === "customers") return loadCustomers();
    if (activeTab === "suppliers") return loadSuppliers();
    if (activeTab === "operations") return loadOperations();
  }

  function openProductModal(p) {
    $("prodError").classList.add("hidden");
    $("prodId").value = p ? p.id : "";
    $("productDialogTitle").textContent = p ? "Edit Product" : "Add Product";
    $("prodName").value = p ? p.name : "";
    $("prodBrand").value = p ? (p.brand || "") : "";
    $("prodModel").value = p ? (p.model_number || "") : "";
    $("prodBarcode").value = p ? (p.barcode || "") : "";
    $("prodCost").value = p ? p.purchase_price : "";
    $("prodPrice").value = p ? p.selling_price : "";
    $("prodGst").value = p ? p.gst_percent : 18;
    $("prodQty").value = p ? p.quantity : 0;
    $("prodAddStock").value = 0;
    $("prodWarranty").value = p ? p.warranty_months : 12;
    $("productDialog").showModal();
  }

  $("toggleApiConfigBtn").onclick = () => $("apiOverrideGroup").classList.toggle("hidden");
  $("addProductBtn").onclick = () => openProductModal(null);
  $("cancelProdBtn").onclick = () => $("productDialog").close();
  $("refreshBtn").onclick = () => { checkHealth(); loadActiveTab(); };
  $("productSearch").oninput = () => { if (activeTab === "products") loadProducts(); };
  $("billSearch").oninput = () => { if (activeTab === "bills") loadBills(); };

  document.querySelectorAll(".nav-btn").forEach((btn) => {
    btn.onclick = () => {
      document.querySelectorAll(".nav-btn").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      activeTab = btn.dataset.tab;
      $("pageTitle").textContent = btn.textContent;
      document.querySelectorAll(".tab-panel").forEach((p) => p.classList.add("hidden"));
      $("tab-" + activeTab).classList.remove("hidden");
      loadActiveTab();
    };
  });

  $("loginForm").onsubmit = async (e) => {
    e.preventDefault();
    $("authError").classList.add("hidden");
    const customApi = $("apiBaseInput").value.trim();
    if (customApi && customApi !== window.location.origin + "/api") {
      localStorage.setItem(STORE_API, customApi.replace(/\/+$/, ""));
    }
    try {
      const data = await apiJson("/auth/login", {
        method: "POST",
        skipAuth: true,
        body: JSON.stringify({
          username: $("loginUsername").value.trim(),
          password: $("loginPassword").value,
        }),
      });
      sessionStorage.setItem(STORE_ACCESS, data.access_token || data.token);
      if (data.refresh_token) sessionStorage.setItem(STORE_REFRESH, data.refresh_token);
      sessionStorage.setItem(STORE_USER, JSON.stringify(data.user || {}));
      showApp();
    } catch (ex) {
      $("authError").textContent = ex.message;
      $("authError").classList.remove("hidden");
    }
  };

  $("productForm").onsubmit = async (e) => {
    e.preventDefault();
    $("prodError").classList.add("hidden");
    const id = $("prodId").value;
    const payload = {
      name: $("prodName").value.trim(),
      brand: $("prodBrand").value.trim() || null,
      model_number: $("prodModel").value.trim() || null,
      purchase_price: Number($("prodCost").value || 0),
      selling_price: Number($("prodPrice").value || 0),
      gst_percent: Number($("prodGst").value || 0),
      quantity: Number($("prodQty").value || 0),
      warranty_months: Number($("prodWarranty").value || 0),
    };
    const bc = $("prodBarcode").value.trim();
    if (bc) payload.barcode = bc;
    const addStock = Number($("prodAddStock").value || 0);
    if (id && addStock > 0) payload.add_stock = addStock;

    try {
      await apiJson(id ? "/products/" + id : "/products", {
        method: id ? "PUT" : "POST",
        body: JSON.stringify(payload),
      });
      $("productDialog").close();
      loadProducts();
    } catch (ex) {
      $("prodError").textContent = ex.message;
      $("prodError").classList.remove("hidden");
    }
  };

  $("logoutBtn").onclick = async () => {
    try {
      await apiFetch("/auth/logout", {
        method: "POST",
        body: JSON.stringify({ refresh_token: sessionStorage.getItem(STORE_REFRESH) }),
      });
    } catch (_) {}
    clearSession();
    showAuth();
  };

  if (sessionStorage.getItem(STORE_ACCESS)) {
    showApp();
  } else {
    showAuth();
  }
})();
