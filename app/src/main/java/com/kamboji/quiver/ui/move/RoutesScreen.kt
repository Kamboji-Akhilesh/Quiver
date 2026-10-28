package com.kamboji.quiver.ui.move

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kamboji.quiver.R
import com.kamboji.quiver.move.MoveFormat
import com.kamboji.quiver.move.Routes
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.data.MoveEntity
import com.kamboji.quiver.move.data.RouteEntity
import com.kamboji.quiver.ui.components.QvIconButton
import com.kamboji.quiver.ui.components.QvTopBar
import com.kamboji.quiver.ui.components.SectionLabel
import com.kamboji.quiver.ui.components.glass
import com.kamboji.quiver.ui.locale.displayName
import com.kamboji.quiver.ui.locale.tr
import com.kamboji.quiver.ui.theme.Accents
import com.kamboji.quiver.ui.theme.Mono
import com.kamboji.quiver.ui.theme.Quiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Saved routes: each with its attempts, fastest first, and a button to race
 * the best one (a ghost to chase while recording).
 */
@Composable
fun RoutesScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, onRace: (RouteEntity) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val db = remember { MoveDatabase.get(context) }
    val routes by remember { db.routes().all() }.collectAsState(emptyList())
    val moves by remember { db.dao().finished() }.collectAsState(emptyList())
    var openId by remember { mutableStateOf<Long?>(null) }

    routes.firstOrNull { it.id == openId }?.let { r ->
        BackHandler { openId = null }
        RouteDetail(r, Routes.attempts(r.points, r.distanceM, r.moveType, moves), { openId = null }, onOpen, onRace)
        return
    }
    Column(Modifier.fillMaxSize()) {
        QvTopBar(tr(R.string.routes_title), ac, onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (routes.isEmpty()) Text(
                tr(R.string.routes_empty), fontSize = 13.sp, color = colors.dim, lineHeight = 18.sp,
                modifier = Modifier.fillMaxWidth().glass(colors).padding(16.dp),
            )
            routes.forEach { r ->
                val attempts = remember(r, moves) { Routes.attempts(r.points, r.distanceM, r.moveType, moves) }
                Row(
                    Modifier.fillMaxWidth().glass(colors).clickable { openId = r.id }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RouteThumb(
                        r.points, ac.txt(colors.dark),
                        Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(if (colors.flat) colors.surf2 else ac.a.copy(alpha = 0.10f)),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text("${r.moveType.displayName} · ${MoveFormat.km(r.distanceM)}", fontSize = 12.sp, color = colors.dim)
                        Text(
                            attempts.firstOrNull()?.let { tr(R.string.routes_best_x_of_y, MoveFormat.duration(Routes.timeOn(r.distanceM, it)), attempts.size) } ?: tr(R.string.routes_no_attempts),
                            fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = Mono, color = colors.text,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteDetail(r: RouteEntity, attempts: List<MoveEntity>, onBack: () -> Unit, onOpen: (Long) -> Unit, onRace: (RouteEntity) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        QvTopBar(
            r.name, ac, onBack = onBack, subtitle = "${r.moveType.displayName} · ${MoveFormat.km(r.distanceM)}",
            trailing = { QvIconButton(Icons.Outlined.Delete, { confirmDelete = true }, contentDescription = tr(R.string.routes_delete)) },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 150.dp)) {
            MoveMap(
                emptyList(), follow = false, accent = ac.a, dark = colors.dark, guide = r.points,
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(ac.a, ac.b))).clickable { onRace(r) },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = ac.on)
                    Text(
                        attempts.firstOrNull()?.let { tr(R.string.routes_race_x, MoveFormat.duration(Routes.timeOn(r.distanceM, it))) } ?: tr(R.string.routes_start_x, r.moveType.displayName.lowercase()),
                        color = ac.on, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                tr(R.string.routes_race_how), fontSize = 12.sp, color = colors.faint, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            SectionLabel(tr(R.string.routes_attempts_x, attempts.size))
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 4.dp)) {
                attempts.forEachIndexed { i, m ->
                    Row(Modifier.fillMaxWidth().height(48.dp).clickable { onOpen(m.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", Modifier.width(28.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (i == 0) ac.txt(colors.dark) else colors.dim)
                        Text(formatDate(m.startedAt), Modifier.weight(1f), fontSize = 13.sp, color = colors.text)
                        Text(MoveFormat.duration(Routes.timeOn(r.distanceM, m)), fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Mono, color = colors.text)
                    }
                    if (i < attempts.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                }
                if (attempts.isEmpty()) Text(tr(R.string.routes_no_attempts), fontSize = 13.sp, color = colors.dim, modifier = Modifier.padding(vertical = 12.dp))
            }
        }
    }
    if (confirmDelete) ConfirmDialog(
        tr(R.string.routes_delete_x, r.name), tr(R.string.routes_delete_body), tr(R.string.routes_delete),
        onDismiss = { confirmDelete = false },
    ) {
        confirmDelete = false
        scope.launch(Dispatchers.IO) { MoveDatabase.get(context).routes().delete(r.id) }
        onBack()
    }
}
