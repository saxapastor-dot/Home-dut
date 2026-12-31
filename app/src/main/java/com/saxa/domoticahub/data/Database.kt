package com.saxa.domoticahub.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HubDao {
    @Query("SELECT * FROM devices ORDER BY createdAt, name")
    fun observeDevices(): Flow<List<Device>>

    @Query("SELECT * FROM devices ORDER BY createdAt, name")
    suspend fun devices(): List<Device>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun device(id: String): Device?

    // Upsert (y no REPLACE) para no borrar en cascada las acciones de escena al actualizar.
    @Upsert
    suspend fun upsertDevice(device: Device)

    @Update
    suspend fun updateDevice(device: Device)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteDevice(id: String)

    @Query("SELECT * FROM rooms ORDER BY id")
    fun observeRooms(): Flow<List<HomeRoom>>

    @Query("SELECT * FROM rooms ORDER BY id")
    suspend fun rooms(): List<HomeRoom>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRoom(room: HomeRoom): Long

    @Query("UPDATE OR IGNORE rooms SET name = :name WHERE id = :id")
    suspend fun renameRoom(id: Long, name: String)

    @Query("DELETE FROM rooms WHERE id = :id")
    suspend fun deleteRoom(id: Long)

    @Query("UPDATE devices SET roomId = NULL WHERE roomId = :roomId")
    suspend fun clearRoom(roomId: Long)

    @Query("SELECT * FROM scenes ORDER BY id")
    fun observeScenes(): Flow<List<Scene>>

    @Query("SELECT * FROM scenes ORDER BY id")
    suspend fun scenes(): List<Scene>

    @Query("SELECT * FROM scene_actions")
    fun observeActions(): Flow<List<SceneAction>>

    @Query("SELECT * FROM scene_actions")
    suspend fun actions(): List<SceneAction>

    @Query("SELECT * FROM scene_actions WHERE sceneId = :sceneId")
    suspend fun actionsFor(sceneId: Long): List<SceneAction>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScene(scene: Scene): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActions(actions: List<SceneAction>)

    @Query("DELETE FROM scenes WHERE id = :id")
    suspend fun deleteScene(id: Long)

    @Query("DELETE FROM devices")
    suspend fun clearDevices()

    @Query("DELETE FROM rooms")
    suspend fun clearRooms()

    @Query("DELETE FROM scenes")
    suspend fun clearScenes()
}

@Database(
    entities = [Device::class, HomeRoom::class, Scene::class, SceneAction::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): HubDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "hub.db").build()
    }
}
