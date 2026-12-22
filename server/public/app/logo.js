/**
 * BOTOL ARUS — logo mark.
 * Minimalist geometric bottle + ocean wave + 3 connected relay dots.
 * One inline SVG that stays crisp at 24 px in the top bar and 512 px as an app icon.
 * No external files, no tiny details.
 */
let uidCounter = 0;

export function botolArusMark({ size = 32, uid, labelled = false, className = '' } = {}) {
  const id = `ba-${uid || ++uidCounter}`;
  const a11y = labelled
    ? 'role="img" aria-label="BOTOL ARUS"'
    : 'aria-hidden="true" focusable="false"';
  return `<svg class="ba-mark${className ? ` ${className}` : ''}" xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 64 64" ${a11y}>
  <defs>
    <linearGradient id="${id}-bg" x1="10" y1="6" x2="56" y2="60" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#0B192C"/>
      <stop offset=".55" stop-color="#0B2A3C"/>
      <stop offset="1" stop-color="#0F766E"/>
    </linearGradient>
    <linearGradient id="${id}-wave" x1="20" y1="38" x2="44" y2="54" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#2DD4BF"/>
      <stop offset="1" stop-color="#14B8A6"/>
    </linearGradient>
    <clipPath id="${id}-clip">
      <path d="M28 17h8c0 4.2 9 6.4 9 15v12.5c0 5-4 9-9 9H28c-5 0-9-4-9-9V32c0-8.6 9-10.8 9-15Z"/>
    </clipPath>
  </defs>
  <rect x="2" y="2" width="60" height="60" rx="17" fill="url(#${id}-bg)"/>
  <rect x="2.5" y="2.5" width="59" height="59" rx="16.5" fill="none" stroke="#FFFFFF" stroke-opacity=".12"/>
  <path d="M13 57.4c4.4-2.6 8.3-2.6 12.5 0s8.1 2.6 12.5 0 8.4-2.6 12.5 0" fill="none" stroke="#2DD4BF" stroke-opacity=".8" stroke-width="2.2" stroke-linecap="round"/>
  <rect x="26.5" y="6.5" width="11" height="5.8" rx="2.4" fill="#F8FAFC"/>
  <rect x="28" y="11.5" width="8" height="6.5" fill="#F8FAFC"/>
  <path d="M28 17h8c0 4.2 9 6.4 9 15v12.5c0 5-4 9-9 9H28c-5 0-9-4-9-9V32c0-8.6 9-10.8 9-15Z" fill="#F8FAFC"/>
  <g clip-path="url(#${id}-clip)">
    <path d="M16 41.5c4.3-4.6 8.7-4.6 13 0s8.7 4.6 13 0c1.6-1.7 3.3-2.4 5-2.6V58H16Z" fill="url(#${id}-wave)"/>
    <path d="M25.5 30.5 32 26.5l6.5 4" fill="none" stroke="#0B192C" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="25.5" cy="30.5" r="2.7" fill="#0B192C"/>
    <circle cx="32" cy="26.5" r="2.7" fill="#0B192C"/>
    <circle cx="38.5" cy="30.5" r="2.7" fill="#0B192C"/>
  </g>
</svg>`;
}

/** Fills every [data-logo] placeholder inside `root` once. */
export function hydrateLogos(root = document) {
  root.querySelectorAll('[data-logo]').forEach((el) => {
    if (el.dataset.logoReady === '1') return;
    const size = Number(el.dataset.logoSize) || 30;
    el.innerHTML = botolArusMark({ size });
    el.dataset.logoReady = '1';
  });
}
