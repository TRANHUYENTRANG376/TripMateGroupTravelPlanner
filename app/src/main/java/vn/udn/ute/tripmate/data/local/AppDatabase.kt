package vn.udn.ute.tripmate.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import vn.udn.ute.tripmate.data.local.dao.*
import vn.udn.ute.tripmate.data.local.entity.*

@Database(
    entities = [
        UsersEntity::class,
        TripsEntity::class,
        TripMembersEntity::class,
        PlacesEntity::class,
        PlaceImagesEntity::class,
        FavoritePlacesEntity::class,
        PlaceReviewsEntity::class,
        TripActivitiesEntity::class,
        PrepConfigsEntity::class,
        TripAlarmsEntity::class,
        CategoriesEntity::class,
        ExpensesEntity::class,
        ExpenseSplitsEntity::class,
        SettlementTransactionsEntity::class,
        PollsEntity::class,
        PollOptionsEntity::class,
        PollVotesEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun usersDao(): UsersDao
    abstract fun tripsDao(): TripsDao
    abstract fun tripMembersDao(): TripMembersDao

    abstract fun placesDao(): PlacesDao
    abstract fun placeImagesDao(): PlaceImagesDao
    abstract fun favoritePlacesDao(): FavoritePlacesDao
    abstract fun placeReviewsDao(): PlaceReviewsDao

    abstract fun tripActivitiesDao(): TripActivitiesDao
    abstract fun prepConfigsDao(): PrepConfigsDao
    abstract fun tripAlarmsDao(): TripAlarmsDao

    abstract fun categoriesDao(): CategoriesDao
    abstract fun expensesDao(): ExpensesDao
    abstract fun expenseSplitsDao(): ExpenseSplitsDao
    abstract fun settlementTransactionsDao(): SettlementTransactionsDao

    abstract fun pollsDao(): PollsDao
    abstract fun pollOptionsDao(): PollOptionsDao
    abstract fun pollVotesDao(): PollVotesDao

    // H-05/H-06: only adds DAO queries; does not change existing Room tables.
    abstract fun memberPollDao(): MemberPollDao
}
