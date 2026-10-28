package com.kamboji.quiver.move

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.data.MoveEntity
import com.kamboji.quiver.move.data.PointEntity
import java.time.Instant
import java.time.ZoneId

/**
 * Copies finished activities into Health Connect (Android's on-phone health
 * store), so Google Fit, Samsung Health and others see them: the session with
 * its route, distance, calories, steps, climb and heart rate. Each record
 * carries a stable id, so writing an activity again updates it rather than
 * adding a copy. Opt-in from Settings; nothing leaves the phone.
 */
object HealthSync {

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(ElevationGainedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
    )

    fun available(context: Context): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun granted(context: Context): Boolean =
        available(context) && HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(permissions)

    /** Syncs one activity (or, with no id, every activity) in the background. */
    fun enqueue(context: Context, moveId: Long? = null) {
        if (!MovePrefs(context).healthSync) return
        val req = OneTimeWorkRequestBuilder<HealthSyncWorker>().setInputData(workDataOf("id" to (moveId ?: 0L))).build()
        WorkManager.getInstance(context).enqueueUniqueWork("health_sync_${moveId ?: "all"}", ExistingWorkPolicy.REPLACE, req)
    }

    internal suspend fun write(context: Context, moveId: Long?) {
        if (!granted(context)) return
        val dao = MoveDatabase.get(context).dao()
        val moves = if (moveId != null) listOfNotNull(dao.byId(moveId)) else dao.allFinished()
        val client = HealthConnectClient.getOrCreate(context)
        moves.filter { it.endedAt != null && it.endedAt > it.startedAt }.forEach { m ->
            client.insertRecords(records(m, if (m.auto) emptyList() else dao.points(m.id)))
        }
    }

    private fun records(m: MoveEntity, points: List<PointEntity>): List<Record> {
        val start = Instant.ofEpochMilli(m.startedAt)
        val end = Instant.ofEpochMilli(m.endedAt!!)
        val zone = ZoneId.systemDefault().rules.getOffset(start)
        fun meta(kind: String) = Metadata.activelyRecorded(Device(type = Device.TYPE_PHONE), clientRecordId = "quiver-move-${m.startedAt}-$kind")
        val inside = points.filter { it.t >= m.startedAt && it.t < m.endedAt && it.accM <= TrackTuning.MAX_ACCURACY_M }
        val route = inside.takeIf { it.size > 1 }?.let { pts ->
            ExerciseRoute(
                pts.map { p ->
                    ExerciseRoute.Location(
                        time = Instant.ofEpochMilli(p.t), latitude = p.lat, longitude = p.lon,
                        horizontalAccuracy = Length.meters(p.accM.toDouble()), altitude = p.altM?.let { Length.meters(it) },
                    )
                },
            )
        }
        val type = when (m.moveType) {
            MoveType.Run -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
            MoveType.Walk -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
            MoveType.Ride -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
            MoveType.Hike -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
        }
        return buildList {
            add(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                    exerciseType = type, title = MoveSummary.title(m.moveType, m.startedAt), metadata = meta("session"),
                    exerciseRoute = route,
                ),
            )
            if (m.distanceM > 0) add(DistanceRecord(start, zone, end, zone, Length.meters(m.distanceM), meta("distance")))
            if (m.calories > 0) add(ActiveCaloriesBurnedRecord(start, zone, end, zone, Energy.kilocalories(m.calories.toDouble()), meta("calories")))
            if (m.steps > 0) add(StepsRecord(start, zone, end, zone, m.steps.toLong(), meta("steps")))
            if (m.elevationGainM >= 1) add(ElevationGainedRecord(start, zone, end, zone, Length.meters(m.elevationGainM), meta("climb")))
            val beats = inside.filter { it.hr != null }.map { HeartRateRecord.Sample(Instant.ofEpochMilli(it.t), it.hr!!.toLong()) }
            if (beats.isNotEmpty()) add(HeartRateRecord(start, zone, end, zone, beats, meta("heart")))
        }
    }
}

class HealthSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong("id", 0L).takeIf { it > 0 }
        return runCatching { HealthSync.write(applicationContext, id) }.fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.failure() })
    }
}
