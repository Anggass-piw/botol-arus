import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createBotolArusServer } from './app.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const serverRoot = path.join(__dirname, '..');

const port = Number(process.env.PORT || 8787);
const host = process.env.HOST || '0.0.0.0';
const dbPath = process.env.DB_PATH || path.join(serverRoot, 'data', 'botol-arus.sqlite');

fs.mkdirSync(path.dirname(dbPath), { recursive: true });

const app = createBotolArusServer({ dbPath });

app.server.listen(port, host, () => {
  console.log('==========================================================');
  console.log('  GAMARASA • BOTOL ARUS backend');
  console.log(`  URL            : http://localhost:${port}`);
  console.log(`  Dashboard      : http://localhost:${port}/`);
  console.log(`  Database       : ${dbPath}`);
  console.log(`  Server pubkey  : ${app.config.serverPublicKeyB64}`);
  console.log(`  Recipient hash : ${app.config.serverRecipientHash}`);
  console.log(`  Admin token    : ${process.env.ADMIN_TOKEN ? '(from ADMIN_TOKEN)' : 'gamarsa-dev-admin (development only)'}`);
  console.log('==========================================================');
});

function shutdown() {
  app.server.close(() => {
    app.close();
    process.exit(0);
  });
  setTimeout(() => process.exit(0), 1500).unref();
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
