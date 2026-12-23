'use strict';

const fs = require('node:fs');
const path = require('node:path');

const PROJECT_DIR = path.resolve(__dirname, '..', '..');

const isTrue = (value) => String(value ?? '').trim().toLowerCase() === 'true';

/** Đọc cấu hình từ biến môi trường. Ném Error có thông báo dễ hiểu nếu thiếu. */
function loadConfig(env = process.env) {
  const windowsAuth = isTrue(env.SQL_WINDOWS_AUTH);
  if (!windowsAuth && (!env.SQL_USER || !env.SQL_PASSWORD)) {
    throw new Error('Thiếu SQL_USER / SQL_PASSWORD (hoặc đặt SQL_WINDOWS_AUTH=true) trong .env');
  }

  const keyPath = env.FIREBASE_SERVICE_ACCOUNT;
  if (!keyPath) throw new Error('Thiếu FIREBASE_SERVICE_ACCOUNT trong .env');
  const resolvedKey = path.resolve(keyPath);
  if (!path.relative(PROJECT_DIR, resolvedKey).startsWith('..') && !path.isAbsolute(path.relative(PROJECT_DIR, resolvedKey))) {
    throw new Error('FIREBASE_SERVICE_ACCOUNT phải nằm NGOÀI thư mục dự án để không bị commit');
  }
  if (!fs.existsSync(resolvedKey)) throw new Error('Không thấy file FIREBASE_SERVICE_ACCOUNT');

  return {
    sql: {
      server: env.SQL_SERVER || 'localhost',
      port: env.SQL_PORT ? Number(env.SQL_PORT) : undefined,
      database: env.SQL_DATABASE || 'TripMateDB',
      user: env.SQL_USER,
      password: env.SQL_PASSWORD,
      windowsAuth,
      odbcDriver: env.SQL_ODBC_DRIVER || 'ODBC Driver 17 for SQL Server',
      trustCert: isTrue(env.SQL_TRUST_CERT ?? 'true'),
    },
    serviceAccountPath: resolvedKey,
    port: Number(env.PORT || 3000),
    host: env.HOST || '127.0.0.1',
  };
}

module.exports = { loadConfig };
