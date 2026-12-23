'use strict';

/**
 * Lớp mỏng trên mssql. Mọi giá trị đi vào câu lệnh đều qua tham số (@ten), không ghép chuỗi.
 */
async function createDb(config) {
  const sql = config.windowsAuth ? require('mssql/msnodesqlv8') : require('mssql');
  const pool = new sql.ConnectionPool(poolConfig(config));
  pool.on('error', (error) => console.error('[sql] pool:', error.message));
  await pool.connect();
  return wrap(sql, pool);
}

function poolConfig(config) {
  if (config.windowsAuth) {
    const server = config.port ? `${config.server},${config.port}` : config.server;
    return {
      connectionString:
        `Driver={${config.odbcDriver}};Server=${server};Database=${config.database};` +
        `Trusted_Connection=yes;TrustServerCertificate=${config.trustCert ? 'yes' : 'no'};`,
    };
  }
  const [host, instanceName] = config.server.split('\\');
  return {
    server: host,
    port: instanceName && !config.port ? undefined : config.port,
    database: config.database,
    user: config.user,
    password: config.password,
    options: { instanceName, trustServerCertificate: config.trustCert, encrypt: true },
  };
}

function bind(sql, request, params) {
  for (const [name, value] of Object.entries(params)) {
    if (value === null || value === undefined) request.input(name, sql.NVarChar(4000), null);
    else if (typeof value === 'boolean') request.input(name, sql.Bit, value);
    else if (typeof value === 'number') request.input(name, Number.isInteger(value) ? sql.BigInt : sql.Float, value);
    else request.input(name, sql.NVarChar(sql.MAX), String(value));
  }
  return request;
}

function wrap(sql, pool) {
  const executor = (makeRequest) => ({
    async query(text, params = {}) {
      const result = await bind(sql, makeRequest(), params).query(text);
      return result.recordset ?? [];
    },
    /** Trả mảng các result set. */
    async procedure(name, params = {}) {
      const result = await bind(sql, makeRequest(), params).execute(name);
      return result.recordsets;
    },
  });

  return {
    ...executor(() => pool.request()),
    async transaction(work) {
      const transaction = new sql.Transaction(pool);
      await transaction.begin();
      try {
        const value = await work(executor(() => new sql.Request(transaction)));
        await transaction.commit();
        return value;
      } catch (error) {
        await transaction.rollback().catch(() => {});
        throw error;
      }
    },
    close: () => pool.close(),
  };
}

module.exports = { createDb, poolConfig };
