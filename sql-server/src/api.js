'use strict';

const express = require('express');
const { requireAuth } = require('./auth');

// Driver tedious trả BIGINT dưới dạng chuỗi nên mọi số đều ép qua Number.
const num = (value) => Number(value ?? 0);
const str = (value) => String(value ?? '');

const shape = {
  stats: ([rows]) => ({ trips: num(rows[0]?.trips), favorites: num(rows[0]?.favorites), reviews: num(rows[0]?.reviews) }),
  summary: ([totals, categories, balances]) => ({
    totalBudget: num(totals[0]?.total_budget),
    totalSpent: num(totals[0]?.total_spent),
    expenseCount: num(totals[0]?.expense_count),
    categories: categories.map((c) => ({ category: str(c.category), total: num(c.total_amount), count: num(c.expense_count) })),
    balances: balances.map((b) => ({ name: str(b.nickname), paid: num(b.paid), share: num(b.share_amount), balance: num(b.balance) })),
  }),
  report: ([trip, members, activities, expenses]) => ({
    trip: {
      code: str(trip[0]?.trip_code),
      title: str(trip[0]?.title),
      destination: str(trip[0]?.destination),
      startDate: num(trip[0]?.start_date),
      endDate: num(trip[0]?.end_date),
      totalBudget: num(trip[0]?.total_budget),
      totalSpent: num(trip[0]?.total_spent),
      memberCount: num(trip[0]?.member_count),
      status: str(trip[0]?.effective_status),
    },
    members: members.map((m) => ({
      name: str(m.nickname),
      role: str(m.role),
      active: Boolean(m.is_active),
      paid: num(m.paid),
      share: num(m.share_amount),
      balance: num(m.balance),
    })),
    activities: activities.map((a) => ({
      day: num(a.day_index),
      order: num(a.order_index),
      startMin: num(a.start_time_min),
      endMin: num(a.end_time_min),
      title: str(a.title),
      location: str(a.location),
      cost: num(a.cost_estimate),
      status: str(a.status),
    })),
    expenses: expenses.map((e) => ({
      date: num(e.expense_date),
      title: str(e.title),
      payer: str(e.payer),
      category: str(e.category),
      amount: num(e.amount),
    })),
  }),
};

function createApp({ repo, verifyIdToken, logger = console }) {
  const app = express();
  app.disable('x-powered-by');

  app.get('/health', async (req, res) => {
    let database = true;
    try {
      await repo.ping();
    } catch {
      database = false;
    }
    res.status(database ? 200 : 503).json({ ok: database, database });
  });

  const api = express.Router();
  api.use(requireAuth(verifyIdToken));

  api.get('/me/stats', async (req, res) => {
    const userId = await repo.userId(req.uid);
    if (!userId) return res.status(404).json({ error: 'not_synced' });
    return res.json(shape.stats(await repo.userStats(userId)));
  });

  /** Chỉ thành viên của chuyến (kiểm tra trong SQL) mới đọc được. */
  const tripRoute = (load, shaper) => async (req, res) => {
    const userId = await repo.userId(req.uid);
    const tripId = await repo.tripId(req.params.tripId);
    if (!userId || !tripId || !(await repo.isMember(tripId, userId))) return res.status(403).json({ error: 'forbidden' });
    return res.json(shaper(await load(tripId)));
  };
  api.get('/trips/:tripId/expense-summary', tripRoute((id) => repo.expenseSummary(id), shape.summary));
  api.get('/trips/:tripId/report', tripRoute((id) => repo.tripReport(id), shape.report));

  app.use('/api', api);
  app.use((error, req, res, next) => {
    logger.error(`[api] ${req.method} ${req.path}: ${error.message}`);
    if (res.headersSent) return next(error);
    return res.status(500).json({ error: 'server_error' });
  });
  return app;
}

module.exports = { createApp, shape };
