-- View thống kê. Chạy sau 03.
USE TripMateDB;
GO
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
GO

-- Khoản chi hợp lệ: tổng phần chia đúng bằng số tiền (cùng quy tắc với DebtSimplifier của app).
CREATE OR ALTER VIEW dbo.v_valid_expenses AS
SELECT e.expense_id, e.trip_id, e.payer_member_id, e.category_id, e.title, e.amount, e.expense_date
FROM dbo.expenses e
WHERE e.amount = (SELECT SUM(s.split_amount) FROM dbo.expense_splits s WHERE s.expense_id = e.expense_id);
GO

CREATE OR ALTER VIEW dbo.v_trip_category_totals AS
SELECT e.trip_id, c.name AS category, SUM(e.amount) AS total_amount, COUNT(*) AS expense_count
FROM dbo.v_valid_expenses e
JOIN dbo.categories c ON c.category_id = e.category_id
GROUP BY e.trip_id, c.name;
GO

-- balance > 0: được nợ; balance < 0: đang nợ.
CREATE OR ALTER VIEW dbo.v_trip_member_balances AS
SELECT m.trip_id,
       m.trip_member_id,
       m.nickname,
       m.join_status,
       m.is_active,
       ISNULL(p.paid, 0)      AS paid,
       ISNULL(s.share, 0)     AS share_amount,
       ISNULL(o.sent, 0)      AS settled_sent,
       ISNULL(i.received, 0)  AS settled_received,
       ISNULL(p.paid, 0) - ISNULL(s.share, 0) + ISNULL(o.sent, 0) - ISNULL(i.received, 0) AS balance
FROM dbo.trip_members m
LEFT JOIN (SELECT payer_member_id AS id, SUM(amount) AS paid FROM dbo.v_valid_expenses GROUP BY payer_member_id) p
       ON p.id = m.trip_member_id
LEFT JOIN (SELECT sp.member_id AS id, SUM(sp.split_amount) AS share
           FROM dbo.expense_splits sp JOIN dbo.v_valid_expenses e ON e.expense_id = sp.expense_id
           GROUP BY sp.member_id) s
       ON s.id = m.trip_member_id
LEFT JOIN (SELECT from_member_id AS id, SUM(amount) AS sent FROM dbo.settlement_transactions
           WHERE status = 'COMPLETED' GROUP BY from_member_id) o
       ON o.id = m.trip_member_id
LEFT JOIN (SELECT to_member_id AS id, SUM(amount) AS received FROM dbo.settlement_transactions
           WHERE status = 'COMPLETED' GROUP BY to_member_id) i
       ON i.id = m.trip_member_id;
GO

-- Trạng thái ONGOING / COMPLETED suy ra theo ngày (múi giờ Việt Nam), giống app.
CREATE OR ALTER VIEW dbo.v_trip_overview AS
SELECT t.trip_id, t.trip_code, t.title, t.destination, t.start_date, t.end_date, t.total_budget,
       CASE
           WHEN t.status = 'CANCELLED' THEN 'CANCELLED'
           WHEN d.today < d.first_day THEN 'PLANNING'
           WHEN d.today > d.last_day THEN 'COMPLETED'
           ELSE 'ONGOING'
       END AS effective_status,
       (SELECT COUNT(*) FROM dbo.trip_members m
         WHERE m.trip_id = t.trip_id AND m.join_status = 'APPROVED' AND m.is_active = 1) AS member_count,
       ISNULL((SELECT SUM(e.amount) FROM dbo.v_valid_expenses e WHERE e.trip_id = t.trip_id), 0) AS total_spent
FROM dbo.trips t
CROSS APPLY (SELECT
    CAST(DATEADD(HOUR, 7, SYSUTCDATETIME()) AS DATE) AS today,
    CAST(DATEADD(SECOND, t.start_date / 1000 + 25200, '1970-01-01') AS DATE) AS first_day,
    CAST(DATEADD(SECOND, t.end_date / 1000 + 25200, '1970-01-01') AS DATE) AS last_day) d;
GO
