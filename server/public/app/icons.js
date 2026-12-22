/**
 * BOTOL ARUS — thin outline icon set (Lucide style, 24 px grid).
 * One consistent stroke weight (1.75 px, overridden to 2.05 px for active tabs).
 */
const PATHS = {
  map: '<path d="M9 4 3 6v14l6-2 6 2 6-2V4l-6 2-6-2Z"/><path d="M9 4v14"/><path d="M15 6v14"/>',
  inbox: '<path d="M22 12h-6l-2 3h-4l-2-3H2"/><path d="M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11Z"/>',
  bottlePlus: '<path d="M9 2.75h4.5"/><path d="M9.5 2.75v3.9L7 8.9a3 3 0 0 0-1.2 2.4v7a2.9 2.9 0 0 0 2.9 2.9h5.1a2.9 2.9 0 0 0 2.9-2.9v-7A3 3 0 0 0 15.5 8.9l-2.5-2.25v-3.9"/><path d="M19.75 4.25v5"/><path d="M17.25 6.75h5"/>',
  send: '<path d="m21.5 2.5-7 19-4.2-8.8-8.8-4.2 20-6Z"/><path d="M21.5 2.5 10.3 12.7"/>',
  radar: '<path d="M19.07 4.93A10 10 0 0 0 6.99 3.34"/><path d="M2.29 9.62A10 10 0 1 0 21.31 8.35"/><path d="M16.24 7.76A6 6 0 1 0 8.23 16.67"/><path d="M17.99 11.66A6 6 0 0 1 15.77 16.67"/><circle cx="12" cy="12" r="2"/><path d="m13.41 10.59 5.66-5.66"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0"/>',
  bell: '<path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/>',
  upload: '<path d="M12 16V4"/><path d="m7 9 5-5 5 5"/><path d="M4.5 20h15"/>',
  trash: '<path d="M4 7h16"/><path d="M9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2"/><path d="m6 7 .8 12.1A2 2 0 0 0 8.8 21h6.4a2 2 0 0 0 2-1.9L18 7"/>',
  copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V6a2 2 0 0 1 2-2h9"/>',
  x: '<path d="M6 6l12 12"/><path d="M18 6 6 18"/>',
  refresh: '<path d="M20 11a8 8 0 0 0-14.9-3"/><path d="M4 5v3h3"/><path d="M4 13a8 8 0 0 0 14.9 3"/><path d="M20 19v-3h-3"/>',
  arrowRight: '<path d="M5 12h14"/><path d="m13 6 6 6-6 6"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5"/><path d="M12 8h.01"/>',
  check: '<path d="m5 12 5 5L20 7"/>',
  wifi: '<path d="M2.5 9a15 15 0 0 1 19 0"/><path d="M5.5 12.5a10.5 10.5 0 0 1 13 0"/><path d="M8.5 16a5.5 5.5 0 0 1 7 0"/><circle cx="12" cy="19.2" r="1" fill="currentColor" stroke="none"/>',
  wifiOff: '<path d="M2.5 9a15 15 0 0 1 7-3.6"/><path d="M14.5 6a15 15 0 0 1 7 3"/><path d="M5.5 12.5a10.5 10.5 0 0 1 4-2.4"/><path d="M14.5 10.6a10.5 10.5 0 0 1 4 1.9"/><path d="M8.5 16a5.5 5.5 0 0 1 3-1.6"/><path d="M3 3l18 18"/>',
  shield: '<path d="M12 3 5 6v6c0 4.2 2.9 7.6 7 9 4.1-1.4 7-4.8 7-9V6l-7-3Z"/><path d="m9 12 2 2 4-4"/>',
  globe: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><path d="M12 3c3 3.5 3 14.5 0 18-3-3.5-3-14.5 0-18Z"/>',
  ship: '<path d="M21.5 18H2.5a3.5 3.5 0 0 0 3.5 3.5h12a3.5 3.5 0 0 0 3.5-3.5Z"/><path d="M20.5 14 10 2.5 3.5 14h17Z"/><path d="M10 2.5v15.5"/>',
  spinner: '<path d="M12 3a9 9 0 1 0 9 9" />',
};

export function icon(name, { size = 24, className = '' } = {}) {
  return `<svg class="icon${className ? ` ${className}` : ''}" xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" focusable="false">${PATHS[name] || ''}</svg>`;
}

/** Fills every [data-icon] placeholder inside `root` once. */
export function hydrateIcons(root = document) {
  root.querySelectorAll('[data-icon]').forEach((el) => {
    if (el.dataset.iconReady === '1') return;
    const size = Number(el.dataset.iconSize) || 0;
    el.innerHTML = icon(el.dataset.icon, size ? { size } : {});
    el.dataset.iconReady = '1';
  });
}
