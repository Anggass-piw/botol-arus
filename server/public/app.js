/* GAMARASA · Peta Estafet Nusantara — dashboard publik BOTOL ARUS */
(() => {
  'use strict';

  const state = {
    meta: null,
    reports: [],
    stats: null,
    filter: 'SEMUA',
    activeId: null,
    map: null,
    layerGroup: null,
    markers: new Map(),
    corridorIndex: new Map(),
    routes: new Map(),
    adminToken: sessionStorage.getItem('botol_arus_admin_token') || '',
  };

  const $ = (id) => document.getElementById(id);
  const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

  function toast(message) {
    const el = $('toast');
    el.textContent = message;
    el.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => { el.hidden = true; }, 3200);
  }

  async function api(path, options = {}) {
    const headers = { ...(options.headers || {}) };
    if (options.body) headers['Content-Type'] = 'application/json';
    const response = await fetch(path, { ...options, headers });
    let data = null;
    try { data = await response.json(); } catch { data = null; }
    if (!response.ok) {
      const error = new Error(data?.error || `http_${response.status}`);
      error.status = response.status;
      error.data = data;
      throw error;
    }
    return data;
  }

  function formatNumber(value) {
    return new Intl.NumberFormat('id-ID').format(Number(value || 0));
  }

  function formatDuration(report) {
    if (!report.transit_hours) return 'kurang dari 1 jam';
    if (report.transit_hours < 24) return `${Math.round(report.transit_hours)} jam`;
    const days = report.transit_days >= 1 ? Math.round(report.transit_days * 10) / 10 : 1;
    return `${String(days).replace('.', ',')} hari`;
  }

  function priorityLabel(tier) {
    return tier === 1 ? 'P1 · Darurat' : tier === 2 ? 'P2 · Layanan' : 'P3 · Komunitas';
  }

  function relativeTime(epochSeconds) {
    if (!epochSeconds) return '—';
    const diff = Math.max(0, Math.floor(Date.now() / 1000) - epochSeconds);
    if (diff < 60) return 'baru saja';
    if (diff < 3600) return `${Math.floor(diff / 60)} menit lalu`;
    if (diff < 86400) return `${Math.floor(diff / 3600)} jam lalu`;
    return `${Math.floor(diff / 86400)} hari lalu`;
  }

  function categoryLabel(category) {
    return ({ LOGISTIK: 'Logistik', KESEHATAN: 'Kesehatan', FASILITAS: 'Fasilitas', KOMUNITAS: 'Komunitas' })[category] || category || 'Laporan';
  }

  function setServerPill(online, label) {
    const pill = $('serverPill');
    pill.classList.toggle('offline', !online);
    pill.querySelector('span').textContent = online ? (label || 'Server aktif') : 'Server tidak terjangkau';
  }

  async function loadMeta() {
    const meta = await api('/api/v1/meta');
    state.meta = meta;
    state.corridorIndex = new Map((meta.corridors || []).map((c) => [c.id, c]));
    $('keyFingerprint').textContent = `Kunci server: ${meta.server_key_fingerprint}…`;
    $('protocolNote').textContent = `Protokol v${meta.protocol} · X25519 + AES-256-GCM · Ed25519 · PoW ${meta.pow_difficulty_public} nol`;
    if (state.map) renderRoutes();
  }

  async function loadStats() {
    const stats = await api('/api/v1/stats');
    state.stats = stats;
    $('statReceived').textContent = formatNumber(stats.bundles_received);
    $('statPublished').textContent = formatNumber(stats.reports_published);
    $('statDuplicates').textContent = formatNumber(stats.duplicates_blocked);
    $('statPending').textContent = formatNumber(stats.reports_pending);
    const badge = $('pendingBadge');
    badge.hidden = !stats.reports_pending;
    badge.textContent = String(stats.reports_pending || 0);
    const now = new Date((stats.server_time || Math.floor(Date.now() / 1000)) * 1000);
    $('serverTime').textContent = now.toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Jakarta' }) + ' WIB';
  }

  async function loadReports() {
    const data = await api('/api/v1/reports');
    state.reports = data.reports || [];
    renderFilters();
    renderReports();
    renderRoutes();
  }

  function renderFilters() {
    const categories = ['SEMUA', 'LOGISTIK', 'KESEHATAN', 'FASILITAS', 'KOMUNITAS'];
    const host = $('filters');
    host.innerHTML = '';
    for (const category of categories) {
      const count = category === 'SEMUA' ? state.reports.length : state.reports.filter((r) => r.category === category).length;
      const button = document.createElement('button');
      button.type = 'button';
      button.className = `filter-chip${state.filter === category ? ' active' : ''}`;
      button.textContent = `${category === 'SEMUA' ? 'Semua' : categoryLabel(category)} ${count}`;
      button.setAttribute('role', 'tab');
      button.setAttribute('aria-selected', state.filter === category ? 'true' : 'false');
      button.addEventListener('click', () => {
        state.filter = category;
        renderFilters();
        renderReports();
      });
      host.appendChild(button);
    }
  }

  function mediaMarkup(report) {
    if (!report.media_b64 || !report.media_mime) return '';
    if (report.media_mime.startsWith('image/')) {
      return `<img class="report-media" src="data:${esc(report.media_mime)};base64,${esc(report.media_b64)}" alt="Lampiran foto: ${esc(report.title)}" loading="lazy">`;
    }
    if (report.media_mime.startsWith('audio/')) {
      return `<audio class="report-media audio" controls preload="none" src="data:${esc(report.media_mime)};base64,${esc(report.media_b64)}"></audio>`;
    }
    return '';
  }

  function reportCard(report) {
    const card = document.createElement('article');
    card.className = `report-card${state.activeId === report.id ? ' active' : ''}`;
    card.tabIndex = 0;
    card.dataset.id = report.id;
    const hops = (report.hop_log || []).map((hop, index) => {
      const node = `<span class="hop-node"><i></i>${esc(hop.name || hop.corridor)}</span>`;
      return index === 0 ? node : `<span class="hop-arrow">→</span>${node}`;
    }).join('');
    card.innerHTML = `
      <div class="report-top">
        <span class="chip chip-${esc((report.category || '').toLowerCase())}">${esc(categoryLabel(report.category))}</span>
        <span class="chip chip-p${report.priority_tier}">${esc(priorityLabel(report.priority_tier))}</span>
        ${report.channel_type === 'ALERT' ? '<span class="chip chip-alert">Alert warga</span>' : ''}
        ${report.duplicate_count > 0 ? `<span class="dup-note">${report.duplicate_count} salinan ganda dibuang</span>` : ''}
      </div>
      <h3 class="report-title">${esc(report.title)}</h3>
      ${mediaMarkup(report)}
      <p class="report-body">${esc(report.body)}</p>
      ${report.action ? `<div class="report-action"><b>Aksi</b><span>${esc(report.action)}</span></div>` : ''}
      <div class="report-metrics">
        <span><b>${report.hop_count}</b> hop koridor</span>
        <span><b>${formatNumber(report.distance_km)}</b> km</span>
        <span><b>${esc(formatDuration(report))}</b> di jalan</span>
      </div>
      <div class="hop-route">${hops}</div>
      <div class="report-byline">
        <span>Oleh <strong>${esc(report.alias || 'Warga Nusantara')}</strong></span>
        <span>${esc(relativeTime(report.published_at || report.received_at))}</span>
      </div>
    `;
    const focusOn = () => focusReport(report.id, true);
    card.addEventListener('click', focusOn);
    card.addEventListener('keydown', (event) => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); focusOn(); } });
    return card;
  }

  function renderReports() {
    const host = $('reports');
    host.innerHTML = '';
    const visible = state.filter === 'SEMUA' ? state.reports : state.reports.filter((r) => r.category === state.filter);
    $('emptyReports').hidden = visible.length > 0;
    for (const report of visible) host.appendChild(reportCard(report));
  }

  function focusReport(id, scroll) {
    state.activeId = state.activeId === id && !scroll ? null : id;
    document.querySelectorAll('.report-card').forEach((el) => el.classList.toggle('active', el.dataset.id === state.activeId));
    highlightOnMap();
    if (state.activeId && scroll && state.map) {
      const route = state.routes.get(state.activeId);
      if (route) {
        state.map.flyToBounds(route.polyline.getBounds(), { padding: [42, 42], maxZoom: 6, duration: 0.7 });
        route.polyline.openPopup();
        $('map').scrollIntoView({ behavior: 'smooth', block: 'center' });
      }
    }
  }

  function initMap() {
    if (typeof window.L === 'undefined') {
      $('map').hidden = true;
      $('mapFallback').hidden = false;
      return;
    }
    state.map = L.map('map', { zoomControl: true, scrollWheelZoom: false, minZoom: 4, maxZoom: 11, attributionControl: true });
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '&copy; OpenStreetMap contributors',
      maxZoom: 19,
      crossOrigin: true,
    }).addTo(state.map);
    state.layerGroup = L.layerGroup().addTo(state.map);
    state.map.fitBounds([[-11.5, 94], [6.5, 142]], { padding: [16, 16] });
    state.map.on('click', () => {
      if (state.activeId) {
        state.activeId = null;
        document.querySelectorAll('.report-card').forEach((el) => el.classList.remove('active'));
        highlightOnMap();
      }
    });
    renderRoutes();
  }

  function renderRoutes() {
    if (!state.map || !state.layerGroup) return;
    state.layerGroup.clearLayers();
    state.routes.clear();
    state.markers.clear();
    for (const report of state.reports) {
      const hops = (report.hop_log || []);
      const points = [];
      const seen = new Set();
      for (const hop of hops) {
        const corridor = state.corridorIndex.get(hop.corridor);
        if (!corridor) continue;
        points.push([corridor.lat, corridor.lon]);
        if (!seen.has(hop.corridor)) {
          seen.add(hop.corridor);
          const marker = L.circleMarker([corridor.lat, corridor.lon], {
            radius: 6,
            color: '#ffffff',
            weight: 2,
            fillColor: corridor.kind === 'island' ? '#f4774f' : '#1fa89a',
            fillOpacity: 0.95,
          });
          marker.bindPopup(`
            <div class="popup-kicker">${esc(corridor.kind === 'island' ? 'Pulau / wilayah asal' : 'Koridor transit')}</div>
            <div class="popup-title">${esc(corridor.name)}</div>
            <div class="popup-meta">${seen.size} titik pada rute ini</div>
          `);
          marker.addTo(state.layerGroup);
          if (!state.markers.has(hop.corridor)) state.markers.set(hop.corridor, []);
          state.markers.get(hop.corridor).push(marker);
        }
      }
      if (points.length < 2) continue;
      const polyline = L.polyline(points, {
        color: '#f4774f',
        weight: 2.5,
        opacity: 0.55,
        dashArray: '3 7',
        lineCap: 'round',
      }).addTo(state.layerGroup);
      polyline.bindPopup(`
        <div class="popup-kicker">${esc(categoryLabel(report.category))} · ${esc(priorityLabel(report.priority_tier))}</div>
        <div class="popup-title">${esc(report.title)}</div>
        <div class="popup-meta"><b>${report.hop_count} hop</b> · ${formatNumber(report.distance_km)} km · ${esc(formatDuration(report))} di jalan</div>
      `);
      polyline.on('click', (event) => {
        L.DomEvent.stopPropagation(event);
        state.activeId = report.id;
        document.querySelectorAll('.report-card').forEach((el) => el.classList.toggle('active', el.dataset.id === report.id));
        highlightOnMap();
        const card = document.querySelector(`.report-card[data-id="${report.id}"]`);
        if (card) card.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      });
      state.routes.set(report.id, { polyline, points });
    }
    highlightOnMap();
  }

  function highlightOnMap() {
    for (const [id, route] of state.routes) {
      const active = id === state.activeId;
      const dimmed = state.activeId && !active;
      route.polyline.setStyle({
        color: active ? '#f4774f' : '#1fa89a',
        weight: active ? 5 : 2.5,
        opacity: dimmed ? 0.18 : (active ? 0.95 : 0.5),
        dashArray: active ? null : '3 7',
      });
      if (active) route.polyline.bringToFront();
    }
    for (const markerList of state.markers.values()) {
      for (const marker of markerList) marker.setStyle({ opacity: state.activeId ? 0.95 : 1, fillOpacity: state.activeId ? 0.95 : 0.9 });
    }
  }

  // ---------- Moderasi ----------
  async function openModeration() {
    const dialog = $('moderationDialog');
    $('adminToken').value = state.adminToken;
    $('moderationMsg').hidden = true;
    $('moderationList').innerHTML = '';
    if (!dialog.open) dialog.showModal();
    if (state.adminToken) await loadModerationQueue();
  }

  function moderationMessage(message) {
    const el = $('moderationMsg');
    el.textContent = message;
    el.hidden = !message;
  }

  async function loadModerationQueue() {
    moderationMessage('');
    const list = $('moderationList');
    list.innerHTML = '<div class="mod-empty">Memuat antrean…</div>';
    try {
      const data = await api('/api/v1/admin/reports?status=pending', { headers: { Authorization: `Bearer ${state.adminToken}` } });
      renderModerationQueue(data.reports || []);
    } catch (error) {
      list.innerHTML = '';
      moderationMessage(error.status === 401 ? 'Token admin tidak cocok. Coba token dari env ADMIN_TOKEN server.' : 'Antrean gagal dimuat. Cek koneksi ke server.');
    }
  }

  function renderModerationQueue(reports) {
    const list = $('moderationList');
    list.innerHTML = '';
    if (!reports.length) {
      list.innerHTML = '<div class="mod-empty">Antrean bersih. Tidak ada laporan yang menunggu tinjauan.</div>';
      return;
    }
    for (const report of reports) {
      const item = document.createElement('article');
      item.className = 'mod-item';
      const reasons = (report.moderation_reasons || []).map((r) => `<span class="mod-reason">${esc(r)}</span>`).join('');
      item.innerHTML = `
        <div class="report-top">
          <span class="chip chip-${esc((report.category || '').toLowerCase())}">${esc(categoryLabel(report.category))}</span>
          <span class="chip chip-p${report.priority_tier}">${esc(priorityLabel(report.priority_tier))}</span>
        </div>
        <h4>${esc(report.title)}</h4>
        <p>${esc(report.body)}</p>
        ${report.action ? `<p><strong>Aksi:</strong> ${esc(report.action)}</p>` : ''}
        <div class="mod-reasons">${reasons}</div>
        <div class="report-metrics"><span>Oleh <b>${esc(report.alias || 'Warga Nusantara')}</b></span><span><b>${report.hop_count}</b> hop</span><span><b>${formatNumber(report.distance_km)}</b> km</span></div>
        <div class="mod-actions" style="margin-top:.7rem">
          <button class="btn btn-dark btn-sm" data-decision="publish" type="button">Terbitkan</button>
          <button class="btn btn-outline btn-sm" data-decision="reject" type="button">Tolak</button>
        </div>
      `;
      item.querySelectorAll('[data-decision]').forEach((button) => {
        button.addEventListener('click', async () => {
          button.disabled = true;
          try {
            await api(`/api/v1/admin/reports/${report.id}/moderate`, {
              method: 'POST',
              headers: { Authorization: `Bearer ${state.adminToken}` },
              body: JSON.stringify({ decision: button.dataset.decision }),
            });
            toast(button.dataset.decision === 'publish' ? 'Laporan diterbitkan ke peta.' : 'Laporan ditolak.');
            await Promise.all([loadModerationQueue(), refreshAll()]);
          } catch (error) {
            toast(`Gagal memproses laporan (${error.message}).`);
            button.disabled = false;
          }
        });
      });
      list.appendChild(item);
    }
  }

  async function refreshAll() {
    try {
      const [meta, stats, reports] = await Promise.all([api('/api/v1/meta'), api('/api/v1/stats'), api('/api/v1/reports')]);
      state.meta = meta;
      state.corridorIndex = new Map((meta.corridors || []).map((c) => [c.id, c]));
      state.stats = stats;
      state.reports = reports.reports || [];
      $('statReceived').textContent = formatNumber(stats.bundles_received);
      $('statPublished').textContent = formatNumber(stats.reports_published);
      $('statDuplicates').textContent = formatNumber(stats.duplicates_blocked);
      $('statPending').textContent = formatNumber(stats.reports_pending);
      const badge = $('pendingBadge');
      badge.hidden = !stats.reports_pending;
      badge.textContent = String(stats.reports_pending || 0);
      $('keyFingerprint').textContent = `Kunci server: ${meta.server_key_fingerprint}…`;
      $('protocolNote').textContent = `Protokol v${meta.protocol} · X25519 + AES-256-GCM · Ed25519 · PoW ${meta.pow_difficulty_public} nol`;
      const now = new Date((stats.server_time || Math.floor(Date.now() / 1000)) * 1000);
      $('serverTime').textContent = now.toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Jakarta' }) + ' WIB';
      setServerPill(true);
      renderFilters();
      renderReports();
      renderRoutes();
    } catch {
      setServerPill(false);
    }
  }

  function bindEvents() {
    $('moderationBtn').addEventListener('click', openModeration);
    $('closeModeration').addEventListener('click', () => $('moderationDialog').close());
    $('moderationDialog').addEventListener('click', (event) => { if (event.target === $('moderationDialog')) $('moderationDialog').close(); });
    $('tokenForm').addEventListener('submit', async (event) => {
      event.preventDefault();
      state.adminToken = $('adminToken').value.trim();
      sessionStorage.setItem('botol_arus_admin_token', state.adminToken);
      await loadModerationQueue();
    });
  }

  async function boot() {
    bindEvents();
    initMap();
    try {
      await loadMeta();
    } catch {
      setServerPill(false);
    }
    try {
      await Promise.all([loadStats(), loadReports()]);
      setServerPill(true);
      if (state.stats?.reports_pending) $('moderationBtn').classList.add('has-pending');
    } catch {
      setServerPill(false);
    }
    // Segarkan angka secara berkala; peta tidak di-render ulang bila data sama.
    setInterval(async () => {
      try {
        const stats = await api('/api/v1/stats');
        const changed = !state.stats || stats.bundles_received !== state.stats.bundles_received || stats.reports_published !== state.stats.reports_published || stats.reports_pending !== state.stats.reports_pending;
        state.stats = stats;
        $('statReceived').textContent = formatNumber(stats.bundles_received);
        $('statPublished').textContent = formatNumber(stats.reports_published);
        $('statDuplicates').textContent = formatNumber(stats.duplicates_blocked);
        $('statPending').textContent = formatNumber(stats.reports_pending);
        const badge = $('pendingBadge');
        badge.hidden = !stats.reports_pending;
        badge.textContent = String(stats.reports_pending || 0);
        setServerPill(true);
        if (changed) {
          const data = await api('/api/v1/reports');
          state.reports = data.reports || [];
          renderFilters();
          renderReports();
          renderRoutes();
        }
      } catch {
        setServerPill(false);
      }
    }, 15000);
  }

  boot();
})();
