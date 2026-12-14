package org.sounddoctor.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import org.json.*
import org.sounddoctor.domain.*
import java.io.File
import javax.inject.Singleton

val Context.preferences by preferencesDataStore("preferences")

@Entity
data class Machine(
    @PrimaryKey val id: String, val name: String, val kind: Kind,
    val maker: String = "", val model: String = "", val purchase: String = "",
    val photo: String? = null, val baseline: String? = null, val reminder: Long? = null
)

@Entity(indices = [Index("machine")])
data class Scan(
    @PrimaryKey val id: String, val machine: String, val time: Long,
    val audio: String, val features: String, val fingerprint: String,
    val reference: String?, val distance: Double?, val finding: Finding,
    val version: String = VERSION, val healthy: Boolean = false,
    val examples: Int = 0, val minor: Double? = null, val significant: Double? = null
) {
    fun bands() = JSONArray(fingerprint).numbers()
    fun metrics() = JSONObject(features)
}

@Entity
data class Event(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val machine: String, val time: Long, val type: String, val detail: String)

fun JSONArray.numbers() = DoubleArray(length()) { getDouble(it) }

fun Measurement.json(): JSONObject = JSONObject(values).put("peaks", JSONArray(peaks))
fun Measurement.saveLab(file: File) {
    val stride = (mel.size / 100).coerceAtLeast(1)
    val data = JSONObject().put("wave", JSONArray(wave)).put("spectrum", JSONArray(spectrum))
    for ((key, array) in mapOf("mel" to mel, "cepstra" to cepstra)) {
        val rows = JSONArray()
        for (i in array.indices step stride) rows.put(JSONArray(array[i]))
        data.put(key, rows)
    }
    file.writeText(data.toString())
}

@Dao
interface Store {
    @Query("SELECT * FROM Machine ORDER BY name") fun machines(): Flow<List<Machine>>
    @Query("SELECT * FROM Scan ORDER BY time DESC") fun scans(): Flow<List<Scan>>
    @Query("SELECT * FROM Event ORDER BY time DESC") fun events(): Flow<List<Event>>
    @Query("SELECT * FROM Machine WHERE id=:id") suspend fun machine(id: String): Machine?
    @Query("SELECT * FROM Scan WHERE machine=:id ORDER BY time DESC") suspend fun history(id: String): List<Scan>
    @Upsert suspend fun save(machine: Machine)
    @Insert suspend fun save(scan: Scan)
    @Insert suspend fun save(event: Event)
    @Query("UPDATE Scan SET healthy=:healthy WHERE id=:id") suspend fun mark(id: String, healthy: Boolean)
    @Query("DELETE FROM Scan WHERE id=:id") suspend fun delete(id: String)
    @Query("UPDATE Machine SET baseline=NULL WHERE baseline=:id") suspend fun unset(id: String)
    @Transaction suspend fun remove(id: String) { unset(id); delete(id) }
    @Query("DELETE FROM Event") suspend fun clearEvents()
    @Query("DELETE FROM Scan") suspend fun clearScans()
    @Query("DELETE FROM Machine") suspend fun clearMachines()
    @Transaction suspend fun clear() { clearScans(); clearEvents(); clearMachines() }
}

@Database(entities = [Machine::class, Scan::class, Event::class], version = 1)
abstract class DatabaseFile : RoomDatabase() { abstract fun store(): Store }

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton fun store(@ApplicationContext context: Context): Store =
        Room.databaseBuilder(context, DatabaseFile::class.java, "doctor.db").build().store()
}
