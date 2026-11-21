package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.UsersEntity

@Dao
interface UsersDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UsersEntity): Long

    @Update
    suspend fun updateUser(user: UsersEntity)

    @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
    suspend fun getUserById(userId: Long): UsersEntity?

    @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
    fun observeUserById(userId: Long): Flow<UsersEntity?>

    @Query("SELECT * FROM users WHERE email = :email LIMIT 1")
    suspend fun getUserByEmail(email: String): UsersEntity?

    @Query("SELECT * FROM users WHERE phone_number = :phone LIMIT 1")
    suspend fun getUserByPhone(phone: String): UsersEntity?

    @Query("SELECT * FROM users ORDER BY user_id DESC")
    fun getAllUsers(): Flow<List<UsersEntity>>

    @Query("DELETE FROM users WHERE user_id = :userId")
    suspend fun deleteUserById(userId: Long)
}
