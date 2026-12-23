-- Stored procedure cho REST API. Chạy sau 04.
USE TripMateDB;
GO
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
GO

CREATE OR ALTER PROCEDURE dbo.sp_GetUserStats @UserId BIGINT
AS
BEGIN
    SET NOCOUNT ON;
    SELECT
        (SELECT COUNT(*) FROM dbo.trip_members
          WHERE user_id = @UserId AND join_status = 'APPROVED' AND is_active = 1) AS trips,
        (SELECT COUNT(*) FROM dbo.favorite_places WHERE user_id = @UserId) AS favorites,
        (SELECT COUNT(*) FROM dbo.place_reviews WHERE user_id = @UserId) AS reviews;
END;
GO

-- 3 result set: tổng, theo danh mục, số dư từng thành viên.
CREATE OR ALTER PROCEDURE dbo.sp_GetTripExpenseSummary @TripId BIGINT
AS
BEGIN
    SET NOCOUNT ON;

    SELECT t.total_budget,
           ISNULL((SELECT SUM(amount) FROM dbo.v_valid_expenses WHERE trip_id = @TripId), 0) AS total_spent,
           (SELECT COUNT(*) FROM dbo.v_valid_expenses WHERE trip_id = @TripId) AS expense_count
    FROM dbo.trips t WHERE t.trip_id = @TripId;

    SELECT category, total_amount, expense_count
    FROM dbo.v_trip_category_totals WHERE trip_id = @TripId
    ORDER BY total_amount DESC, category;

    SELECT nickname, paid, share_amount, balance
    FROM dbo.v_trip_member_balances
    WHERE trip_id = @TripId AND (join_status = 'APPROVED' OR balance <> 0)
    ORDER BY balance DESC, nickname;
END;
GO

-- 4 result set: chuyến đi, thành viên, hoạt động, khoản chi.
CREATE OR ALTER PROCEDURE dbo.sp_GetTripReport @TripId BIGINT
AS
BEGIN
    SET NOCOUNT ON;

    SELECT trip_code, title, destination, start_date, end_date, total_budget, total_spent, member_count, effective_status
    FROM dbo.v_trip_overview WHERE trip_id = @TripId;

    SELECT b.nickname, m.role, b.is_active, b.paid, b.share_amount, b.balance
    FROM dbo.v_trip_member_balances b
    JOIN dbo.trip_members m ON m.trip_member_id = b.trip_member_id
    WHERE b.trip_id = @TripId AND b.join_status = 'APPROVED'
    ORDER BY m.role, b.nickname;

    SELECT day_index, order_index, start_time_min, end_time_min, title, location, cost_estimate, status
    FROM dbo.trip_activities WHERE trip_id = @TripId
    ORDER BY day_index, order_index;

    SELECT e.expense_date, e.title, m.nickname AS payer, c.name AS category, e.amount
    FROM dbo.expenses e
    JOIN dbo.trip_members m ON m.trip_member_id = e.payer_member_id
    JOIN dbo.categories c ON c.category_id = e.category_id
    WHERE e.trip_id = @TripId
    ORDER BY e.expense_date, e.expense_id;
END;
GO
