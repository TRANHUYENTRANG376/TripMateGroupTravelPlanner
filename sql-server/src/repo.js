'use strict';

/** Truy vấn đọc cho REST API. tripId/uid là id Firestore, được ánh xạ qua firebase_id_map. */
function createRepo(db) {
  const mapped = async (table, key) => {
    const rows = await db.query('SELECT sql_id FROM dbo.firebase_id_map WHERE table_name = @table AND firebase_id = @key', { table, key });
    return rows.length ? Number(rows[0].sql_id) : null;
  };

  return {
    ping: async () => void (await db.query('SELECT 1 AS ok')),
    userId: (uid) => mapped('users', uid),
    tripId: (firebaseId) => mapped('trips', firebaseId),
    async isMember(tripId, userId) {
      const rows = await db.query(
        "SELECT 1 AS found FROM dbo.trip_members WHERE trip_id = @tripId AND user_id = @userId AND join_status = 'APPROVED' AND is_active = 1",
        { tripId, userId },
      );
      return rows.length > 0;
    },
    userStats: (userId) => db.procedure('dbo.sp_GetUserStats', { UserId: userId }),
    expenseSummary: (tripId) => db.procedure('dbo.sp_GetTripExpenseSummary', { TripId: tripId }),
    tripReport: (tripId) => db.procedure('dbo.sp_GetTripReport', { TripId: tripId }),
  };
}

module.exports = { createRepo };
