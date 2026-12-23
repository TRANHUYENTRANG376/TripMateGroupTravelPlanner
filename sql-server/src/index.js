'use strict';

const path = require('node:path');
require('dotenv').config({ path: path.join(__dirname, '..', '.env'), quiet: true });

const { cert, initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');
const { getFirestore } = require('firebase-admin/firestore');
const { createApp } = require('./api');
const { loadConfig } = require('./config');
const { createDb } = require('./db');
const { firestoreSource } = require('./firestoreSource');
const { createRepo } = require('./repo');
const { Mirror } = require('./sync');

const RETRY_MS = 15_000;

async function connectWithRetry(config) {
  for (;;) {
    try {
      return await createDb(config);
    } catch (error) {
      console.error(`[sql] Chưa kết nối được (${error.message}). Thử lại sau ${RETRY_MS / 1000}s.`);
      await new Promise((resolve) => setTimeout(resolve, RETRY_MS));
    }
  }
}

async function main() {
  const config = loadConfig();
  initializeApp({ credential: cert(config.serviceAccountPath) });
  const db = await connectWithRetry(config.sql);

  createApp({ repo: createRepo(db), verifyIdToken: (token) => getAuth().verifyIdToken(token) }).listen(
    config.port,
    config.host,
    (error) => {
      if (error) {
        console.error(`[api] Không mở được cổng ${config.port}: ${error.message}`);
        process.exit(1);
      }
      console.log(`[api] http://${config.host}:${config.port}`);
    },
  );

  const mirror = new Mirror(db, firestoreSource(getFirestore()));
  console.log('[sync] Đang nạp dữ liệu từ Firestore...');
  await mirror.backfill();
  mirror.watch();
  console.log('[sync] Nạp xong, đang lắng nghe thay đổi.');
}

process.on('unhandledRejection', (error) => console.error('[server]', error?.message || error));

main().catch((error) => {
  console.error(`[server] ${error.message}`);
  process.exit(1);
});
