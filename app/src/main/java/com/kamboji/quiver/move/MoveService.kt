package com.kamboji.quiver.move

import com.kamboji.quiver.ui.locale.displayName

import com.kamboji.quiver.ui.locale.tr
import com.kamboji.quiver.ui.locale.trPlural
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.speech.tts.TextToSpeech
import android.location.Location
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.kamboji.quiver.R
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.data.RouteEntity
import com.kamboji.quiver.move.data.MoveEntity
import com.kamboji.quiver.move.data.PointEntity
import com.kamboji.quiver.ui.theme.AppKey
import com.kamboji.quiver.widgets.WidgetRefresher
import com.kamboji.quiver.widgets.openShellIntent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** What the Move screen shows while recording. Published by [MoveService]. */
object MoveRecorder {
    data class Live(
        val moveId: Long,
        val type: MoveType,
        val startedAt: Long,
        val paused: Boolean,
        val distanceM: Double,
        val movingMs: Long,
        val elevationGainM: Double,
        val steps: Int,
        val track: List<Fix>,
        /** Accuracy of the latest fix; null until the first one arrives. */
        val accuracyM: Float?,
        /** Smoothed current speed, for current pace. */
        val speedMps: Double?,
        /** Racing a saved route against the best attempt on it. */
        val ghost: GhostLive? = null,
        /** From a Bluetooth sensor; null when none is connected (or it went quiet). */
        val heartRate: Int? = null,
        /** The interval workout being followed. */
        val interval: Intervals.Status? = null,
    )

    /**
     * The race against [route]'s best attempt: [gapMs] ahead (negative: behind),
     * null with no earlier attempt or once past the end; the ghost is [at] on [path].
     */
    data class GhostLive(val route: String, val path: List<Pair<Double, Double>>, val gapMs: Long?, val at: Pair<Double, Double>?, val bestMs: Long? = null)

    private val _live = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = _live.asStateFlow()

    /** Id of the activity just finished, so the UI can open its summary once. */
    val finished = MutableStateFlow<Long?>(null)

    internal fun publish(live: Live?) {
        _live.value = live
    }

    /** Starts recording; with [routeId], racing that saved route's best attempt. */
    fun start(context: Context, type: MoveType, routeId: Long? = null, workout: Intervals.Plan? = null) = send(context, ACTION_START) {
        putExtra(EXTRA_TYPE, type.name)
        routeId?.let { putExtra(EXTRA_ROUTE, it) }
        workout?.let { putExtra(EXTRA_WORKOUT, it.encode()) }
    }
    fun pause(context: Context) = send(context, ACTION_PAUSE)
    fun resume(context: Context) = send(context, ACTION_RESUME)
    fun finish(context: Context) = send(context, ACTION_FINISH)
    fun discard(context: Context) = send(context, ACTION_DISCARD)

    private fun send(context: Context, action: String, extras: Intent.() -> Unit = {}) {
        val i = Intent(context, MoveService::class.java).setAction(action).apply(extras)
        if (action == ACTION_START) context.startForegroundService(i) else context.startService(i)
    }

    internal const val ACTION_START = "com.kamboji.quiver.move.START"
    internal const val ACTION_PAUSE = "com.kamboji.quiver.move.PAUSE"
    internal const val ACTION_RESUME = "com.kamboji.quiver.move.RESUME"
    internal const val ACTION_FINISH = "com.kamboji.quiver.move.FINISH"
    internal const val ACTION_DISCARD = "com.kamboji.quiver.move.DISCARD"
    internal const val EXTRA_TYPE = "type"
    internal const val EXTRA_ROUTE = "route"
    internal const val EXTRA_WORKOUT = "workout"
}

/**
 * Records one activity: fused location at 1 Hz (the engine Strava/Google Fit
 * use), as a location-type foreground service so it keeps going with the
 * screen off. Raw points are flushed to Room in small batches — if the OS
 * kills the process, [MoveRecovery] rebuilds the activity from them.
 */
class MoveService : Service(), SensorEventListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao by lazy { MoveDatabase.get(this).dao() }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private var move: MoveEntity? = null
    private var filter: TrackFilter? = null
    private val buffer = mutableListOf<PointEntity>()
    private var paused = false
    private var resumedNext = false
    private var stepBase: Float? = null
    private var steps = 0
    private var pressureAltM: Double? = null
    private var accuracyM: Float? = null
    /** Live distance shown so far; the provisional head can shrink when a step is confirmed, the display never does. */
    private var shownM = 0.0
    private var lastNotifyAt = 0L
    private var lastWidgetAt = 0L

    // Records for this type, loaded as the recording starts, and the PR nudges already given.
    private var prRecords: Map<Int, Long> = emptyMap()
    private var longestM: Double? = null
    private val prSaid = mutableSetOf<String>()

    // The route being raced, and its best attempt as a ghost (null when this is the first attempt).
    private var route: RouteEntity? = null
    private var ghost: Ghost.Profile? = null
    private var ghostDone = false
    private var raceMs = 0L

    // Interval workout, timed by active time (recording, not paused) so rests end while standing still.
    private var workout: Intervals.Session? = null
    private var countedDown = -1
    private var pausedTotalMs = 0L
    private var pausedAt = 0L

    // Bluetooth heart rate: the latest beat and when it came.
    private var heart: HeartRate? = null
    private var bpm: Int? = null
    private var bpmAt = 0L

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) = result.locations.forEach(::onLocation)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MoveRecorder.ACTION_START -> start(
                MoveType.valueOf(intent.getStringExtra(MoveRecorder.EXTRA_TYPE) ?: MoveType.Run.name),
                intent.getLongExtra(MoveRecorder.EXTRA_ROUTE, 0).takeIf { it > 0 },
                intent.getStringExtra(MoveRecorder.EXTRA_WORKOUT)?.let(Intervals::decode),
            )
            MoveRecorder.ACTION_PAUSE -> setPaused(true)
            MoveRecorder.ACTION_RESUME -> setPaused(false)
            MoveRecorder.ACTION_FINISH -> stop(keep = true)
            MoveRecorder.ACTION_DISCARD -> stop(keep = false)
        }
        // Not sticky: a restarted service would have lost its filter state; recovery handles it instead.
        return START_NOT_STICKY
    }

    private fun start(type: MoveType, routeId: Long?, plan: Intervals.Plan?) {
        if (move != null) return
        ensureChannel()
        prSaid.clear()
        workout = plan?.let { Intervals.Session(it) }
        countedDown = -1
        pausedTotalMs = 0
        bpm = null
        MovePrefs(this).heartRateAddress?.let { addr ->
            heart = HeartRate(this, addr) { b -> bpm = b; bpmAt = SystemClock.elapsedRealtime() }.also { it.connect() }
        }
        route = null
        ghost = null
        ghostDone = false
        raceMs = 0
        if (routeId != null) runBlocking(Dispatchers.IO) {
            val r = MoveDatabase.get(this@MoveService).routes().byId(routeId) ?: return@runBlocking
            route = r
            val best = Routes.attempts(r.points, r.distanceM, r.moveType, dao.allFinished()).firstOrNull() ?: return@runBlocking
            val f = MoveSummary.replay(best.moveType, dao.points(best.id))
            ghost = Ghost.profile(f.track, best.distanceM, best.movingMs)
        }
        scope.launch {
            val all = dao.allFinished()
            prRecords = BestEfforts.records(type, all).associate { (e, _) -> e.distanceM to e.ms }
            longestM = all.filter { it.moveType == type && !it.auto }.maxOfOrNull { it.distanceM }
        }
        startForeground(NOTIF_ID, notification(type, tr(R.string.movesvc_waiting_for_gps)), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        val now = System.currentTimeMillis()
        val entity = MoveEntity(type = type.name, startedAt = now)
        move = entity.copy(id = runBlocking(Dispatchers.IO) { dao.insert(entity) })
        filter = TrackFilter(type)
        shownM = 0.0
        MovePrefs(this).lastType = type

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L)
                .setMinUpdateIntervalMillis(1_000L)
                .build()
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
        }
        if (type.countsSteps && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED) {
            sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
        // A barometer measures climbs far better than GPS altitude; most phones that have one use it this way.
        sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        publish()
    }

    private fun onLocation(loc: Location) {
        val f = filter ?: return
        val m = move ?: return
        accuracyM = if (loc.hasAccuracy()) loc.accuracy else null
        val fix = Fix(
            t = loc.time,
            lat = loc.latitude,
            lon = loc.longitude,
            accM = accuracyM ?: Float.MAX_VALUE,
            altM = pressureAltM ?: loc.altitude.takeIf { loc.hasAltitude() },
            speedMps = loc.speed.takeIf { loc.hasSpeed() },
        )
        if (!paused) {
            if (resumedNext) f.breakSegment()
            f.add(fix)
            buffer += PointEntity(
                moveId = m.id, t = fix.t, lat = fix.lat, lon = fix.lon, accM = fix.accM,
                altM = fix.altM, speedMps = fix.speedMps, resumed = resumedNext, hr = freshBpm(),
            )
            resumedNext = false
            if (buffer.size >= FLUSH_EVERY) flush()
            announceSplits(f, m.moveType)
        }
        publish()
    }

    // Spoken km splits, like Strava's audio cues: the phone's own text-to-speech, nothing online.
    private var tts: TextToSpeech? = null
    private var spokenSplits = 0

    private fun announceSplits(f: TrackFilter, type: MoveType) {
        val splits = f.splitsMs
        if (splits.size <= spokenSplits || !MovePrefs(this).voiceSplits) return
        spokenSplits = splits.size
        val last = splits.last() / 1000
        val rate = if (type == MoveType.Ride) tr(R.string.move_voice_speed_x, "%.1f".format(java.util.Locale.ROOT, 3600.0 / last))
            else tr(R.string.move_voice_pace_x_y, last / 60, last % 60)
        val race = MoveRecorder.live.value?.ghost?.gapMs?.let { gap ->
            " " + tr(if (gap >= 0) R.string.move_voice_ghost_ahead_x else R.string.move_voice_ghost_behind_x, MoveFormat.spoken(kotlin.math.abs(gap)))
        } ?: ""
        val heartText = freshBpm()?.let { " " + tr(R.string.move_voice_hr_x, it) } ?: ""
        val text = tr(R.string.move_voice_split_x_y, splits.size, rate) + race + heartText
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "split${splits.size}")
            ?: run { tts = TextToSpeech(this) { ok -> if (ok == TextToSpeech.SUCCESS) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "split") } }
    }

    private fun speak(text: String, id: String) {
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, id)
            ?: run { tts = TextToSpeech(this) { ok -> if (ok == TextToSpeech.SUCCESS) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, id) } }
    }

    /** A record in reach: a heads-up notification, and said aloud when voice cues are on. */
    private fun nudge(type: MoveType, distanceM: Double, movingMs: Long) {
        PrWatch.check(distanceM, movingMs, prRecords, longestM, prSaid).forEach { a ->
            prSaid += a.key
            val kind = type.displayName.lowercase()
            val text = when (a) {
                is PrWatch.Alert.OnTrack -> tr(R.string.movepr_on_track_x_y, BestEfforts.label(a.distanceM), MoveFormat.duration(a.aheadMs))
                is PrWatch.Alert.InReach -> tr(R.string.movepr_in_reach_x_y, BestEfforts.label(a.distanceM), MoveFormat.duration(a.behindMs))
                is PrWatch.Alert.NearLongest -> tr(R.string.movepr_near_longest_x_y, "%.0f m".format(a.toGoM), kind)
                PrWatch.Alert.NewLongest -> tr(R.string.movepr_new_longest_x, kind)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(
                PR_NOTIF_ID,
                Notification.Builder(this, PR_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setGroup(PR_CHANNEL)
                    .setContentTitle(tr(R.string.movepr_title))
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setTimeoutAfter(60_000)
                    .setContentIntent(PendingIntent.getActivity(this, 0, openShellIntent(this, AppKey.Move), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                    .build(),
            )
            if (MovePrefs(this).voiceSplits) speak(text, a.key)
        }
    }

    /** Recording time so far, leaving out manual pauses. */
    private fun activeMs(): Long {
        val m = move ?: return 0
        val now = System.currentTimeMillis()
        return now - m.startedAt - pausedTotalMs - (if (paused) now - pausedAt else 0)
    }

    /** The heart rate, if the sensor spoke in the last few seconds. */
    private fun freshBpm(): Int? = bpm?.takeIf { SystemClock.elapsedRealtime() - bpmAt < 5_000 }

    /** Interval cues, spoken whatever the voice setting: the workout is run by ear. */
    private fun coach(live: MoveRecorder.Live) {
        val w = workout ?: return
        val cue = w.update(live.distanceM, activeMs())
        val text = when (cue) {
            is Intervals.Cue.Work -> {
                val what = w.plan.workM?.let { tr(R.string.workout_metres_x, it) } ?: MoveFormat.spoken(w.plan.workS!! * 1000L)
                tr(R.string.workout_cue_work_x_y_z, cue.rep, cue.reps, what)
            }
            is Intervals.Cue.Rest -> tr(R.string.workout_cue_rest_x_y_z, cue.rep, MoveFormat.spoken(cue.lap.ms), MoveFormat.spoken(cue.restS * 1000L))
            is Intervals.Cue.Done -> tr(R.string.workout_cue_done_x_y, cue.laps.size, MoveFormat.spoken(cue.laps.sumOf { it.ms } / cue.laps.size))
            null -> {
                // A heads-up just before each rest ends.
                val s = w.status(live.distanceM, activeMs())
                if (!s.working && !s.done && (s.leftMs ?: 0) in 1..5_000 && countedDown != s.rep) {
                    countedDown = s.rep
                    tr(R.string.workout_cue_soon)
                } else null
            }
        } ?: return
        speak(text, "workout")
        if (cue != null) publish(forceNotify = true)
    }

    /** Past the end of the raced route: say how it went against the best, once. */
    private fun raceDone(live: MoveRecorder.Live) {
        val r = route ?: return
        val g = ghost
        if (ghostDone || !Routes.finished(r.points, r.distanceM, live.distanceM, live.track.lastOrNull())) return
        ghostDone = true
        raceMs = live.movingMs
        val time = MoveFormat.duration(live.movingMs)
        val bestMs = g?.let { Ghost.msAt(it, r.distanceM) ?: it.ms.last() }
        val text = when {
            bestMs == null -> tr(R.string.moveroute_first_x_y, r.name, time)
            live.movingMs < bestMs -> tr(R.string.moveroute_best_x_y_z, r.name, time, MoveFormat.duration(bestMs - live.movingMs))
            else -> tr(R.string.moveroute_slower_x_y_z, r.name, time, MoveFormat.duration(live.movingMs - bestMs))
        }
        getSystemService(NotificationManager::class.java).notify(
            ROUTE_NOTIF_ID,
            Notification.Builder(this, PR_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setGroup(PR_CHANNEL)
                .setContentTitle(tr(R.string.moveroute_title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setTimeoutAfter(10 * 60_000)
                .setContentIntent(PendingIntent.getActivity(this, 0, openShellIntent(this, AppKey.Move), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .build(),
        )
        if (MovePrefs(this).voiceSplits) speak(text, "route")
    }

    private fun setPaused(value: Boolean) {
        if (move == null || paused == value) return
        paused = value
        val now = System.currentTimeMillis()
        if (value) pausedAt = now else pausedTotalMs += now - pausedAt
        if (!value) resumedNext = true
        publish(forceNotify = true)
    }

    private fun stop(keep: Boolean) {
        val m = move ?: run { stopSelf(); return }
        heart?.close()
        heart = null
        fused.removeLocationUpdates(callback)
        sensors.unregisterListener(this)
        val pending = buffer.toList()
        buffer.clear()
        val finishedSteps = steps
        val weight = MovePrefs(this).weightKg
        move = null
        filter = null
        runBlocking(Dispatchers.IO) {
            if (pending.isNotEmpty()) dao.insertPoints(pending)
            if (keep) {
                val w = workout
                dao.update(
                    MoveSummary.finish(m, dao.points(m.id), System.currentTimeMillis(), finishedSteps, weight)
                        .copy(workout = w?.plan?.encode().orEmpty(), laps = w?.let { Intervals.encodeLaps(it.laps) }.orEmpty(), routeMs = raceMs),
                )
            } else {
                dao.delete(m.id)
            }
        }
        if (keep) {
            MoveRecorder.finished.value = m.id
            HealthSync.enqueue(this, m.id)
        }
        MoveRecorder.publish(null)
        WidgetRefresher.moveChanged(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun flush() {
        val batch = buffer.toList()
        buffer.clear()
        scope.launch { dao.insertPoints(batch) }
    }

    private fun publish(forceNotify: Boolean = false) {
        val m = move ?: return
        val f = filter ?: return
        val live = MoveRecorder.Live(
            moveId = m.id,
            type = m.moveType,
            startedAt = m.startedAt,
            paused = paused,
            distanceM = if (paused) f.distanceM else maxOf(shownM, f.distanceM + f.headM).also { shownM = it },
            movingMs = f.movingMs,
            elevationGainM = f.elevationGainM,
            steps = steps,
            track = if (paused) f.track else f.track + listOfNotNull(f.head),
            accuracyM = accuracyM,
            speedMps = if (paused) null else f.currentSpeedMps,
            heartRate = freshBpm(),
            interval = workout?.status(maxOf(shownM, f.distanceM), activeMs()),
            ghost = route?.let { r ->
                val g = ghost
                MoveRecorder.GhostLive(
                    r.name, r.points,
                    g?.let { Ghost.gapMs(it, shownM, f.movingMs) },
                    g?.let { Ghost.positionAt(it, f.movingMs) },
                    g?.let { Ghost.msAt(it, r.distanceM) ?: it.ms.last() },
                )
            },
        )
        MoveRecorder.publish(live)
        if (!paused) raceDone(live)
        if (!paused) coach(live)
        if (!paused) nudge(m.moveType, live.distanceM, f.movingMs)
        val now = SystemClock.elapsedRealtime()
        // The home-screen widget follows along, gently: every 30 s, and at once on start/pause.
        if (forceNotify || now - lastWidgetAt > 30_000) { lastWidgetAt = now; WidgetRefresher.moveChanged(this) }
        if (forceNotify || now - lastNotifyAt > NOTIFY_EVERY_MS) {
            lastNotifyAt = now
            val text = if (paused) tr(R.string.movesvc_paused_x, MoveFormat.km(f.distanceM))
            else tr(
                R.string.movesvc_status_x_y_z, MoveFormat.km(live.distanceM), MoveFormat.duration(f.movingMs),
                MoveFormat.rate(m.moveType, live.distanceM, f.movingMs),
            ) + (live.ghost?.gapMs?.takeIf { live.distanceM >= GHOST_FROM_M }?.let { " · " + MoveFormat.gap(it) } ?: "") +
                (live.heartRate?.let { " · " + tr(R.string.move_bpm_x, it) } ?: "") +
                (live.interval?.let { " · " + MoveFormat.interval(it) } ?: "")
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(m.moveType, text))
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val total = event.values[0]
                val base = stepBase ?: total.also { stepBase = it }
                steps = (total - base).toInt()
            }
            Sensor.TYPE_PRESSURE -> {
                val alt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, event.values[0]).toDouble()
                // Light low-pass: raw pressure jitters by ~1 m.
                pressureAltM = pressureAltM?.let { it * 0.9 + alt * 0.1 } ?: alt
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        fused.removeLocationUpdates(callback)
        sensors.unregisterListener(this)
        tts?.shutdown()
        heart?.close()
        // Killed without Finish: keep what we have; MoveRecovery closes it next time.
        if (buffer.isNotEmpty()) runBlocking(Dispatchers.IO) { dao.insertPoints(buffer.toList()) }
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.movesvc_activity_recording), NotificationManager.IMPORTANCE_LOW),
        )
        // Separate, so a PR nudge can pop up while the recording notification stays quiet.
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(PR_CHANNEL, tr(R.string.movepr_channel), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun notification(type: MoveType, text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, openShellIntent(this, AppKey.Move), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(label: String, action: String, code: Int) = Notification.Action.Builder(
            null, label,
            PendingIntent.getService(this, code, Intent(this, MoveService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setGroup(CHANNEL) // never let Android bundle Quiver's notifications — see ExpenseCapture
            .setContentTitle(tr(R.string.movesvc_recording_x, type.displayName.lowercase()))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(if (paused) action(tr(R.string.movesvc_resume), MoveRecorder.ACTION_RESUME, 1) else action(tr(R.string.movesvc_pause), MoveRecorder.ACTION_PAUSE, 1))
            .addAction(action(tr(R.string.movesvc_finish), MoveRecorder.ACTION_FINISH, 2))
            .build()
    }

    private companion object {
        const val CHANNEL = "quiver_move"
        const val NOTIF_ID = 4_100_001
        const val FLUSH_EVERY = 15
        const val NOTIFY_EVERY_MS = 3_000L
        const val PR_CHANNEL = "quiver_move_pr"
        const val PR_NOTIF_ID = 4_100_002
        /** Its own slot, so a PR alert right after can't replace the route result. */
        const val ROUTE_NOTIF_ID = 4_100_003
        /** Ahead/behind only once underway: at the start it's always "0:00". */
        const val GHOST_FROM_M = 20.0
    }
}

/** Closes activities whose recording was killed by the OS, from their saved points. */
object MoveRecovery {
    /**
     * Best efforts for activities recorded before PRs existed, or before a distance
     * was added (2 km): any distance it's long enough for but has no effort for.
     * "-" marks "none long enough".
     */
    suspend fun backfillBests(context: Context) {
        val dao = MoveDatabase.get(context).dao()
        dao.allFinished().filter { m ->
            if (m.auto) return@filter false
            val have = BestEfforts.decode(m.bests).map { it.distanceM }
            m.bests.isEmpty() || BestEfforts.distances(m.moveType).any { it < m.distanceM - 1 && it !in have }
        }.forEach { m ->
            val f = MoveSummary.replay(m.moveType, dao.points(m.id))
            dao.update(m.copy(bests = BestEfforts.encode(BestEfforts.compute(f.track, BestEfforts.distances(m.moveType), f.distanceM))))
        }
    }

    suspend fun finishOrphans(context: Context) {
        if (MoveRecorder.live.value != null) return
        val dao = MoveDatabase.get(context).dao()
        val weight = MovePrefs(context).weightKg
        for (m in dao.unfinished()) {
            val points = dao.points(m.id)
            if (points.isEmpty()) dao.delete(m.id)
            else dao.update(MoveSummary.finish(m, points, points.last().t, steps = 0, weightKg = weight))
        }
    }
}

class MovePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("move", Context.MODE_PRIVATE)

    /** For calories. */
    var weightKg: Double
        get() = prefs.getFloat("weight_kg", 70f).toDouble()
        set(v) = prefs.edit().putFloat("weight_kg", v.toFloat()).apply()

    /** Speak each km's pace during a recording. */
    var voiceSplits: Boolean
        get() = prefs.getBoolean("voice_splits", true)
        set(v) = prefs.edit().putBoolean("voice_splits", v).apply()

    /** Street and place names on Move maps; off by default for a clean map. */
    var mapLabels: Boolean
        get() = prefs.getBoolean("map_labels", false)
        set(v) = prefs.edit().putBoolean("map_labels", v).apply()

    /** How Move shares an activity: "card", "sticker", "map" or "video" (the share sheet remembers the last pick). */
    var shareStyle: String
        get() = prefs.getString("share_style", "card") ?: "card"
        set(v) = prefs.edit().putString("share_style", v).apply()

    /** The paired Bluetooth heart-rate sensor (its address), connected while recording. */
    var heartRateAddress: String?
        get() = prefs.getString("hr_address", null)
        set(v) = prefs.edit().putString("hr_address", v).apply()
    var heartRateName: String?
        get() = prefs.getString("hr_name", null)
        set(v) = prefs.edit().putString("hr_name", v).apply()

    /** The interval workout last picked (Intervals.Plan.encode), or empty for a free run. */
    var workout: String
        get() = prefs.getString("workout", "") ?: ""
        set(v) = prefs.edit().putString("workout", v).apply()

    /** Put distance, time and pace on shared pictures. */
    var shareStats: Boolean
        get() = prefs.getBoolean("share_stats", true)
        set(v) = prefs.edit().putBoolean("share_stats", v).apply()

    /** Copy finished activities into Health Connect. */
    var healthSync: Boolean
        get() = prefs.getBoolean("health_sync", false)
        set(v) = prefs.edit().putBoolean("health_sync", v).apply()

    /** Weekly exploring goal: km of ground never covered before. */
    var exploreGoalKm: Int
        get() = prefs.getInt("explore_goal_km", 2)
        set(v) = prefs.edit().putInt("explore_goal_km", v).apply()

    var lastType: MoveType
        get() = runCatching { MoveType.valueOf(prefs.getString("last_type", null) ?: "") }.getOrDefault(MoveType.Run)
        set(v) = prefs.edit().putString("last_type", v.name).apply()
}

/** Display helpers shared by the notification and the screens. */
object MoveFormat {
    fun km(m: Double): String = tr(R.string.unit_km, "%.2f".format(java.util.Locale.ROOT, m / 1000))

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** "5:42 /km" */
    fun pace(secPerKm: Long?): String =
        secPerKm?.let { tr(R.string.unit_pace, "%d:%02d".format(it / 60, it % 60)) } ?: tr(R.string.unit_pace_none)

    fun speed(kmh: Double): String = tr(R.string.unit_kmh, "%.1f".format(java.util.Locale.ROOT, kmh))

    /** "Rep 3 of 8 · 220 m left" / "Rest · 0:45 left". */
    fun interval(s: Intervals.Status): String = when {
        s.done -> tr(R.string.workout_done)
        s.working -> tr(R.string.workout_rep_x_y_z, s.rep, s.reps, s.leftM?.let { "%.0f m".format(it.coerceAtLeast(0.0)) } ?: duration((s.leftMs ?: 0).coerceAtLeast(0) + 999))
        else -> tr(R.string.workout_rest_x, duration((s.leftMs ?: 0).coerceAtLeast(0) + 999))
    }

    /** "8 × 400 m · 90 s rest" */
    fun plan(p: Intervals.Plan): String = tr(
        R.string.workout_plan_x_y_z, p.reps,
        p.workM?.let { if (it % 1000 == 0) "${it / 1000} km" else "$it m" } ?: p.workS!!.let { if (it % 60 == 0) "${it / 60} min" else "$it s" },
        if (p.restS % 60 == 0 && p.restS > 0) "${p.restS / 60} min" else "${p.restS} s",
    )

    /** Against the ghost: "0:12 ahead" / "0:12 behind". */
    fun gap(ms: Long): String = tr(if (ms >= 0) R.string.move_ghost_ahead_x else R.string.move_ghost_behind_x, duration(kotlin.math.abs(ms)))

    /** For text-to-speech, which reads "0:12" badly: "12 seconds", "1 minute 5 seconds". */
    fun spoken(ms: Long): String {
        val s = ms / 1000
        return if (s < 60) trPlural(R.plurals.move_seconds, s.toInt())
        else trPlural(R.plurals.move_minutes, (s / 60).toInt()) + (if (s % 60 > 0) " " + trPlural(R.plurals.move_seconds, (s % 60).toInt()) else "")
    }

    /** Rides read in speed, everything else in pace — like Strava. */
    fun rate(type: MoveType, distanceM: Double, movingMs: Long): String =
        if (type == MoveType.Ride) speed(TrackMath.speedKmh(distanceM, movingMs))
        else pace(TrackMath.paceSecPerKm(distanceM, movingMs))
}
