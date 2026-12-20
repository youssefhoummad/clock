package com.yousser.clock.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.R
import com.yousser.clock.data.Store
import com.yousser.clock.util.Fmt
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import java.util.TimeZone

@Composable
fun WorldTab(onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var cities by remember { mutableStateOf(Store.cities(ctx)) }
    var now by remember { mutableStateOf(Date()) }
    var showAdd by remember { mutableStateOf(false) }
    var removeZone by remember { mutableStateOf<String?>(null) }
    val started = rememberStarted()
    // One update per second, on the second, and none while the app is in the background.
    LaunchedEffect(started) {
        if (started) {
            while (true) {
                now = Date()
                delay(1000L - System.currentTimeMillis() % 1000L)
            }
        }
    }
    val local = LocalTime.now()
    // The city cards show minutes only, so they get a value that changes once a minute.
    val minute = now.time / 60_000L

    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.tab_world), onMenu) {
            IconAction("plus", { showAdd = true }, stringResource(R.string.world_add_city))
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnalogClock(
                hour = local.hour,
                minute = local.minute,
                second = local.second,
                modifier = Modifier.size(280.dp)
            )
            Text(
                text = Fmt.clockSeconds(now),
                modifier = Modifier.padding(top = 12.dp),
                fontSize = 40.sp,
                color = Ink
            )
            Text(
                text = stringResource(R.string.world_local_time, Fmt.dayMonth(now)),
                fontSize = 15.sp,
                color = Muted
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(cities, key = { it }) { zone ->
                CityCard(
                    zone = zone,
                    minute = minute,
                    onLongPress = { removeZone = zone }
                )
            }
        }
    }

    if (showAdd) {
        AddCitySheet(
            existing = cities,
            onPick = { zone ->
                if (zone !in cities) {
                    val updated = cities + zone
                    Store.saveCities(ctx, updated)
                    cities = updated
                }
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }

    removeZone?.let { zone ->
        AlertDialog(
            onDismissRequest = { removeZone = null },
            title = { Text(stringResource(R.string.world_delete_city, Fmt.cityName(zone))) },
            confirmButton = {
                TextButton(onClick = {
                    val updated = cities - zone
                    Store.saveCities(ctx, updated)
                    cities = updated
                    removeZone = null
                }) { Text(stringResource(R.string.delete), color = Color(0xFFD9534F)) }
            },
            dismissButton = {
                TextButton(onClick = { removeZone = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CityCard(zone: String, minute: Long, onLongPress: () -> Unit) {
    val res = LocalContext.current.resources
    val now = Date(minute * 60_000L)
    val tz = remember(zone) { TimeZone.getTimeZone(zone) }
    val zoneId = remember(zone) { try { ZoneId.of(zone) } catch (e: Exception) { ZoneId.systemDefault() } }
    Card(
        Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = Fmt.cityName(zone), fontSize = 20.sp, color = Ink)
                Text(
                    text = stringResource(
                        R.string.city_date_offset,
                        Fmt.dayMonth(now, tz),
                        Fmt.offsetText(res, zoneId)
                    ),
                    fontSize = 14.sp,
                    color = Muted
                )
            }
            Text(
                text = Fmt.clock(now, tz),
                fontSize = 36.sp,
                fontWeight = FontWeight.Normal,
                color = Ink
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCitySheet(existing: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    // Zone names are looked up once when the sheet opens, not again on every key press.
    val allZones = remember {
        ZoneId.getAvailableZoneIds()
            .filter { it.contains('/') && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
            .sorted()
            .map { it to Fmt.cityName(it) }
    }
    val results = remember(query) {
        val q = query.trim()
        allZones
            .filter { (zone, name) -> q.isEmpty() || zone.contains(q, ignoreCase = true) || name.contains(q, ignoreCase = true) }
            .map { it.first }
            .take(200)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Page
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction("close", onDismiss)
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.world_add_city), fontSize = 20.sp, color = Ink)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            }
            Card(Modifier.padding(vertical = 8.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.world_search_city), color = Faint) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(results, key = { it }) { zone ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(zone) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(Fmt.cityName(zone), fontSize = 17.sp, color = Ink)
                            Text(zone, fontSize = 13.sp, color = Muted)
                        }
                        if (zone in existing) Glyph("check", Blue, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
