// Penyaring awal otomatis. Laporan yang ditandai masuk antrean moderasi manusia
// di dashboard GAMARASA. Laporan bersih langsung terbit (auto-publish).
const FLAG_PATTERNS = [
  { reason: 'kata_kasar', re: /\b(bangsat|anjing|goblok|tolol|kontol|memek|ngentot|bajingan)\b/i },
  { reason: 'judi_online', re: /\b(judi\s*online|slot\s*gacor|togel|kasino\s*online)\b/i },
  { reason: 'pinjol_penipuan', re: /\b(pinjol|pinjaman\s*cepat|transfer\s*dulu|rekening\s*pribadi|klik\s*link\s*hadiah)\b/i },
  { reason: 'provokasi', re: /\b(bunuh|bacok|bakar\s*rumah|serang\s*warga|usir\s*warga)\b/i },
  { reason: 'tautan_pendek', re: /\b(bit\.ly|tinyurl\.com|s\.id\/|linktr\.ee)\b/i },
];

export function moderateReport(report) {
  const text = [report.title, report.body, report.action || ''].join('\n');
  const reasons = [];
  for (const { reason, re } of FLAG_PATTERNS) {
    if (re.test(text)) reasons.push(reason);
  }
  return { flagged: reasons.length > 0, reasons };
}
