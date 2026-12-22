/* ==========================================================================
   BOTOL ARUS — web client (mobile-first).
   Reads the existing GAMARASA API, seals bundles in the browser with WebCrypto
   (same wire format as the Android app), and keeps a local queue (localStorage).
   ========================================================================== */
import { hydrateIcons } from './icons.js';
import { hydrateLogos } from './logo.js';
import { cryptoAvailable, decodeRecipientCode, generateIdentity, sealBundle } from './crypto.js';

const LS_KEY = 'botol_arus.web.v2';
const encoder = new TextEncoder();
const TABS = ['peta', 'antrean', 'buat', 'radar', 'profil'];

const CHANNEL_LABEL = { PRIVATE: 'Pribadi', PUBLIC_REPORT: 'Laporan', ALERT: 'Alert' };
const CHANNEL_CHIP = { PRIVATE: 'chip-teal', PUBLIC_REPORT: '', ALERT: 'chip-amber' };
const CHANNEL_NOTE = {
  PRIVATE: 'Botol dibungkus kunci publik penerima. Kurir dan server tidak bisa membaca isinya.',
  PUBLIC_REPORT: 'Laporan dienkripsi ke kunci server GAMARASA. Kurir buta isi; server memoderasi sebelum terbit di peta.',
  ALERT: 'Alert selalu P1 dan masuk antrean cepat. Ini bukan pengganti panggilan darurat radio maritim atau satelit.',
};
const PRIORITY_LABEL = { 1: 'P1 · Darurat', 2: 'P2 · Layanan', 3: 'P3 · Komunitas' };
const PRIORITY_NOTE = {
  1: 'P1 · Darurat non-kritis: kesehatan, keselamatan, kebutuhan mendesak. Dikirim paling awal.',
  2: 'P2 · Layanan: distribusi, fasilitas, akses pangan, pendidikan, dan logistik.',
  3: 'P3 · Komunitas: cerita warga, kegiatan, dan informasi umum.',
};
const CATEGORY_LABEL = { LOGISTIK: 'Logistik', KESEHATAN: 'Kesehatan', FASILITAS: 'Fasilitas', KOMUNITAS: 'Komunitas' };
const ETA = {
  ALERT: () => '6–24 jam bila ada kapal menyeberang hari ini',
  PUBLIC_REPORT: (ttl) => `1–4 hari · kedaluwarsa ${ttl} hari`,
  PRIVATE: (ttl) => `2–7 hari · kedaluwarsa ${ttl} hari`,
};
const DEMO_PEERS = [
  { icon: 'ship', name: 'KM Nusantara Sejahtera', desc: 'Kapal penumpang · BLE beacon · siap bertukar' },
  { icon: 'user', name: 'Kurir Dermaga Bitung', desc: 'Kurir pelabuhan · Wi-Fi Direct · membawa L=4' },
  { icon: 'user', name: 'Rina · Pelajar perantau', desc: 'Beacon BLE · jatah L=1, mode tunggu' },
];
const DEFAULTS = {
  alias: 'Warga Baru',
  sailing: false,
  ttlDays: 7,
  quotaMb: 50,
  minBattery: 20,
  allowCellular: false,
  originCorridor: 'kep-seribu',
  queue: [],
  sentCount: 0,
  identity: null,
};

const $ = (selector, root = document) => root.querySelector(selector);
const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));
const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]));

function loadSettings() {
  try {
    const parsed = JSON.parse(localStorage.getItem(LS_KEY) || 'null');
    if (!parsed || typeof parsed !== 'object') return { ...DEFAULTS };
    return { ...DEFAULTS, ...parsed, queue: Array.isArray(parsed.queue) ? parsed.queue : [] };
  } catch {
    return { ...DEFAULTS };
  }
}

const state = {
  settings: loadSettings(),
  identity: null,
  identityError: null,
  online: false,
  loading: true,
  meta: null,
  stats: null,
  reports: [],
  filter: 'SEMUA',
  activeReportId: null,
  corridorIndex: new Map(),
  map: null,
  layerGroup: null,
  routes: new Map(),
  markers: new Map(),
  tab: 'peta',
  sealing: false,
  sealError: null,
  composeTouched: false,
  sealAttempted: false,
  uploading: false,
  radarDemo: false,
  compose: { channel: 'PUBLIC_REPORT', category: 'LOGISTIK', priority: 2, title: '', text: '', action: '', recipientCode: '' },
};

/* ------------------------------- helpers ------------------------------- */
let toastTimer = 0;
function toast(message) {
  const el = $('#toast');
  el.textContent = message;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => { el.hidden = true; }, 3600);
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, { ...options, headers, cache: 'no-store' });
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

function formatNumber(value) { return new Intl.NumberFormat('id-ID').format(Number(value || 0)); }

function formatBytes(bytes) {
  const n = Number(bytes) || 0;
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(n < 10240 ? 1 : 0)} KB`;
  return `${(n / (1024 * 1024)).toFixed(1)} MB`;
}

function relativeTime(epochSeconds) {
  if (!epochSeconds) return '—';
  const diff = Math.max(0, Math.floor(Date.now() / 1000) - epochSeconds);
  if (diff < 60) return 'baru saja';
  if (diff < 3600) return `${Math.floor(diff / 60)} menit lalu`;
  if (diff < 86400) return `${Math.floor(diff / 3600)} jam lalu`;
  return `${Math.floor(diff / 86400)} hari lalu`;
}

function remainingLabel(ttlExpiry) {
  const diff = Number(ttlExpiry) - Math.floor(Date.now() / 1000);
  if (!Number.isFinite(diff) || diff <= 0) return 'kedaluwarsa';
  const days = Math.floor(diff / 86400);
  if (days >= 1) return `${days} hari lagi`;
  return `${Math.max(1, Math.floor(diff / 3600))} jam lagi`;
}

function formatDuration(report) {
  if (!report.transit_hours) return 'kurang dari 1 jam';
  if (report.transit_hours < 24) return `${Math.round(report.transit_hours)} jam`;
  const days = report.transit_days >= 1 ? Math.round(report.transit_days * 10) / 10 : 1;
  return `${String(days).replace('.', ',')} hari`;
}

function categoryLabel(category) { return CATEGORY_LABEL[category] || category || 'Laporan'; }
function initials(name) {
  const parts = String(name || '').trim().split(/\s+/).filter(Boolean);
  if (!parts.length) return 'WB';
  return parts.slice(0, 2).map((part) => part[0]).join('').toUpperCase();
}
function saveSettings() {
  try { localStorage.setItem(LS_KEY, JSON.stringify(state.settings)); } catch { /* storage penuh / privat */ }
}
function queueTotals() {
  const queue = state.settings.queue;
  return { count: queue.length, bytes: queue.reduce((sum, item) => sum + (Number(item.sizeBytes) || 0), 0) };
}

/* ------------------------------- routing ------------------------------- */
function tabFromHash() {
  const name = (location.hash || '').replace(/^#\/?/, '').split('?')[0];
  return TABS.includes(name) ? name : 'peta';
}

function positionIndicator({ animate = true } = {}) {
  const dock = $('#dock');
  const indicator = $('#dockIndicator');
  const item = dock.querySelector(`.dock-item[data-tab="${state.tab}"]`);
  const apply = () => {
    if (!item) { indicator.style.opacity = '0'; return; }
    const dockRect = dock.getBoundingClientRect();
    const rect = item.getBoundingClientRect();
    if (!rect.width) { indicator.style.opacity = '0'; return; }
    indicator.style.width = `${rect.width}px`;
    indicator.style.height = `${rect.height - 8}px`;
    indicator.style.transform = `translate(${rect.left - dockRect.left}px, ${rect.top - dockRect.top + 4}px)`;
    indicator.style.opacity = '1';
  };
  if (!animate) {
    dock.classList.add('no-anim');
    apply();
    requestAnimationFrame(() => requestAnimationFrame(() => dock.classList.remove('no-anim')));
  } else {
    requestAnimationFrame(apply);
  }
}

function activateTab(tab, { updateHash = true, focusHeading = false } = {}) {
  if (!TABS.includes(tab)) tab = 'peta';
  const changed = state.tab !== tab;
  state.tab = tab;
  for (const name of TABS) {
    const view = $(`#view-${name}`);
    const button = $(`#tab-${name}`);
    view.hidden = name !== tab;
    if (name === tab) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  }
  positionIndicator();
  if (updateHash && tabFromHash() !== tab) history.pushState(null, '', `#/${tab}`);
  if (changed) window.scrollTo({ top: 0, behavior: 'auto' });
  if (changed && focusHeading) {
    const heading = $(`#view-${tab} h1`);
    if (heading) {
      heading.setAttribute('tabindex', '-1');
      heading.focus({ preventScroll: true });
    }
  }
}

function onHistoryChange() {
  const tab = tabFromHash();
  if (tab !== state.tab) activateTab(tab, { updateHash: false });
}

/* ------------------------------- top bar ------------------------------- */
function renderPill() {
  const pill = $('#relayPill');
  const text = $('#relayPillText');
  if (state.loading) {
    pill.dataset.state = 'idle';
    text.textContent = 'Menghubungkan…';
    return;
  }
  const queued = state.settings.queue.length;
  if (!state.online) {
    pill.dataset.state = 'offline';
    text.textContent = queued ? `Offline • ${queued}` : 'Offline';
    return;
  }
  if (state.settings.sailing) {
    pill.dataset.state = 'active';
    text.textContent = 'Relay Aktif';
    return;
  }
  pill.dataset.state = 'idle';
  text.textContent = queued ? `Siaga • ${queued}` : 'Siaga';
}

function renderStats() {
  const stats = state.stats;
  $('#statReceived').textContent = stats ? formatNumber(stats.bundles_received) : '—';
  $('#statPublished').textContent = stats ? formatNumber(stats.reports_published) : '—';
  $('#statDuplicates').textContent = stats ? formatNumber(stats.duplicates_blocked) : '—';
  const pending = stats ? Number(stats.reports_pending || 0) : 0;
  $('#infoDot').hidden = !pending;
  $('#infoBtn').setAttribute(
    'aria-label',
    pending ? `Info jaringan dan notifikasi, ${pending} laporan menunggu moderasi` : 'Info jaringan dan notifikasi',
  );
  updateInfoDialog();
}

/* ------------------------------- PETA ------------------------------- */
function renderFilters() {
  const host = $('#filters');
  host.innerHTML = '';
  const categories = ['SEMUA', 'LOGISTIK', 'KESEHATAN', 'FASILITAS', 'KOMUNITAS'];
  for (const category of categories) {
    const count = category === 'SEMUA'
      ? state.reports.length
      : state.reports.filter((report) => report.category === category).length;
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'filter-chip';
    button.setAttribute('aria-pressed', String(state.filter === category));
    button.innerHTML = `${category === 'SEMUA' ? 'Semua' : esc(categoryLabel(category))} <b>${count}</b>`;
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
  card.className = 'report-card';
  card.dataset.id = report.id;
  card.tabIndex = 0;
  card.setAttribute('role', 'button');
  card.setAttribute('aria-pressed', String(state.activeReportId === report.id));
  card.setAttribute('aria-label', `Tampilkan rute laporan: ${report.title}`);
  const active = state.activeReportId === report.id;
  if (active) card.classList.add('is-active');

  const hops = (report.hop_log || []).map((hop, index) => {
    const node = `<span class="hop-node"><i></i>${esc(hop.name || categoryLabel(hop.corridor))}</span>`;
    return index === 0 ? node : `<span class="hop-arrow" aria-hidden="true">→</span>${node}`;
  }).join('');

  card.innerHTML = `
    <div class="report-top">
      <span class="chip chip-teal">${esc(categoryLabel(report.category))}</span>
      <span class="chip ${report.priority_tier === 1 ? 'chip-amber' : report.priority_tier === 2 ? '' : 'chip-muted'}">${esc(PRIORITY_LABEL[report.priority_tier] || '')}</span>
      ${report.channel_type === 'ALERT' ? '<span class="chip chip-navy">Alert warga</span>' : ''}
      ${report.duplicate_count > 0 ? `<span class="dup-note">${report.duplicate_count} salinan ganda dibuang</span>` : ''}
    </div>
    <h3 class="report-title">${esc(report.title)}</h3>
    ${mediaMarkup(report)}
    <p class="report-body">${esc(report.body)}</p>
    ${report.action ? `<div class="report-action"><b>Aksi</b><span>${esc(report.action)}</span></div>` : ''}
    <div class="report-metrics">
      <span><b>${esc(report.hop_count)}</b> hop</span>
      <span><b>${formatNumber(report.distance_km)}</b> km</span>
      <span><b>${esc(formatDuration(report))}</b> di jalan</span>
    </div>
    <div class="hop-route">${hops}</div>
    <div class="report-byline">
      <span>Oleh <strong>${esc(report.alias || 'Warga Nusantara')}</strong></span>
      <span>${esc(relativeTime(report.published_at || report.received_at))}</span>
    </div>
  `;
  const activate = (scroll) => focusReport(report.id, { scroll });
  card.addEventListener('click', (event) => {
    if (event.target.closest('audio, button, a')) return;
    activate(true);
  });
  card.addEventListener('keydown', (event) => {
    if (event.target !== card) return;
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      activate(true);
    }
  });
  return card;
}

function renderReports() {
  const host = $('#reports');
  host.innerHTML = '';
  const visible = state.filter === 'SEMUA'
    ? state.reports
    : state.reports.filter((report) => report.category === state.filter);
  $('#emptyReports').hidden = visible.length > 0;
  for (const report of visible) host.appendChild(reportCard(report));
  if (state.activeReportId && !visible.some((report) => report.id === state.activeReportId)) {
    state.activeReportId = null;
    highlightOnMap();
  }
}

function syncActiveCards() {
  $$('.report-card').forEach((el) => {
    const active = el.dataset.id === state.activeReportId;
    el.classList.toggle('is-active', active);
    el.setAttribute('aria-pressed', String(active));
  });
}

function focusReport(id, { scroll = true } = {}) {
  state.activeReportId = state.activeReportId === id ? null : id;
  syncActiveCards();
  highlightOnMap();
  if (state.activeReportId && scroll && state.map) {
    const route = state.routes.get(state.activeReportId);
    if (route?.polyline) {
      state.map.flyToBounds(route.polyline.getBounds(), { padding: [36, 36], maxZoom: 6, duration: 0.7 });
      const mapCard = $('.map-card');
      const rect = mapCard.getBoundingClientRect();
      if (rect.top < 0 || rect.bottom > window.innerHeight) {
        mapCard.scrollIntoView({ behavior: 'smooth', block: 'center' });
      }
    }
  }
}

function initMap() {
  if (typeof window.L === 'undefined') {
    $('#map').hidden = true;
    $('#mapFallback').hidden = false;
    return;
  }
  state.map = L.map('map', {
    zoomControl: true,
    scrollWheelZoom: false,
    minZoom: 4,
    maxZoom: 11,
    attributionControl: true,
  });
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '&copy; OpenStreetMap contributors',
    maxZoom: 19,
    crossOrigin: true,
  }).addTo(state.map);
  state.layerGroup = L.layerGroup().addTo(state.map);
  state.map.fitBounds([[-11.5, 94], [6.5, 142]], { padding: [16, 16] });
  state.map.on('click', () => {
    if (state.activeReportId) {
      state.activeReportId = null;
      syncActiveCards();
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
    const hops = report.hop_log || [];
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
          color: '#FFFFFF',
          weight: 2,
          fillColor: corridor.kind === 'island' ? '#F59E0B' : '#14B8A6',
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
      color: '#0F766E',
      weight: 2.5,
      opacity: 0.55,
      dashArray: '3 7',
      lineCap: 'round',
    }).addTo(state.layerGroup);
    polyline.bindPopup(`
      <div class="popup-kicker">${esc(categoryLabel(report.category))} · ${esc(PRIORITY_LABEL[report.priority_tier] || '')}</div>
      <div class="popup-title">${esc(report.title)}</div>
      <div class="popup-meta"><b>${esc(report.hop_count)} hop</b> · ${formatNumber(report.distance_km)} km · ${esc(formatDuration(report))} di jalan</div>
    `);
    polyline.on('click', (event) => {
      L.DomEvent.stopPropagation(event);
      state.activeReportId = report.id;
      syncActiveCards();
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
    const active = id === state.activeReportId;
    const dimmed = state.activeReportId && !active;
    route.polyline.setStyle({
      color: active ? '#F59E0B' : '#0F766E',
      weight: active ? 4.5 : 2.5,
      opacity: dimmed ? 0.16 : (active ? 0.95 : 0.5),
      dashArray: active ? null : '3 7',
    });
    if (active) route.polyline.bringToFront();
  }
}

/* ------------------------------- ANTREAN ------------------------------- */
function renderQueue() {
  const queue = state.settings.queue;
  const { count, bytes } = queueTotals();

  $('#queueCount').textContent = `${count} botol`;
  $('#queueBytes').textContent = formatBytes(bytes);

  const uploadBtn = $('#uploadBtn');
  uploadBtn.disabled = !(state.online && count > 0) || state.uploading;
  uploadBtn.classList.toggle('is-busy', state.uploading);
  $('#uploadBtnText').textContent = state.uploading ? 'Mengunggah…' : 'Unggah sekarang';

  const note = $('#queueNote');
  note.classList.toggle('is-offline', !state.online && count > 0);
  if (!count) note.textContent = 'Belum ada botol di antrean.';
  else if (!state.online) note.textContent = `Kamu offline. ${count} botol tetap aman di perangkat ini sampai ada sinyal.`;
  else note.textContent = `${count} botol siap diunggah ke gateway GAMARASA.${state.settings.sailing ? ' Mode berlayar aktif.' : ''}`;

  $('#emptyQueue').hidden = count > 0;

  const list = $('#queueList');
  list.innerHTML = '';
  for (const item of queue) list.appendChild(queueItemEl(item));

  const badge = $('#dockBadge');
  badge.hidden = count === 0;
  $('#tab-antrean').setAttribute('aria-label', count ? `Antrean, ${count} botol menunggu` : 'Antrean');
  renderPill();
  renderProfileMetrics();
}

function queueItemEl(item) {
  const el = document.createElement('article');
  el.className = 'card queue-item';
  el.innerHTML = `
    <div class="queue-item-head">
      <span class="chip ${CHANNEL_CHIP[item.channel] ?? ''}">${esc(CHANNEL_LABEL[item.channel] || item.channel)}</span>
      <span class="chip ${item.priority === 1 ? 'chip-amber' : 'chip-muted'}">${esc(PRIORITY_LABEL[item.priority] || '')}</span>
      <button class="icon-btn sm" type="button" data-remove aria-label="Hapus ${esc(item.title || 'botol')} dari antrean">
        <span data-icon="trash"></span>
      </button>
    </div>
    <h3 class="queue-title">${esc(item.title || 'Botol tanpa judul')}</h3>
    <div class="queue-meta">
      <span><b>${formatBytes(item.sizeBytes)}</b> terenkripsi</span>
      <span>TTL <b>${esc(remainingLabel(item.ttlExpiry))}</b></span>
      <span>Jatah <b>L=8</b></span>
    </div>
    <div class="queue-id">bundle ${esc(String(item.id || '').slice(0, 16))}…</div>
    ${item.error ? `<p class="queue-error">${esc(item.error)}</p>` : ''}
  `;
  hydrateIcons(el);
  el.querySelector('[data-remove]').addEventListener('click', () => removeQueueItem(item.id));
  return el;
}

function removeQueueItem(id) {
  const before = state.settings.queue.length;
  state.settings.queue = state.settings.queue.filter((item) => item.id !== id);
  if (state.settings.queue.length === before) return;
  saveSettings();
  renderQueue();
  updateInfoDialog();
  toast('Botol dihapus dari antrean.');
}

async function uploadQueue() {
  if (state.uploading) return;
  if (!state.online) { toast('Kamu sedang offline. Coba lagi saat ada sinyal.'); return; }
  if (!state.settings.queue.length) return;

  state.uploading = true;
  for (const item of state.settings.queue) item.error = null;
  renderQueue();
  const sorted = [...state.settings.queue].sort((a, b) => (a.priority - b.priority) || (a.createdAt - b.createdAt));
  let message = '';

  try {
    for (const item of sorted) {
      try {
        const data = await api('/api/v1/bundles', { method: 'POST', body: JSON.stringify({ bundle: item.bundle }) });
        state.settings.queue = state.settings.queue.filter((queued) => queued.id !== item.id);
        state.settings.sentCount = (state.settings.sentCount || 0) + 1;
        saveSettings();
        const receipt = data.receipt || {};
        if (data.status === 'duplicate') message = 'Botol ini sudah pernah diterima gateway (duplikat dicegah).';
        else if (receipt.moderation === 'pending_review') message = 'Terkirim. Laporan masuk antrean moderasi GAMARASA.';
        else if (receipt.moderation === 'published') message = 'Terkirim dan terbit di peta GAMARASA.';
        else if (receipt.moderation === 'sealed_private') message = 'Botol pribadi tersimpan di gateway GAMARASA.';
        else message = 'Botol diterima gateway GAMARASA.';
        renderQueue();
        updateInfoDialog();
      } catch (error) {
        if (error.status === 429) {
          message = 'Server membatasi laju unggahan. Sisa antrean dicoba lagi nanti.';
          break;
        }
        if (error.status === 422) {
          item.error = `Ditolak server: ${(error.data?.errors || [error.message]).join(', ')}`;
          saveSettings();
          renderQueue();
          message = 'Satu botol ditolak server. Periksa detail di antrean.';
          continue;
        }
        state.online = false;
        message = 'Koneksi terputus. Botol tetap aman di antrean.';
        break;
      }
    }
  } finally {
    state.uploading = false;
    saveSettings();
    renderQueue();
    renderRadar();
    updateServerInfo();
    if (message) toast(message);
    refreshData({ silent: true });
  }
}

/* ------------------------------- BUAT BOTOL ------------------------------- */
function composePayload() {
  const c = state.compose;
  const alias = state.settings.alias || 'Warga Baru';
  if (c.channel === 'PRIVATE') {
    return {
      kind: 'text',
      ...(c.title.trim() ? { title: c.title.trim() } : {}),
      ...(c.text.trim() ? { text: c.text.trim() } : {}),
      alias,
      reply_to: state.identity?.recipientCode || '',
    };
  }
  return {
    kind: 'report',
    category: c.category,
    title: c.title.trim(),
    text: c.text.trim(),
    action: c.action.trim(),
    alias,
  };
}

function populateCorridors() {
  const select = $('#originCorridor');
  const corridors = state.meta?.corridors || [];
  if (!corridors.length) return;
  const islands = corridors.filter((corridor) => corridor.kind === 'island');
  const others = corridors.filter((corridor) => corridor.kind !== 'island');
  select.innerHTML = '';
  const groups = [['Pulau / wilayah asal', islands], ['Pelabuhan & koridor transit', others]];
  for (const [label, list] of groups) {
    if (!list.length) continue;
    const group = document.createElement('optgroup');
    group.label = label;
    for (const corridor of list) {
      const option = document.createElement('option');
      option.value = corridor.id;
      option.textContent = corridor.name;
      group.appendChild(option);
    }
    select.appendChild(group);
  }
  const valid = corridors.some((corridor) => corridor.id === state.settings.originCorridor);
  if (!valid) {
    state.settings.originCorridor = corridors.some((corridor) => corridor.id === 'kep-seribu') ? 'kep-seribu' : corridors[0].id;
    saveSettings();
  }
  select.value = state.settings.originCorridor;
}

function syncComposeInputs() {
  $('#cTitle').value = state.compose.title;
  $('#cText').value = state.compose.text;
  $('#cAction').value = state.compose.action;
  $('#recipientCode').value = state.compose.recipientCode;
}

function updateComposeUI() {
  const c = state.compose;
  const settings = state.settings;
  const isPrivate = c.channel === 'PRIVATE';
  const isAlert = c.channel === 'ALERT';

  $$('#channelGroup [data-channel]').forEach((button) => button.setAttribute('aria-pressed', String(button.dataset.channel === c.channel)));
  $$('#categoryGroup [data-category]').forEach((button) => button.setAttribute('aria-pressed', String(button.dataset.category === c.category)));
  $$('#priorityGroup [data-priority]').forEach((button) => {
    button.setAttribute('aria-pressed', String(Number(button.dataset.priority) === c.priority));
    button.disabled = isAlert;
  });

  $('#recipientField').hidden = !isPrivate;
  $('#reportFields').hidden = isPrivate;
  $('#actionField').hidden = isPrivate;
  $('#channelNote').textContent = CHANNEL_NOTE[c.channel];
  $('#titleLabel').textContent = isPrivate ? 'Judul (opsional)' : 'Judul laporan';
  $('#cTitle').placeholder = isPrivate ? 'Misalnya: Kabar dari kapal' : 'Air bersih mulai mengalir di dermaga';
  $('#textLabel').textContent = isPrivate ? 'Pesan' : 'Ceritakan kondisi di lapangan';
  $('#cText').placeholder = isPrivate ? 'Tulis pesanmu di sini…' : 'Apa yang terjadi, di mana, dan bantuan seperti apa yang dibutuhkan?';
  $('#priorityNote').textContent = isAlert
    ? 'Alert dikunci ke P1 · Darurat. Server memprosesnya lebih dulu setelah lolos verifikasi dan moderasi.'
    : PRIORITY_NOTE[c.priority];
  $('#textCount').textContent = `${c.text.length}/3000 karakter`;
  $('#etaTitle').textContent = ETA[c.channel](settings.ttlDays);

  const code = c.recipientCode.trim();
  const recipientValid = isPrivate ? !!decodeRecipientCode(code) : true;
  const hint = $('#recipientHint');
  const input = $('#recipientCode');
  if (!isPrivate) {
    hint.textContent = '';
  } else if (!code) {
    hint.textContent = 'Minta kode BA1… dari penerima lewat jalur aman.';
    hint.className = 'hint';
    input.removeAttribute('aria-invalid');
  } else if (recipientValid) {
    hint.textContent = 'Kode penerima valid. Kunci publik siap dipakai.';
    hint.className = 'hint is-ok';
    input.removeAttribute('aria-invalid');
  } else {
    hint.textContent = 'Kode botol penerima tidak valid. Periksa kembali atau tempel ulang kodenya.';
    hint.className = 'hint is-error';
    input.setAttribute('aria-invalid', 'true');
  }

  const payloadBytes = encoder.encode(JSON.stringify(composePayload())).length;
  const limit = 500 * 1024;
  const fraction = Math.min(1, payloadBytes / limit);
  $('#sizeBar').style.width = `${payloadBytes ? Math.max(fraction * 100, 1.5) : 0}%`;
  $('#sizeBar').parentElement.classList.toggle('is-over', payloadBytes > limit);
  $('#sizeLabel').textContent = `${formatBytes(payloadBytes)} / 500 KB`;
  $('#etaFoot').textContent = `L=8 salinan awal · TTL ${settings.ttlDays} hari · ${isPrivate ? 'tanpa proof-of-work' : 'mini proof-of-work 4 nol'}`;

  let validation = null;
  if (!cryptoAvailable() || state.identityError) validation = state.identityError || 'Browser ini tidak mendukung WebCrypto. Gunakan browser modern.';
  else if (isPrivate && !code) validation = 'Masukkan kode botol penerima (diawali BA1…).';
  else if (isPrivate && !recipientValid) validation = 'Kode botol penerima tidak valid. Periksa kembali atau tempel ulang kodenya.';
  else if (isPrivate && !c.title.trim() && !c.text.trim()) validation = 'Tulis pesan atau judul terlebih dahulu.';
  else if (!isPrivate && c.title.trim().length < 4) validation = 'Judul laporan harus 4–90 karakter.';
  else if (!isPrivate && c.title.trim().length > 90) validation = 'Judul laporan maksimal 90 karakter.';
  else if (!isPrivate && c.text.trim().length < 10) validation = 'Isi laporan harus 10–3000 karakter.';
  else if (!isPrivate && c.text.trim().length > 3000) validation = 'Isi laporan maksimal 3000 karakter.';
  else if (c.action.trim().length > 240) validation = 'Ajakan aksi maksimal 240 karakter.';
  else if (payloadBytes > limit) validation = `Konten ${Math.ceil(payloadBytes / 1024)} KB melebihi batas 500 KB. Perkecil pesan.`;

  const showValidation = validation && (state.composeTouched || state.sealAttempted);
  const shownError = (showValidation ? validation : null) || state.sealError;
  const errorEl = $('#composeError');
  errorEl.hidden = !shownError;
  errorEl.textContent = shownError || '';

  const sealBtn = $('#sealBtn');
  sealBtn.disabled = !!validation || state.sealing;
  sealBtn.classList.toggle('is-busy', state.sealing);
  $('#sealBtnText').textContent = state.sealing
    ? 'Menyegel botol…'
    : (isPrivate ? 'Segel & Titipkan Botol' : (isAlert ? 'Segel & Kirim Alert' : 'Segel & Kirim Laporan'));
}

async function ensureIdentity() {
  if (state.identity) { renderIdentity(); return; }
  const saved = state.settings.identity;
  if (saved?.edPrivJwk && saved?.edPubB64 && saved?.recipientCode && saved?.xPrivJwk && saved?.xPubB64) {
    state.identity = saved;
    renderIdentity();
    updateComposeUI();
    return;
  }
  if (!cryptoAvailable()) {
    state.identityError = 'Browser ini tidak mendukung WebCrypto (X25519 + Ed25519). Gunakan browser modern.';
    renderIdentity();
    updateComposeUI();
    return;
  }
  try {
    const identity = await generateIdentity();
    state.identity = identity;
    state.settings.identity = identity;
    saveSettings();
    state.identityError = null;
  } catch (error) {
    state.identityError = `Gagal membuat identitas lokal: ${error.message || 'kesalahan tidak diketahui'}`;
  }
  renderIdentity();
  updateComposeUI();
}

function renderIdentity() {
  const codeEl = $('#myRecipientCode');
  const copyBtn = $('#copyCodeBtn');
  if (state.identity) {
    codeEl.textContent = state.identity.recipientCode;
    copyBtn.disabled = false;
    copyBtn.removeAttribute('aria-disabled');
  } else {
    codeEl.textContent = state.identityError || 'Menyiapkan kunci…';
    copyBtn.disabled = true;
    copyBtn.setAttribute('aria-disabled', 'true');
  }
}

async function handleSeal() {
  if (state.sealing) return;
  state.sealError = null;
  state.sealAttempted = true;
  updateComposeUI();
  if (!$('#composeError').hidden) return;
  if (!state.identity) {
    await ensureIdentity();
    if (!state.identity) { toast(state.identityError || 'Identitas lokal belum siap.'); return; }
  }
  const c = state.compose;
  state.sealing = true;
  updateComposeUI();
  try {
    const bundle = await sealBundle({
      identity: state.identity,
      meta: state.meta,
      channelType: c.channel,
      priorityTier: c.priority,
      title: c.title,
      text: c.text,
      action: c.action,
      alias: state.settings.alias || 'Warga Baru',
      category: c.category,
      recipientCode: c.recipientCode,
      originCorridor: state.settings.originCorridor || 'kep-seribu',
      ttlDays: state.settings.ttlDays,
    });
    const title = c.title.trim() || c.text.trim().slice(0, 60) || 'Botol tanpa judul';
    state.settings.queue.unshift({
      id: bundle.bundle_id,
      title,
      channel: bundle.channel_type,
      priority: bundle.priority_tier,
      sizeBytes: Math.ceil((bundle.ciphertext.length * 3) / 4),
      createdAt: bundle.created_at,
      ttlExpiry: bundle.ttl_expiry,
      bundle,
      corridor: state.settings.originCorridor,
      error: null,
    });
    saveSettings();
    state.compose.title = '';
    state.compose.text = '';
    state.compose.action = '';
    state.compose.recipientCode = '';
    state.sealing = false;
    state.sealError = null;
    state.composeTouched = false;
    state.sealAttempted = false;
    syncComposeInputs();
    updateComposeUI();
    renderQueue();
    updateInfoDialog();
    activateTab('antrean', { focusHeading: true });
    toast('Botol tersegel dan masuk antrean. Tekan Unggah sekarang saat ada sinyal.');
  } catch (error) {
    state.sealing = false;
    state.sealError = `Gagal menyegel: ${error.message || 'kesalahan tidak diketahui'}`;
    updateComposeUI();
  }
}

/* ------------------------------- RADAR ------------------------------- */
function nodeCard({ icon, name, desc, chip, chipClass, tone = '' }) {
  const el = document.createElement('article');
  el.className = 'card node-card';
  el.innerHTML = `
    <span class="node-icon ${tone === 'amber' ? 'is-amber' : ''}" aria-hidden="true"><span data-icon="${esc(icon)}"></span></span>
    <div class="node-body">
      <span class="node-name">${esc(name)}</span>
      <span class="node-desc">${esc(desc)}</span>
    </div>
    <span class="node-side"><span class="chip ${esc(chipClass)}">${esc(chip)}</span></span>
  `;
  hydrateIcons(el);
  return el;
}

function renderRadar() {
  const card = $('#radarCard');
  card.classList.toggle('is-offline', !state.online);
  card.classList.toggle('is-demo', state.radarDemo);
  $('#radarStatusText').textContent = state.online ? 'Gateway GAMARASA terdeteksi' : 'Gateway belum terjangkau';
  $('#radarGatewayBlip').classList.toggle('is-offline', !state.online);
  $('#radarDemo').setAttribute('aria-checked', String(state.radarDemo));

  const list = $('#radarList');
  list.innerHTML = '';
  list.appendChild(nodeCard({
    icon: 'globe',
    name: 'Gateway GAMARASA',
    desc: state.online ? 'Internet · siap menerima unggahan botol' : 'Tidak terjangkau · antrean menunggu sinyal',
    chip: state.online ? 'Terhubung' : 'Offline',
    chipClass: state.online ? 'chip-teal' : 'chip-amber',
  }));
  if (state.radarDemo) {
    for (const peer of DEMO_PEERS) {
      list.appendChild(nodeCard({
        icon: peer.icon,
        name: peer.name,
        desc: `${peer.desc} · simulasi`,
        chip: 'Kapal',
        chipClass: 'chip-amber',
        tone: 'amber',
      }));
    }
  }
}

/* ------------------------------- PROFIL ------------------------------- */
function updateRangeFill(input) {
  const min = Number(input.min);
  const max = Number(input.max);
  const value = Number(input.value);
  const pct = max > min ? ((value - min) / (max - min)) * 100 : 0;
  input.style.setProperty('--fill', `${pct}%`);
}

function syncProfileInputs() {
  const s = state.settings;
  $('#aliasInput').value = s.alias || 'Warga Baru';
  $('#ttlRange').value = s.ttlDays;
  $('#quotaRange').value = s.quotaMb;
  $('#batteryRange').value = s.minBattery;
  $('#ttlOut').textContent = `${s.ttlDays} hari`;
  $('#quotaOut').textContent = `${s.quotaMb} MB`;
  $('#batteryOut').textContent = `${s.minBattery}%`;
  for (const input of [$('#ttlRange'), $('#quotaRange'), $('#batteryRange')]) updateRangeFill(input);
  renderProfileDynamic();
}

function renderProfileMetrics() {
  const { count, bytes } = queueTotals();
  const cache = $('#metricCache');
  if (cache) cache.textContent = formatBytes(bytes);
  const cacheLabel = $('#metricCacheLabel');
  if (cacheLabel) cacheLabel.textContent = `Cache · ${state.settings.quotaMb} MB`;
  const active = $('#metricActive');
  if (active) active.textContent = String(count);
}

function renderProfileDynamic() {
  const s = state.settings;
  const alias = s.alias || 'Warga Baru';
  const input = $('#aliasInput');
  $('#avatar').textContent = initials(alias);
  $('#saveAliasBtn').disabled = !input.value.trim() || input.value.trim() === alias;

  $('#sailingTitle').textContent = s.sailing ? 'Kamu sedang menjadi arus.' : 'Perangkatmu sedang siaga.';
  const pill = $('#sailingPill');
  pill.textContent = s.sailing ? 'Aktif' : 'Mati';
  pill.dataset.on = String(!!s.sailing);
  $('#sailingDesc').textContent = s.sailing
    ? 'BLE mengiklankan kehadiran BOTOL ARUS. Saat beacon lain terdeteksi, botol bertukar lewat Wi-Fi Direct. Gateway mengunggah otomatis saat ada sinyal.'
    : 'Aktifkan saat naik kapal, menunggu di dermaga, atau berada di pelabuhan transit. Tanpa mode ini, botol hanya tersimpan di perangkatmu.';
  const sailingBtn = $('#sailingBtn');
  sailingBtn.textContent = s.sailing ? 'Hentikan Mode Berlayar' : 'Mulai Mode Berlayar';
  sailingBtn.classList.toggle('is-on', !!s.sailing);

  const cellular = $('#cellularSwitch');
  cellular.setAttribute('aria-checked', String(!!s.allowCellular));
  $('#cellularHint').textContent = s.allowCellular
    ? 'Aktif. Gateway boleh mengunggah lewat kuota seluler saat Wi-Fi tidak tersedia.'
    : 'Matikan untuk menghemat kuota. Saat mati, gateway hanya mengunggah lewat Wi-Fi.';

  renderProfileMetrics();
  $('#metricSent').textContent = formatNumber(s.sentCount || 0);
}

function updateServerInfo() {
  $('#serverUrl').textContent = location.origin;
  $('#serverStatus').textContent = state.online ? 'Terhubung' : 'Tidak terjangkau';
  $('#serverKey').textContent = state.meta ? `${state.meta.server_key_fingerprint}…` : '—';
  const profile = state.meta?.profile;
  $('#serverProfile').textContent = profile === 'development_shipped_key'
    ? 'Kunci demo — ganti untuk produksi'
    : (profile || '—');
}

/* ------------------------------- INFO SHEET ------------------------------- */
function updateInfoDialog() {
  const stats = state.stats;
  const { count } = queueTotals();
  $('#infoGateway').textContent = state.online ? 'Terhubung' : 'Tidak terjangkau';
  $('#infoReceived').textContent = stats ? formatNumber(stats.bundles_received) : '—';
  $('#infoPublished').textContent = stats ? formatNumber(stats.reports_published) : '—';
  $('#infoPending').textContent = stats ? formatNumber(stats.reports_pending) : '—';
  $('#infoQueue').textContent = `${count} botol`;
  $('#infoKey').textContent = state.meta ? `${state.meta.server_key_fingerprint}…` : '—';
  $('#infoProtocol').textContent = state.meta ? `v${state.meta.protocol} · X25519 + AES-256-GCM · Ed25519` : '—';
}

function openInfo() {
  updateInfoDialog();
  const dialog = $('#infoDialog');
  if (typeof dialog.showModal === 'function') dialog.showModal();
  else dialog.setAttribute('open', '');
  $('#infoBtn').setAttribute('aria-expanded', 'true');
}

function closeInfo() {
  const dialog = $('#infoDialog');
  if (typeof dialog.close === 'function') dialog.close();
  else dialog.removeAttribute('open');
  $('#infoBtn').setAttribute('aria-expanded', 'false');
}

/* ------------------------------- DATA ------------------------------- */
function renderAll() {
  renderStats();
  renderFilters();
  renderReports();
  renderRoutes();
  renderQueue();
  renderProfileDynamic();
  renderRadar();
  updateServerInfo();
}

async function refreshData({ silent = false } = {}) {
  if (!silent) {
    state.loading = !state.meta;
    renderPill();
  }
  try {
    const [meta, stats, reports] = await Promise.all([
      api('/api/v1/meta'),
      api('/api/v1/stats'),
      api('/api/v1/reports'),
    ]);
    state.meta = meta;
    state.stats = stats;
    state.reports = reports.reports || [];
    state.corridorIndex = new Map((meta.corridors || []).map((corridor) => [corridor.id, corridor]));
    state.online = true;
    state.loading = false;
    populateCorridors();
    renderAll();
    updateComposeUI();
  } catch {
    state.online = false;
    state.loading = false;
    renderPill();
    renderQueue();
    renderRadar();
    updateServerInfo();
    updateInfoDialog();
  }
}

/* ------------------------------- EVENTS ------------------------------- */
function bindEvents() {
  // Dock + hash routing
  $$('[data-tab]').forEach((button) => {
    button.addEventListener('click', () => activateTab(button.dataset.tab, { focusHeading: true }));
  });
  window.addEventListener('hashchange', onHistoryChange);
  window.addEventListener('popstate', onHistoryChange);
  window.addEventListener('resize', () => positionIndicator({ animate: false }));

  // Info sheet
  $('#infoBtn').addEventListener('click', openInfo);
  $('#closeInfoBtn').addEventListener('click', closeInfo);
  $('#infoDialog').addEventListener('click', (event) => { if (event.target === $('#infoDialog')) closeInfo(); });
  $('#infoDialog').addEventListener('close', () => $('#infoBtn').setAttribute('aria-expanded', 'false'));
  $('#infoQueueBtn').addEventListener('click', () => {
    closeInfo();
    activateTab('antrean', { focusHeading: true });
  });

  // Buttons that jump to another tab
  $$('[data-goto]').forEach((button) => {
    button.addEventListener('click', () => activateTab(button.dataset.goto, { focusHeading: true }));
  });

  // Antrean
  $('#uploadBtn').addEventListener('click', uploadQueue);

  // Compose
  $('#channelGroup').addEventListener('click', (event) => {
    const button = event.target.closest('[data-channel]');
    if (!button) return;
    const previous = state.compose.channel;
    const next = button.dataset.channel;
    state.compose.channel = next;
    if (next === 'ALERT') state.compose.priority = 1;
    else if (previous === 'ALERT' && state.compose.priority === 1) state.compose.priority = 2;
    state.sealError = null;
    state.composeTouched = true;
    updateComposeUI();
  });
  $('#categoryGroup').addEventListener('click', (event) => {
    const button = event.target.closest('[data-category]');
    if (!button) return;
    state.compose.category = button.dataset.category;
    updateComposeUI();
  });
  $('#priorityGroup').addEventListener('click', (event) => {
    const button = event.target.closest('[data-priority]');
    if (!button || button.disabled) return;
    state.compose.priority = Number(button.dataset.priority);
    updateComposeUI();
  });
  $('#cTitle').addEventListener('input', (event) => {
    state.compose.title = event.target.value.slice(0, 90);
    state.sealError = null;
    state.composeTouched = true;
    updateComposeUI();
  });
  $('#cText').addEventListener('input', (event) => {
    state.compose.text = event.target.value.slice(0, 3000);
    state.sealError = null;
    state.composeTouched = true;
    updateComposeUI();
  });
  $('#cAction').addEventListener('input', (event) => {
    state.compose.action = event.target.value.slice(0, 240);
    state.sealError = null;
    state.composeTouched = true;
    updateComposeUI();
  });
  $('#recipientCode').addEventListener('input', (event) => {
    state.compose.recipientCode = event.target.value;
    state.sealError = null;
    state.composeTouched = true;
    updateComposeUI();
  });
  $('#originCorridor').addEventListener('change', (event) => {
    state.settings.originCorridor = event.target.value;
    saveSettings();
  });
  $('#composeForm').addEventListener('submit', (event) => {
    event.preventDefault();
    handleSeal();
  });

  // Radar
  $('#radarDemo').addEventListener('click', () => {
    state.radarDemo = !state.radarDemo;
    renderRadar();
  });

  // Profil
  $('#aliasInput').addEventListener('input', renderProfileDynamic);
  $('#saveAliasBtn').addEventListener('click', () => {
    const next = $('#aliasInput').value.trim().slice(0, 40);
    if (!next) return;
    state.settings.alias = next;
    saveSettings();
    $('#aliasInput').value = next;
    renderProfileDynamic();
    updateComposeUI();
    toast('Nama panggilan disimpan.');
  });
  $('#sailingBtn').addEventListener('click', () => {
    state.settings.sailing = !state.settings.sailing;
    saveSettings();
    renderProfileDynamic();
    renderQueue();
    updateInfoDialog();
    toast(state.settings.sailing ? 'Mode berlayar aktif. Relay siap membawa botol.' : 'Mode berlayar dihentikan.');
  });
  $('#copyCodeBtn').addEventListener('click', async () => {
    const code = state.identity?.recipientCode;
    if (!code) return;
    try {
      await navigator.clipboard.writeText(code);
      toast('Kode botol disalin. Bagikan agar orang bisa mengirim botol pribadi kepadamu.');
    } catch {
      toast('Gagal menyalin otomatis. Pilih dan salin kode secara manual.');
    }
  });
  $('#cellularSwitch').addEventListener('click', () => {
    state.settings.allowCellular = !state.settings.allowCellular;
    saveSettings();
    renderProfileDynamic();
  });

  const rangeBindings = [
    ['#ttlRange', '#ttlOut', 'ttlDays', (value) => `${value} hari`],
    ['#quotaRange', '#quotaOut', 'quotaMb', (value) => `${value} MB`],
    ['#batteryRange', '#batteryOut', 'minBattery', (value) => `${value}%`],
  ];
  for (const [rangeSel, outSel, key, format] of rangeBindings) {
    const input = $(rangeSel);
    const output = $(outSel);
    input.addEventListener('input', () => {
      output.textContent = format(Number(input.value));
      updateRangeFill(input);
    });
    input.addEventListener('change', () => {
      state.settings[key] = Number(input.value);
      saveSettings();
      renderProfileDynamic();
      updateComposeUI();
    });
  }

  // Connectivity
  window.addEventListener('offline', () => {
    state.online = false;
    state.loading = false;
    renderPill();
    renderQueue();
    renderRadar();
    updateServerInfo();
    updateInfoDialog();
    toast('Kamu offline. Botol tetap aman di antrean.');
  });
  window.addEventListener('online', async () => {
    await refreshData({ silent: true });
    if (state.online && state.settings.sailing && state.settings.queue.length) uploadQueue();
  });
}

/* ------------------------------- BOOT ------------------------------- */
async function boot() {
  hydrateIcons(document);
  hydrateLogos(document);
  bindEvents();
  renderProfileDynamic();
  syncProfileInputs();
  syncComposeInputs();
  state.tab = tabFromHash();
  activateTab(state.tab, { updateHash: false });
  initMap();
  renderQueue();
  renderRadar();
  updateComposeUI();
  updateServerInfo();
  updateInfoDialog();
  refreshData();
  ensureIdentity();
  requestAnimationFrame(() => positionIndicator({ animate: false }));
  window.setTimeout(() => positionIndicator({ animate: false }), 350);
  window.setInterval(() => {
    if (document.visibilityState === 'visible') refreshData({ silent: true });
  }, 20000);
}

boot();
