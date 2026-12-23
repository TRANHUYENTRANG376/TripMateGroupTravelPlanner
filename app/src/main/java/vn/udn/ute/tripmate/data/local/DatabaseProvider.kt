package vn.udn.ute.tripmate.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object DatabaseProvider {
    @Volatile
    private var INSTANCE: AppDatabase? = null

    private val databaseScope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO,
        )

    fun getDatabase(context: Context): AppDatabase {
        return INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room
                .databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tripmate_database",
                ).addCallback(
                    object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)

                            databaseScope.launch {
                                val database = INSTANCE ?: return@launch
                                SeedData.populate(database)
                            }
                        }
                    },
                ).build()
                .also {
                    INSTANCE = it
                }
        }
    }
}
