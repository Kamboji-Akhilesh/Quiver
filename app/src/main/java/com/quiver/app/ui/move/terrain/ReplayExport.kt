package com.quiver.app.ui.move.terrain

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.quiver.app.move.Fix
import com.quiver.app.move.MovePrefs
import com.quiver.app.ui.move.FlatFrames
import com.quiver.app.ui.move.ReplayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The replay video, made ahead of time so Share and Download don't have to wait. It's rendered
 * into the cache as soon as an activity is opened (and again if the 2D/3D or speed choice
 * changes), on a scope that outlives the screen. One render at a time.
 */
object ReplayExport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var key: String? = null
    private var job: Deferred<File?>? = null

    /** 0..1 of the render in progress. */
    var progress by mutableStateOf(0f)
        private set

    /**
     * The video of [track] as the replay screen is set (2D or 3D, speed, place names in 2D).
     * Null if the map or elevation tiles can't be had, or encoding failed.
     */
    fun video(
        context: Context, track: List<Fix>, dark: Boolean, accent: Int,
        threeD: Boolean = MovePrefs(context).replay3d,
        speed: Float = MovePrefs(context).replaySpeed,
        labels: Boolean = MovePrefs(context).replayLabels,
    ): Deferred<File?> {
        val app = context.applicationContext
        val names = !threeD && labels
        val wanted = "${track.first().t}-${track.last().t}-${track.size}-$threeD-$speed-$names-$dark-$accent"
        val dir = File(app.cacheDir, "share")
        val file = File(dir, "Quiver-replay-${wanted.hashCode().toUInt()}.mp4")
        job?.let { if (key == wanted && (it.isActive || file.exists())) return it }
        val previous = job
        previous?.cancel()
        key = wanted
        progress = 0f
        return scope.async {
            previous?.join()
            if (file.exists()) return@async file
            val replay = ReplayState(track, emptyList())
            val frames: (Float, Bitmap) -> Unit = if (threeD) {
                val scene = TerrainScene.load(app, track) ?: return@async null
                val renderer by lazy { TerrainRenderer(scene, dark, accent, TerrainVideo.W, TerrainVideo.H, label = { f -> replay.label(replay.indexAt(f)) }) }
                val draw: (Float, Bitmap) -> Unit = { p, into -> renderer.render(p, into) }
                draw
            } else {
                val flat = FlatFrames.load(app, track, dark, accent, names, replay) ?: return@async null
                flat::draw
            }
            dir.mkdirs()
            // Keep only the last few videos.
            dir.listFiles { f -> f.name.startsWith("Quiver-replay-") }?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() }
            val part = File(dir, "${file.name}.part")
            val ok = TerrainVideo.render(part, replay.durationNs / 1e9f / speed, { t -> replay.distFracAt(t) }, { progress = it }, frames)
            if (ok && part.renameTo(file)) file else null
        }.also { job = it }
    }

    fun uri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)

    /** Copies the video to Movies/Quiver. */
    suspend fun save(context: Context, file: File, name: String): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Quiver")
            },
        ) ?: return@withContext false
        runCatching { resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }
            .onFailure { resolver.delete(uri, null, null) }
            .isSuccess
    }
}
