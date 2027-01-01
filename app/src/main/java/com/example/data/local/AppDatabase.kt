package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.domain.model.BuildJobStep
import com.example.domain.model.BuildRecord
import com.example.domain.model.BuildSource
import com.example.domain.model.BuildStatus
import com.example.domain.model.BuildVariant
import com.example.domain.model.LogLevel
import com.example.domain.model.LogLine
import com.example.domain.model.ReleaseAssetItem
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "build_records")
data class BuildRecordEntity(
    @PrimaryKey val id: String,
    val projectName: String,
    val repoFullName: String,
    val branch: String,
    val commitSha: String,
    val runNumber: Int,
    val githubRunId: Long?,
    val source: String,
    val variant: String,
    val status: String,
    val durationSeconds: Int,
    val createdAtLabel: String,
    val createdAtEpochMs: Long,
    val htmlUrl: String?,
    val releaseTag: String?,
    val errorSummary: String?,
    val serializedSteps: String,
    val serializedLogs: String
)

@Entity(tableName = "release_assets")
data class ReleaseAssetEntity(
    @PrimaryKey val id: String,
    val tag: String,
    val repoFullName: String,
    val apkFileName: String,
    val variant: String,
    val sizeBytes: Long,
    val sha256Checksum: String,
    val publishedAtLabel: String,
    val downloadUrl: String,
    val isVerifiedChecksum: Boolean,
    val notes: String
)

@Dao
interface BuildHistoryDao {
    @Query("SELECT * FROM build_records ORDER BY createdAtEpochMs DESC")
    fun observeBuilds(): Flow<List<BuildRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBuild(entity: BuildRecordEntity)

    @Query("DELETE FROM build_records WHERE id = :id")
    suspend fun deleteBuild(id: String)

    @Query("SELECT * FROM release_assets ORDER BY tag DESC")
    fun observeReleases(): Flow<List<ReleaseAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReleases(entities: List<ReleaseAssetEntity>)
}

@Database(
    entities = [BuildRecordEntity::class, ReleaseAssetEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun buildHistoryDao(): BuildHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "aibuild_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

fun BuildRecord.toEntity(): BuildRecordEntity = BuildRecordEntity(
    id = id,
    projectName = projectName,
    repoFullName = repoFullName,
    branch = branch,
    commitSha = commitSha,
    runNumber = runNumber,
    githubRunId = githubRunId,
    source = source.name,
    variant = variant.name,
    status = status.name,
    durationSeconds = durationSeconds,
    createdAtLabel = createdAtLabel,
    createdAtEpochMs = createdAtEpochMs,
    htmlUrl = htmlUrl,
    releaseTag = releaseTag,
    errorSummary = errorSummary,
    serializedSteps = steps.joinToString("\n") { "${it.number}|${it.name.replace("|", " ")}|${it.status.name}|${it.durationLabel}" },
    serializedLogs = logs.joinToString("\n") { "${it.timestamp}|${it.level.name}|${it.text.replace("\n", " ")}" }
)

fun BuildRecordEntity.toDomain(): BuildRecord = BuildRecord(
    id = id,
    projectName = projectName,
    repoFullName = repoFullName,
    branch = branch,
    commitSha = commitSha,
    runNumber = runNumber,
    githubRunId = githubRunId,
    source = runCatching { BuildSource.valueOf(source) }.getOrDefault(BuildSource.TEMPLATE),
    variant = runCatching { BuildVariant.valueOf(variant) }.getOrDefault(BuildVariant.DEBUG),
    status = runCatching { BuildStatus.valueOf(status) }.getOrDefault(BuildStatus.QUEUED),
    durationSeconds = durationSeconds,
    createdAtLabel = createdAtLabel,
    createdAtEpochMs = createdAtEpochMs,
    htmlUrl = htmlUrl,
    releaseTag = releaseTag,
    errorSummary = errorSummary,
    steps = if (serializedSteps.isBlank()) emptyList() else serializedSteps.lines().mapNotNull { line ->
        val p = line.split("|", limit = 4)
        if (p.size >= 3) BuildJobStep(
            number = p[0].toIntOrNull() ?: 0,
            name = p[1],
            status = runCatching { BuildStatus.valueOf(p[2]) }.getOrDefault(BuildStatus.QUEUED),
            durationLabel = p.getOrElse(3) { "" }
        ) else null
    },
    logs = if (serializedLogs.isBlank()) emptyList() else serializedLogs.lines().mapNotNull { line ->
        val p = line.split("|", limit = 3)
        if (p.size == 3) LogLine(
            timestamp = p[0],
            level = runCatching { LogLevel.valueOf(p[1]) }.getOrDefault(LogLevel.INFO),
            text = p[2]
        ) else null
    }
)

fun ReleaseAssetItem.toEntity(): ReleaseAssetEntity = ReleaseAssetEntity(
    id = id,
    tag = tag,
    repoFullName = repoFullName,
    apkFileName = apkFileName,
    variant = variant.name,
    sizeBytes = sizeBytes,
    sha256Checksum = sha256Checksum,
    publishedAtLabel = publishedAtLabel,
    downloadUrl = downloadUrl,
    isVerifiedChecksum = isVerifiedChecksum,
    notes = notes
)

fun ReleaseAssetEntity.toDomain(): ReleaseAssetItem = ReleaseAssetItem(
    id = id,
    tag = tag,
    repoFullName = repoFullName,
    apkFileName = apkFileName,
    variant = runCatching { BuildVariant.valueOf(variant) }.getOrDefault(BuildVariant.DEBUG),
    sizeBytes = sizeBytes,
    sha256Checksum = sha256Checksum,
    publishedAtLabel = publishedAtLabel,
    downloadUrl = downloadUrl,
    isVerifiedChecksum = isVerifiedChecksum,
    notes = notes
)
