package io.kortex.rag.vectorstore

import androidx.room.*

@Entity(tableName = "vector_store")
data class VectorEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "content") val content: String,
    @ColumnInfo(name = "metadata") val metadata: String,      // JSON string
    @ColumnInfo(name = "embedding") val embedding: ByteArray, // FloatArray as bytes
)

@Dao
interface VectorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: VectorEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<VectorEntity>)

    @Query("SELECT * FROM vector_store")
    suspend fun getAll(): List<VectorEntity>

    @Query("DELETE FROM vector_store")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM vector_store")
    suspend fun count(): Int
}

@Database(entities = [VectorEntity::class], version = 1, exportSchema = false)
abstract class VectorDatabase : RoomDatabase() {
    abstract fun vectorDao(): VectorDao
}
