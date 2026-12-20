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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yousser.clock.alarm.AlarmMath
import com.yousser.clock.alarm.Scheduler
import com.yousser.clock.data.Store

/** Settings opened from the three-dot button. Every row writes to Store straight away. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onHelp: () -> Unit, onExtra: () -> Unit) {
    val ctx = LocalContext.current
    var wheelSound by rememberSaveable { mutableStateOf(Store.wheelSoundOn(ctx)) }
    var silence by rememberSaveable { mutableStateOf(Store.silenceMinutes(ctx)) }
    var alarmTone by rememberSaveable { mutableStateOf(Store.alarmRingtone(ctx)) }
    var timerTone by rememberSaveable { mutableStateOf(Store.timerRingtone(ctx)) }
    var volume by remember { mutableFloatStateOf(Store.ringVolumePercent(ctx).toFloat()) }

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
        PageHeader("الإعدادات", onBack)

        SectionLabel("إعدادات الساعة")
        SettingLink("تعديل وقت النظام", null) {
            // Some devices (TV, kiosk) have no date settings screen.
            try {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_DATE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: android.content.ActivityNotFoundException) {
            }
        }
        ThinDivider()

        SectionLabel("الإعدادات العامة")
        SettingLink("نغمة المنبه", ringtoneTitle(ctx, alarmTone)) { alarmPicker() }
        SettingLink("نغمة رنين المؤقت", ringtoneTitle(ctx, timerTone)) { timerPicker() }

        Spacer(Modifier.height(18.dp))
        Text("مستوى صوت نغمة الرنين", fontSize = 17.sp, color = Ink, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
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
            title = "صمت تلقائياً",
            subtitle = "حدد وقت الفاصل بعد كتم صوت التنبيهات والمؤقتات",
            options = Store.SILENCE_CHOICES,
            label = { "$it ${AlarmMath.minutesWord(it.toLong())}" },
            selected = silence,
            onPick = { silence = it; Store.setSilenceMinutes(ctx, it) }
        )
        ThinDivider()

        SettingSwitch("صوت العجلات", "نقرة صوتية واهتزاز خفيف عند تحريك العجلات", wheelSound) {
            wheelSound = it
            Store.setWheelSoundOn(ctx, it)
        }
        ThinDivider()

        SettingLink("البطارية والتنبيهات", null, onHelp)
        SettingLink("إعدادات التنبيهات الإضافية", null, onExtra)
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

    Column(
        Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        PageHeader("إعدادات التنبيهات الإضافية", onBack)

        SettingSwitch("الاهتزاز عند رنين المنبه", null, vibrate) {
            vibrate = it
            Store.setVibrateOn(ctx, it)
        }
        ThinDivider()
        SettingSwitch("صوت تصاعدي", "ارتفاع صوت التنبيه تدريجياً", rising) {
            rising = it
            Store.setRisingVolumeOn(ctx, it)
        }
        ThinDivider()
        SettingDropdown(
            title = "غفوة",
            subtitle = null,
            options = Store.SNOOZE_CHOICES,
            label = { "$it ${AlarmMath.minutesWord(it.toLong())}" },
            selected = snooze,
            onPick = { snooze = it; Store.setSnoozeMinutes(ctx, it) }
        )
        ThinDivider()
        SettingDropdown(
            title = "عدد الغفوات",
            subtitle = "عدد مرات الغفوة المسموحة لكل رنين",
            options = Store.SNOOZE_LIMIT_CHOICES,
            label = { "$it مرات" },
            selected = limit,
            onPick = { limit = it; Store.setSnoozeLimit(ctx, it) }
        )
        ThinDivider()
        SettingDropdown(
            title = "أزرار الصوت",
            subtitle = "تخصيص وظيفة زر الطاقة وأزرار مستوى الصوت أثناء الرنين",
            options = listOf(Store.VOLUME_SNOOZE, Store.VOLUME_STOP, Store.VOLUME_MUTE, Store.VOLUME_NONE),
            label = { volumeKeyLabel(it) },
            selected = keys,
            onPick = { keys = it; Store.setVolumeKeyAction(ctx, it) }
        )
        ThinDivider()
        SettingSwitch("الإشعار قبل الرنين", "عرض إشعار قبل رنين المنبهات بعشر دقائق", preRing) {
            preRing = it
            Store.setPreRingOn(ctx, it)
            Scheduler.rescheduleAll(ctx)
        }
        ThinDivider()
        SettingSwitch("إظهار التنبيهات على شاشة القفل", "عرض التنبيهات التي ترن خلال 12 ساعة على شاشة القفل.", lock) {
            lock = it
            Store.setLockScreenOn(ctx, it)
        }
    }
}

private fun volumeKeyLabel(action: String): String = when (action) {
    Store.VOLUME_SNOOZE -> "غفوة"
    Store.VOLUME_STOP -> "إيقاف"
    Store.VOLUME_MUTE -> "كتم الصوت"
    else -> "بدون"
}

fun ringtoneTitle(ctx: Context, uri: String?): String {
    if (uri.isNullOrEmpty()) return "الافتراضية"
    return try {
        RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx) ?: "مخصصة"
    } catch (_: Exception) {
        "مخصصة"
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
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clickable(onClick = onBack).semantics { contentDescription = "رجوع" },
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
