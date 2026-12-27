package com.yousser.clock.ui

import android.app.Activity
import android.app.NotificationManager
import android.os.Build
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.R
import com.yousser.clock.data.Alarm
import com.yousser.clock.alarm.AlarmMath
import com.yousser.clock.alarm.RingLauncher
import com.yousser.clock.alarm.Scheduler
import com.yousser.clock.data.Store
import com.yousser.clock.util.Fmt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import java.time.ZonedDateTime

@Composable
fun AlarmTab(onMenu: () -> Unit, selected: Set<Int>, onSelectedChange: (Set<Int>) -> Unit, version: Int) {
    val ctx = LocalContext.current
    var alarms by remember(version) { mutableStateOf(Store.alarms(ctx)) }
    val selecting = selected.isNotEmpty()
    var sheetFor by remember { mutableStateOf<Alarm?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    val started = rememberStarted()
    // Ticks only while the screen is visible; a one-time alarm that rang while the app was away is
    // switched off in storage, so the list is read again each time the screen returns to the front.
    LaunchedEffect(started) {
        if (started) {
            while (true) {
                now = ZonedDateTime.now()
                delay(15_000)
            }
        }
    }
    val resumes = rememberResumeCount()
    LaunchedEffect(resumes) { alarms = Store.alarms(ctx) }
    val soonest = alarms.filter { it.enabled }.minOfOrNull { Scheduler.nextRing(ctx, it, now) }
    val res = ctx.resources
    val subtitle = if (soonest != null) {
        stringResource(
            R.string.alarm_next_in,
            Fmt.hoursMinutes(res, AlarmMath.wholeMinutesUntil(now, soonest))
        )
    } else {
        stringResource(R.string.alarm_none)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                SelectionHeader(
                    count = selected.size,
                    onClose = { onSelectedChange(emptySet()) },
                    onSelectAll = { onSelectedChange(alarms.map { it.id }.toSet()) }
                )
            } else {
                Header(stringResource(R.string.tab_alarm), onMenu) {}
            }
            NoticeCards()
            Text(
                text = subtitle,
                modifier = Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 28.dp),
                fontSize = 22.sp,
                textAlign = TextAlign.Center,
                color = Ink
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(alarms, key = { it.id }) { a ->
                    AlarmCard(
                        alarm = a,
                        selecting = selecting,
                        selected = a.id in selected,
                        onToggle = {
                            val updated = a.copy(enabled = !a.enabled)
                            Store.upsertAlarm(ctx, updated)
                            Scheduler.schedule(ctx, updated)
                            alarms = Store.alarms(ctx)
                        },
                        onClick = {
                            if (selecting) {
                                onSelectedChange(if (a.id in selected) selected - a.id else selected + a.id)
                            } else {
                                sheetFor = a
                                sheetOpen = true
                            }
                        },
                        onLongClick = { onSelectedChange(selected + a.id) }
                    )
                }
            }
        }
        // Read outside the semantics lambda: a resource read is a composable call.
        val addLabel = stringResource(R.string.alarm_add)
        if (!selecting) RoundButton(
            onClick = {
                sheetFor = null
                sheetOpen = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .semantics { contentDescription = addLabel }
        ) {
            Glyph("plus", Blue, Modifier.size(26.dp))
        }
        // Accessibility label used by the screenshot script.
    }

    if (sheetOpen) {
        AlarmSheet(
            editing = sheetFor,
            onDismiss = {
                sheetOpen = false
                alarms = Store.alarms(ctx)
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlarmCard(
    alarm: Alarm,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val timeColor = if (alarm.enabled) Ink else Faint
    val res = LocalContext.current.resources
    val sub = listOf(alarm.label, Fmt.repeatLabel(res, alarm.daysMask)).filter { it.isNotEmpty() }.joinToString(" · ")
    val ring = if (selected) Modifier.border(2.dp, Blue, RoundedCornerShape(18.dp)) else Modifier
    Card(Modifier.then(ring).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selecting) {
                Box(
                    Modifier.size(26.dp)
                        .background(if (selected) Blue else Color.Transparent, CircleShape)
                        .border(2.dp, if (selected) Blue else Faint, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) Glyph("check", Color.White, Modifier.size(16.dp))
                }
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${Fmt.two(alarm.hour)}:${Fmt.two(alarm.minute)}",
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Normal,
                    color = timeColor
                )
                Text(text = sub, fontSize = 15.sp, color = if (alarm.enabled) Muted else Faint)
            }
            if (!selecting) ClockSwitch(
                checked = alarm.enabled,
                onChange = { onToggle() },
                description = "${Fmt.two(alarm.hour)}:${Fmt.two(alarm.minute)}"
            )
        }
    }
}

/**
 * Android 14 and later can refuse the full-screen alarm: the ring then shows as an ordinary
 * notification and the screen stays off. The row appears only while that permission is missing,
 * so the alarm screen never surprises him by not appearing.
 */
@Composable
fun FullScreenNotice() {
    if (Build.VERSION.SDK_INT < 34) return
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val allowed = remember(tick) {
        ctx.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
    }
    // Hidden for good once the member dismisses it; the card in settings keeps the guidance.
    var hidden by remember(tick) { mutableStateOf(Store.fullScreenNoticeHidden(ctx)) }
    if (allowed || hidden) return
    val pkgUri = Uri.parse("package:" + ctx.packageName)
    Card(Modifier.padding(start = 16.dp, end = 16.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.full_screen_notice),
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                color = Ink
            )
            TextButton(onClick = {
                try {
                    ctx.startActivity(
                        Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", pkgUri)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    try {
                        ctx.startActivity(
                            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                    }
                }
            }) { Text(stringResource(R.string.full_screen_notice_action), color = Blue, fontSize = 15.sp) }
            IconAction("close", onClick = {
                Store.setFullScreenNoticeHidden(ctx, true)
                hidden = true
            }, description = stringResource(R.string.notice_dismiss))
        }
    }
}

/**
 * The notice rows, spaced exactly like the alarm cards in the list below them, so two notices never
 * read as one block. One notice (or none) adds no gap at all.
 */
@Composable
private fun NoticeCards() {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FullScreenNotice()
        OverlayNotice()
    }
}

/**
 * Shown while the app may not appear over other apps: without it the alarm stays a banner while the
 * member is using the phone, instead of taking the whole screen.
 */
@Composable
fun OverlayNotice() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    // Dismissing hides the row only until the member comes back to the app: while the permission is
    // still missing it returns, so the alarm never loses its screen without saying why.
    var hidden by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                tick++
                hidden = false
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val allowed = remember(tick) { RingLauncher.canOpenOverApps(ctx) }
    if (allowed || hidden) return
    val pkgUri = Uri.parse("package:" + ctx.packageName)
    Card(Modifier.padding(start = 16.dp, end = 16.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.overlay_notice),
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                color = Ink
            )
            TextButton(onClick = {
                try {
                    ctx.startActivity(
                        Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    try {
                        ctx.startActivity(
                            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                    }
                }
            }) { Text(stringResource(R.string.overlay_notice_action), color = Blue, fontSize = 15.sp) }
            IconAction("close", onClick = { hidden = true }, description = stringResource(R.string.notice_dismiss))
        }
    }
}

@Composable
private fun SelectionHeader(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconAction("close", onClose, stringResource(R.string.selection_cancel))
        Text(
            text = stringResource(R.string.selection_count, count),
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            fontSize = 22.sp,
            color = Ink
        )
        TextButton(onClick = onSelectAll) { Text(stringResource(R.string.selection_all), color = Blue, fontSize = 16.sp) }
    }
}

/** Bottom bar shown in place of the navigation bar while alarms are selected. */
@Composable
fun DeleteBar(onDelete: () -> Unit) {
    // Read outside the semantics lambda: a resource read is a composable call.
    val deleteLabel = stringResource(R.string.delete)
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
        Box(
            Modifier.fillMaxWidth().background(Page).navigationBarsPadding().padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.clickable(onClick = onDelete).padding(horizontal = 24.dp, vertical = 4.dp)
                    .semantics { contentDescription = deleteLabel },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Glyph("trash", Color(0xFFD9534F), Modifier.size(26.dp))
                Text(
                    deleteLabel,
                    fontSize = 13.sp,
                    color = Color(0xFFD9534F),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmSheet(editing: Alarm?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val start = remember { java.time.LocalTime.now() }
    var hour by remember { mutableIntStateOf(editing?.hour ?: start.hour) }
    var minute by remember { mutableIntStateOf(editing?.minute ?: start.minute) }
    var days by remember { mutableIntStateOf(editing?.daysMask ?: 0) }
    var ringtone by remember { mutableStateOf(editing?.ringtone ?: "") }
    var vibrate by remember { mutableStateOf(editing?.vibrate ?: true) }
    var deleteAfter by remember { mutableStateOf(editing?.deleteAfterRing ?: false) }
    var label by remember { mutableStateOf(editing?.label ?: "") }
    var repeatDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }

    val ringLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ringtone = uri?.toString() ?: ""
        }
    }

    val ringName = remember(ringtone) {
        if (ringtone.isEmpty()) {
            ctx.getString(R.string.ringtone_default)
        } else {
            try {
                RingtoneManager.getRingtone(ctx, Uri.parse(ringtone))?.getTitle(ctx)
                    ?: ctx.getString(R.string.ringtone_custom)
            } catch (e: Exception) {
                ctx.getString(R.string.ringtone_custom)
            }
        }
    }

    val nextText = remember(hour, minute, days) {
        val next = AlarmMath.nextTrigger(hour, minute, days, ZonedDateTime.now())
        ctx.getString(
            R.string.alarm_next_in,
            Fmt.hoursMinutes(ctx.resources, AlarmMath.wholeMinutesUntil(ZonedDateTime.now(), next))
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Page
    ) {
        Column(
            Modifier.fillMaxWidth().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // RTL row: close sits on the right, save (check) on the left.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction("close", onDismiss)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(
                            if (editing == null) R.string.alarm_add else R.string.alarm_edit
                        ),
                        fontSize = 22.sp, color = Ink
                    )
                    Text(nextText, fontSize = 14.sp, color = Muted)
                }
                IconAction("check", onClick = {
                    val alarm = Alarm(
                        id = editing?.id ?: Store.newAlarmId(ctx),
                        hour = hour,
                        minute = minute,
                        // Editing keeps the alarm's on/off state; only a new alarm starts on.
                        enabled = editing?.enabled ?: true,
                        daysMask = days,
                        ringtone = ringtone.ifEmpty { null },
                        vibrate = vibrate,
                        deleteAfterRing = deleteAfter,
                        label = label.trim()
                    )
                    Store.upsertAlarm(ctx, alarm)
                    Scheduler.schedule(ctx, alarm)
                    onDismiss()
                })
            }

            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Top
            ) {
                // RTL row: minutes first (right), hours second (left), as in the design.
                Column(Modifier.width(110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.wheel_minutes_short), fontSize = 14.sp, color = Muted)
                    WheelPicker(
                        items = (0..59).map { Fmt.two(it) },
                        selected = minute,
                        onSelected = { minute = it },
                        modifier = Modifier.width(110.dp)
                    )
                }
                Spacer(Modifier.width(24.dp))
                Column(Modifier.width(110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.wheel_hours_short), fontSize = 14.sp, color = Muted)
                    WheelPicker(
                        items = (0..23).map { Fmt.two(it) },
                        selected = hour,
                        onSelected = { hour = it },
                        modifier = Modifier.width(110.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Card(Modifier.padding(horizontal = 16.dp)) {
                Column {
                    SheetRow(stringResource(R.string.alarm_ringtone), ringName) {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, ctx.getString(R.string.alarm_ringtone))
                        if (ringtone.isNotEmpty()) {
                            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(ringtone))
                        }
                        ringLauncher.launch(intent)
                    }
                    SheetRow(stringResource(R.string.repeat), Fmt.repeatLabel(ctx.resources, days)) { repeatDialog = true }
                    SwitchRow(stringResource(R.string.alarm_vibrate), vibrate) { vibrate = it }
                    SwitchRow(stringResource(R.string.alarm_delete_after), deleteAfter) { deleteAfter = it }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.alarm_label), fontSize = 17.sp, color = Ink)
                    Spacer(Modifier.width(12.dp))
                    TextField(
                        value = label,
                        onValueChange = { label = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.alarm_label_hint), color = Faint) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, textAlign = TextAlign.Start),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                }
            }
            if (editing != null) {
                TextButton(onClick = { deleteDialog = true }) {
                    Text(stringResource(R.string.alarm_delete), color = Color(0xFFD9534F), fontSize = 16.sp)
                }
            }
        }
    }

    if (repeatDialog) {
        RepeatDialog(
            current = days,
            onPick = { days = it; repeatDialog = false },
            onDismiss = { repeatDialog = false }
        )
    }
    if (deleteDialog && editing != null) {
        AlertDialog(
            onDismissRequest = { deleteDialog = false },
            title = { Text(stringResource(R.string.alarm_delete_question)) },
            confirmButton = {
                TextButton(onClick = {
                    Scheduler.cancel(ctx, editing.id)
                    Store.deleteAlarm(ctx, editing.id)
                    deleteDialog = false
                    onDismiss()
                }) { Text(stringResource(R.string.delete), color = Color(0xFFD9534F)) }
            },
            dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun SheetRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 17.sp, color = Ink)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 15.sp, color = Muted, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Glyph("chevron", Muted, Modifier.size(14.dp))
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 17.sp, color = Ink)
        Spacer(Modifier.weight(1f))
        ClockSwitch(checked = checked, onChange = onChange, description = title)
    }
}

@Composable
private fun RepeatDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var mask by remember { mutableIntStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(mask) }) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.repeat)) },
        text = {
            Column {
                val res = LocalContext.current.resources
                listOf(
                    res.getString(R.string.repeat_once) to 0,
                    res.getString(R.string.repeat_daily) to AlarmMath.ALL_DAYS,
                    res.getString(R.string.repeat_weekdays) to AlarmMath.WEEKDAYS
                ).forEach { (name, v) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { mask = v }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(name, modifier = Modifier.weight(1f), fontSize = 16.sp)
                        if (mask == v) Glyph("check", Blue, Modifier.size(18.dp))
                    }
                }
                Text(
                    stringResource(R.string.repeat_custom_hint),
                    fontSize = 13.sp,
                    color = Muted,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                val days = listOf(
                    java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.MONDAY,
                    java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.THURSDAY,
                    java.time.DayOfWeek.FRIDAY
                )
                days.forEach { d ->
                    val bit = AlarmMath.dayBit(d)
                    Row(
                        Modifier.fillMaxWidth().clickable { mask = mask xor bit }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(Fmt.dayName(res, d), modifier = Modifier.weight(1f), fontSize = 16.sp)
                        if ((mask and bit) != 0) Glyph("check", Blue, Modifier.size(18.dp))
                    }
                }
            }
        }
    )
}
