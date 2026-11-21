package vn.udn.ute.tripmate.data.repository

import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.dao.TripsDao
import vn.udn.ute.tripmate.data.local.entity.TripsEntity

class TripRepository(
    private val tripsDao: TripsDao
) {

    fun getTripsCreatedByUser(userId: Long): Flow<List<TripsEntity>> {
        return tripsDao.getTripsCreatedByUser(userId)
    }

    fun getTripsOfUser(userId: Long): Flow<List<TripsEntity>> {
        return tripsDao.getTripsOfUser(userId)
    }

    suspend fun getTripById(tripId: Long): TripsEntity? {
        return tripsDao.getTripById(tripId)
    }

    suspend fun getTripByCode(tripCode: String): TripsEntity? {
        return tripsDao.getTripByCode(tripCode)
    }

    suspend fun insertTrip(trip: TripsEntity): Long {
        return tripsDao.insertTrip(trip)
    }

    suspend fun updateTrip(trip: TripsEntity) {
        tripsDao.updateTrip(trip)
    }

    suspend fun deleteTripById(tripId: Long) {
        tripsDao.deleteTripById(tripId)
    }
    fun searchTrips(
        userId: Long,
        keyword: String
    ): Flow<List<TripsEntity>> {
        return tripsDao.searchTrips(
            userId = userId,
            keyword = keyword
        )
    }

    suspend fun kiemTraMaChuyenDi(ma: String): Boolean {
        return tripsDao.getTripByCode(ma) == null
    }

    suspend fun taoMaChuyenDiHopLe(): String {
        repeat(5) {
            val ma = vn.udn.ute.tripmate.domain.util.TripCodeGenerator.taoMaChuyenDi()

            if (kiemTraMaChuyenDi(ma)) {
                return ma
            }
        }

        throw IllegalStateException("Không thể tạo mã chuyến đi duy nhất")
    }
    suspend fun huyChuyenDi(tripId: Long) {
        tripsDao.softDeleteTrip(
            tripId = tripId,
            updatedAt = System.currentTimeMillis()
        )
    }
}