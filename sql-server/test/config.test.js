'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { loadConfig } = require('../src/config');
const { poolConfig } = require('../src/db');

const keyFile = () => {
  const file = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'tripmate-')), 'key.json');
  fs.writeFileSync(file, '{}');
  return file;
};

test('thiếu mật khẩu khi không dùng Windows auth thì báo lỗi', () => {
  assert.throws(() => loadConfig({}), /SQL_USER/);
});

test('service account phải nằm ngoài thư mục dự án', () => {
  const inside = path.join(__dirname, 'key.json');
  assert.throws(() => loadConfig({ SQL_WINDOWS_AUTH: 'true', FIREBASE_SERVICE_ACCOUNT: inside }), /NGOÀI/);
});

test('mặc định an toàn: chỉ nghe 127.0.0.1, cổng 3000, database TripMateDB', () => {
  const config = loadConfig({ SQL_WINDOWS_AUTH: 'true', FIREBASE_SERVICE_ACCOUNT: keyFile() });
  assert.equal(config.host, '127.0.0.1');
  assert.equal(config.port, 3000);
  assert.equal(config.sql.database, 'TripMateDB');
});

test('tài khoản SQL với instance có tên', () => {
  const pool = poolConfig({ server: 'localhost\\SQLEXPRESS', database: 'd', user: 'u', password: 'p', trustCert: true });
  assert.equal(pool.server, 'localhost');
  assert.equal(pool.options.instanceName, 'SQLEXPRESS');
  assert.equal(pool.port, undefined);
});
