package com.quiver.app.ui.move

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quiver.app.R
import com.quiver.app.move.MoveFormat
import com.quiver.app.move.MovePrefs
import com.quiver.app.move.StreetData
import com.quiver.app.move.Streets
import com.quiver.app.ui.components.Pill
import com.quiver.app.ui.components.QvTopBar
import com.quiver.app.ui.components.glass
import com.quiver.app.ui.locale.tr
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.Mono
import com.quiver.app.ui.theme.Quiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Explored(val area: StreetData.Area, val name: String, val coverage: Streets.Coverage)

/** How much of the streets you've walked, one neighbourhood or village at a time. */
@Composable
fun ExploreScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { MovePrefs(context) }
    var on by remember { mutableStateOf(prefs.explore) }
    var areas by remember { mutableStateOf<List<Explored>>(emptyList()) }
    var picked by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<Int?>(R.string.explore_loading) }

    LaunchedEffect(on) {
        if (!on) return@LaunchedEffect
        val (visited, points) = StreetData.visited(context)
        // The areas you've been in most, a handful of them.
        val squares = points.groupingBy { StreetData.Area.of(it.lat, it.lon) }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }
        if (squares.isEmpty()) {
            message = R.string.explore_empty
            return@LaunchedEffect
        }
        squares.forEach { area ->
            val ways = StreetData.ways(context, area) ?: return@forEach
            val coverage = withContext(Dispatchers.Default) { Streets.coverage(ways, visited, area::contains) }
            if (coverage.totalM > 0) areas = areas + Explored(area, StreetData.name(context, area) ?: tr(R.string.explore_unnamed), coverage)
        }
        message = if (areas.isEmpty()) R.string.explore_offline else null
    }

    Column(Modifier.fillMaxSize()) {
        QvTopBar(tr(R.string.explore_title), ac, onBack = onBack)
        val shown = areas.getOrNull(picked)
        when {
            !on -> Column(Modifier.padding(20.dp).fillMaxWidth().glass(colors).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr(R.string.explore_intro), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.text, lineHeight = 21.sp)
                Text(tr(R.string.explore_privacy), fontSize = 12.5.sp, color = colors.dim, lineHeight = 18.sp)
                Pill(tr(R.string.explore_turn_on), true, ac, { prefs.explore = true; on = true })
            }
            shown == null -> Text(tr(message ?: R.string.explore_loading), Modifier.padding(24.dp), fontSize = 14.sp, color = colors.dim)
            else -> {
                if (areas.size > 1) Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    areas.forEachIndexed { i, a -> Pill(a.name, i == picked, ac, { picked = i }) }
                }
                Spacer(Modifier.height(12.dp))
                StreetMap(
                    shown.coverage.pieces, shown.area, ac.a, colors.dark,
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp).clip(RoundedCornerShape(24.dp)),
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp).glass(colors).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("%.1f%%".format(shown.coverage.percent), fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
                        Text(tr(R.string.explore_of_streets), fontSize = 12.sp, color = colors.dim)
                        Text(tr(R.string.explore_x_of_y, MoveFormat.km(shown.coverage.walkedM), MoveFormat.km(shown.coverage.totalM)), fontSize = 12.sp, fontFamily = Mono, color = colors.dim)
                    }
                    val accent = ac.a.toArgb()
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(ac.a).clickable {
                            scope.launch(Dispatchers.Default) {
                                ShareImage.share(context, ShareImage.explored(context, shown.coverage, shown.name, accent), "quiver-explored")
                            }
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) { Text(tr(R.string.explore_share), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ac.on) }
                }
            }
        }
    }
}
