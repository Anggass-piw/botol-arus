# Changelog (v1.0.0)
## Keamanan
- Verifikasi Android dan server menolak copy_quota di atas 8 (sebelumnya 64).
- Penerima Android membatasi kuota bundle masuk maksimal 4.
- Tes baru: server/tests/quota.test.js.

## Fase 1 (inti)
- core/Delegation.kt + DelegationTest.kt: rantai delegasi bertanda tangan (8-4-2-1). BELUM disambungkan ke transfer.
- Kunci server tidak lagi disertakan dalam ZIP.

## Integrasi delegasi
- RelayCustody.kt (baru); ExchangeProtocol, DtnEngine, BotolDatabase disambungkan.
- Bundle tanpa bukti delegasi ditolak pada transfer antarperangkat (tidak kompatibel dengan APK lama).
- RelayCustodyTest.kt: transfer socket, restart, konkurensi, replay, rekonsiliasi.
