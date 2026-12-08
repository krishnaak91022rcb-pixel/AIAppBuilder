package com.mera.hisab

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** type: INCOME, EXPENSE, LEND(उधार दिया), LEND_BACK(वापस मिला), BORROW(उधार लिया), REPAY(वापस किया) */
@Entity(tableName = "txn")
data class Txn(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val type: String,
    val amount: Double,
    val category: String = "",
    val person: String = "",
    val note: String = "",
    val items: String = "",          // "चाय|20;;खाना|60"  -> किस चीज़ में कितना
    val time: Long = System.currentTimeMillis(),
    val dueDate: Long = 0L,
    val interest: Double = 0.0,
    val inBalance: Boolean = true,   // false = पुराना हिसाब, बैलेंस में न जुड़े
    val family: Boolean = false,     // पारिवारिक कर्ज अलग
    val receipt: String = "",
    val deleted: Boolean = false,
    val updated: Long = System.currentTimeMillis()
)

@Dao
interface TxnDao {
    @Query("SELECT * FROM txn WHERE deleted=0 ORDER BY time DESC") fun live(): Flow<List<Txn>>
    @Query("SELECT * FROM txn WHERE deleted=1 ORDER BY updated DESC") fun bin(): Flow<List<Txn>>
    @Query("SELECT * FROM txn") suspend fun all(): List<Txn>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(t: Txn)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAll(l: List<Txn>)
    @Query("DELETE FROM txn WHERE id=:id") suspend fun purge(id: String)
}

@Database(entities = [Txn::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): TxnDao
    companion object {
        @Volatile private var inst: Db? = null
        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "hisab.db").build().also { inst = it }
        }
    }
}
