package com.yousser.clock.ui

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.R
import com.yousser.clock.alarm.AlarmMath
import com.yousser.clock.alarm.Scheduler
import com.yousser.clock.data.Store
import com.yousser.clock.util.Fmt

/** Settings opened from the three-dot button. Every row writes to Store straight away. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onHelp: () -> Unit, onExtra: () -> Unit) {
    val ctx = LocalContext.current
    var wheelSound by rememberSaveable { mutableStateOf(Store.wheelSoundOn(ctx)) }
    var silence by rememberSaveable { mutableStateOf(Store.silenceMinutes(ctx)) }
    var alarmTone by rememberSaveable { mutableStateOf(Store.alarmRingtone(ctx)) }
    var timerTone by rememberSaveable { mutableStateOf(Store.timerRingtone(ctx)) }
    var volume by remember { mutableFloatStateOf(Store.ringVolumePercent(ctx).toFloat()) }
    val res = ctx.resources

    val alarmPicker = ringtonePicker(ctx, RingtoneManager.TYPE_ALARM, alarmTone) {
        alarmTone = it
        Store.setAlarmRingtone(ctx, it)
    }
    val timerPicker = ringtonePicker(ctx, RingtoneManager.TYPE_ALARM, timerTone) {
        timerTone = it
        Store.setTimerRingtone(ctx, it)
    }

    Column(
        Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        PageHeader(stringResource(R.string.settings), onBack)

        SectionLabel(stringResource(R.string.settings_clock_section))
        SettingLink(stringResource(R.string.settings_system_time), null) {
            // Some devices (TV, kiosk) have no date settings screen.
            try {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_DATE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
            }
        }
        ThinDivider()

        SectionLabel(stringResource(R.string.settings_general_section))
        SettingLink(stringResource(R.string.settings_alarm_tone), ringtoneTitle(ctx, alarmTone)) { alarmPicker() }
        SettingLink(stringResource(R.string.settings_timer_tone), ringtoneTitle(ctx, timerTone)) { timerPicker() }

        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.settings_ring_volume),
            fontSize = 17.sp,
            color = Ink,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start
        )
        Slider(
            value = volume,
            onValueChange = { volume = it },
            onValueChangeFinished = { Store.setRingVolumePercent(ctx, volume.toInt()) },
            valueRange = 10f..100f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Blue,
                inactiveTrackColor = TrackOff
            )
        )

        Spacer(Modifier.height(10.dp))
        SettingDropdown(
            title = stringResource(R.string.settings_silence),
            subtitle = stringResource(R.string.settings_silence_body),
            options = Store.SILENCE_CHOICES,
            label = { res.getString(R.string.minutes_option, it, Fmt.minutesWord(res, it.toLong())) },
            selected = silence,
            onPick = { silence = it; Store.setSilenceMinutes(ctx, it) }
        )
        ThinDivider()

        SettingSwitch(
            stringResource(R.string.settings_wheel_sound),
            stringResource(R.string.settings_wheel_sound_body),
            wheelSound
        ) {
            wheelSound = it
            Store.setWheelSoundOn(ctx, it)
        }
        ThinDivider()

        SettingLink(stringResource(R.string.settings_battery_alerts), null, onHelp)
        SettingLink(stringResource(R.string.settings_extra), null, onExtra)
    }
}

/** Extra alarm settings: snooze, volume keys, pre-ring, vibration and lock screen. */
@Composable
fun ExtraSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var vibrate by rememberSaveable { mutableStateOf(Store.vibrateOn(ctx)) }
    var rising by rememberSaveable { mutableStateOf(Store.risingVolumeOn(ctx)) }
    var snooze by rememberSaveable { mutableStateOf(Store.snoozeMinutes(ctx)) }
    var limit by rememberSaveable { mutableStateOf(Store.snoozeLimit(ctx)) }
    var keys by rememberSaveable { mutableStateOf(Store.volumeKeyAction(ctx)) }
    var preRing by rememberSaveable { mutableStateOf(Store.preRingOn(ctx)) }
    var lock by rememberSaveable { mutableStateOf(Store.lockScreenOn(ctx)) }
    val res = ctx.resources

    Column(
        Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        PageHeader(stringResource(R.string.settings_extra), onBack)

        SettingSwitch(stringResource(R.string.settings_vibrate), null, vibrate) {
            vibrate = it
            Store.setVibrateOn(ctx, it)
        }
        ThinDivider()
        SettingSwitch(
            stringResource(R.string.settings_rising_volume),
            stringResource(R.string.settings_rising_volume_body),
            rising
        ) {
            rising = it
            Store.setRisingVolumeOn(ctx, it)
        }
        ThinDivider()
        SettingDropdown(
            title = stringResource(R.string.settings_snooze),
            subtitle = null,
            options = Store.SNOOZE_CHOICES,
            label = { res.getString(R.string.minutes_option, it, Fmt.minutesWord(res, it.toLong())) },
            selected = snooze,
            onPick = { snooze = it; Store.setSnoozeMinutes(ctx, it) }
        )
        ThinDivider()
        SettingDropdown(
            title = stringResource(R.string.settings_snooze_count),
            subtitle = stringResource(R.string.settings_snooze_count_body),
            options = Store.SNOOZE_LIMIT_CHOICES,
            label = { res.getString(R.string.settings_snooze_count_label, it) },
            selected = limit,
            onPick = { limit = it; Store.setSnoozeLimit(ctx, it) }
        )
        ThinDivider()
        SettingDropdown(
            title = stringResource(R.string.settings_volume_keys),
            subtitle = stringResource(R.string.settings_volume_keys_body),
            options = listOf(Store.VOLUME_SNOOZE, Store.VOLUME_STOP, Store.VOLUME_MUTE, Store.VOLUME_NONE),
            label = { volumeKeyLabel(res, it) },
            selected = keys,
            onPick = { keys = it; Store.setVolumeKeyAction(ctx, it) }
        )
        ThinDivider()
        SettingSwitch(
            stringResource(R.string.settings_pre_ring),
            stringResource(R.string.settings_pre_ring_body),
            preRing
        ) {
            preRing = it
            Store.setPreRingOn(ctx, it)
            Scheduler.rescheduleAll(ctx)
        }
        ThinDivider()
        SettingSwitch(
            stringResource(R.string.settings_lock_screen),
            stringResource(R.string.settings_lock_screen_body),
            lock
        ) {
            lock = it
            Store.setLockScreenOn(ctx, it)
        }
    }
}

private fun volumeKeyLabel(res: android.content.res.Resources, action: String): String = when (action) {
    Store.VOLUME_SNOOZE -> res.getString(R.string.volume_key_snooze)
    Store.VOLUME_STOP -> res.getString(R.string.volume_key_stop)
    Store.VOLUME_MUTE -> res.getString(R.string.volume_key_mute)
    else -> res.getString(R.string.volume_key_none)
}

fun ringtoneTitle(ctx: Context, uri: String?): String {
    if (uri.isNullOrEmpty()) return ctx.getString(R.string.ringtone_default_short)
    return try {
        RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx)
            ?: ctx.getString(R.string.ringtone_custom_short)
    } catch (_: Exception) {
        ctx.getString(R.string.ringtone_custom_short)
    }
}

/** Opens the system ringtone chooser; [onPicked] gets the chosen uri string (or null for silence). */
@Composable
private fun ringtonePicker(ctx: Context, type: Int, current: String?, onPicked: (String?) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked = res.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            onPicked(picked?.toString())
        }
    }
    return {
        launcher.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    current?.let { Uri.parse(it) }
                )
        )
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    // Read outside the semantics lambda: a resource read is a composable call.
    val backLabel = stringResource(R.string.back)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clickable(onClick = onBack).semantics { contentDescription = backLabel },
            contentAlignment = Alignment.Center
        ) { Glyph("back", Ink, Modifier.size(24.dp)) }
        Spacer(Modifier.width(4.dp))
        Text(title, fontSize = 30.sp, color = Ink, fontWeight = FontWeight.Normal)
    }
}

// Text uses TextAlign.Start, which is the reading start (right for Arabic). TextAlign.End
// would put Arabic text at the left edge.
@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        color = Blue,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        textAlign = TextAlign.Start
    )
}

@Composable
private fun ThinDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
}

@Composable
private fun SettingLink(title: String, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 17.sp, color = Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
        if (value != null) {
            Text(value, fontSize = 15.sp, color = Muted, modifier = Modifier.padding(start = 8.dp))
        }
        Glyph("chevron", Muted, Modifier.size(18.dp))
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp).clickable { onChange(!checked) }) {
            Text(title, fontSize = 17.sp, color = Ink, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
            }
        }
        ClockSwitch(checked = checked, onChange = onChange, description = title)
    }
}

@Composable
private fun <T> SettingDropdown(
    title: String,
    subtitle: String?,
    options: List<T>,
    label: (T) -> String,
    selected: T,
    onPick: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 17.sp, color = Ink, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
            }
        }
        Box {
            Row(
                Modifier.clickable { open = true }.padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Glyph("selector", Muted, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(label(selected), fontSize = 15.sp, color = Muted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                label(o),
                                color = if (o == selected) Blue else Ink,
                                fontWeight = if (o == selected) FontWeight.Medium else FontWeight.Normal
                            )
                        },
                        onClick = { open = false; onPick(o) }
                    )
                }
            }
        }
    }
}
