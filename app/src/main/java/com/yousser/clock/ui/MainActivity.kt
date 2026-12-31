package com.yousser.clock.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.Alignment as Align
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yousser.clock.R
import com.yousser.clock.data.Store
import com.yousser.clock.alarm.AlarmMath
import com.yousser.clock.alarm.RingLauncher
import com.yousser.clock.alarm.Health
import com.yousser.clock.alarm.Scheduler

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Re-arm alarms when the member opens the app (they are lost after a force stop). This is not
        // done in Application.onCreate, which also runs when an alarm itself starts the process.
        if (savedInstanceState == null) Scheduler.rescheduleAll(applicationContext)
        Theme.dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect { Theme.dark = dark }
            val scheme = if (dark) {
                darkColorScheme(primary = Blue, background = Page, surface = CardBg, onSurface = Ink, onBackground = Ink)
            } else {
                lightColorScheme(primary = Blue, background = Page, surface = CardBg, onSurface = Ink, onBackground = Ink)
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = scheme) {
                    App()
                }
            }
        }
    }
}

private val TABS = listOf(
    R.string.tab_alarm to "alarm",
    R.string.tab_world to "world",
    R.string.tab_stopwatch to "stopwatch",
    R.string.tab_timer to "timer"
)

@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Full-screen pages opened from the three-dot button: "", "settings", "extra", "help".
    var page by rememberSaveable { mutableStateOf("") }
    // Alarm multi-select lives here so the bottom bar can show the delete button.
    var selectedAlarms by remember { mutableStateOf(emptySet<Int>()) }
    var alarmVersion by rememberSaveable { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(tab) { selectedAlarms = emptySet() }
    BackHandler(enabled = selectedAlarms.isNotEmpty()) { selectedAlarms = emptySet() }
    // The system back gesture goes one page back instead of leaving the app from settings.
    BackHandler(enabled = page != "") { page = if (page == "extra" || page == "help") "settings" else "" }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(ctx).areNotificationsEnabled()) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    when (page) {
        "settings" -> { SettingsScreen(onBack = { page = "" }, onHelp = { page = "help" }, onExtra = { page = "extra" }); return }
        "extra" -> { ExtraSettingsScreen(onBack = { page = "settings" }); return }
        "help" -> { HelpScreen(onBack = { page = "settings" }); return }
    }

    Scaffold(
        containerColor = Page,
        bottomBar = {
            if (tab == 0 && selectedAlarms.isNotEmpty()) {
                DeleteBar(onDelete = { confirmDelete = true })
            } else Column {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
                Row(
                    Modifier.fillMaxWidth().background(Page).navigationBarsPadding().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // RTL row: the first tab sits on the right, so the alarm tab comes first.
                    TABS.forEachIndexed { i, (label, glyph) ->
                        val selected = tab == i
                        Column(
                            Modifier.weight(1f).clickable { tab = i },
                            horizontalAlignment = Align.CenterHorizontally
                        ) {
                            Glyph(glyph, if (selected) Ink else Muted, Modifier.size(26.dp), filled = selected)
                            Text(
                                text = stringResource(label),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) Ink else Muted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val openMenu: () -> Unit = { page = "settings" }
            when (tab) {
                0 -> AlarmTab(
                    onMenu = openMenu,
                    selected = selectedAlarms,
                    onSelectedChange = { selectedAlarms = it },
                    version = alarmVersion
                )
                1 -> WorldTab(onMenu = openMenu)
                2 -> StopwatchTab(onMenu = openMenu)
                else -> TimerTab(onMenu = openMenu)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.delete_alarms_question, selectedAlarms.size, selectedAlarms.size)) },
            confirmButton = {
                TextButton(onClick = {
                    selectedAlarms.forEach { id ->
                        Scheduler.cancel(ctx, id)
                        Store.deleteAlarm(ctx, id)
                    }
                    selectedAlarms = emptySet()
                    alarmVersion++
                    confirmDelete = false
                }) { Text(stringResource(R.string.delete), color = Color(0xFFD9534F)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/** Title on the right; action icons on the left. Actions are laid out left to right. */
@Composable
fun Header(title: String, onMenu: () -> Unit, actions: @Composable () -> Unit) {
    // Read outside the semantics lambda: a resource read is a composable call.
    val menuLabel = stringResource(R.string.menu)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 20.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 34.sp,
            fontWeight = FontWeight.Normal,
            color = Ink
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clickable(onClick = onMenu).semantics { contentDescription = menuLabel },
                        contentAlignment = Alignment.Center
                    ) {
                        Glyph("dots", Ink, Modifier.size(22.dp))
                    }
                    actions()
                }
            }
        }
    }
}

@Composable
fun IconAction(glyph: String, onClick: () -> Unit, description: String = glyph) {
    Box(
        Modifier.size(48.dp).clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Glyph(glyph, Ink, Modifier.size(22.dp))
    }
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val batteryOk = remember(tick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val notifOk = remember(tick) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val fullScreenOk = remember(tick) {
        if (Build.VERSION.SDK_INT >= 34) ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() else true
    }

    fun open(intent: Intent, fallback: Intent? = null) {
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            fallback?.let { try { ctx.startActivity(it) } catch (_: Exception) { } }
        }
    }

    val pkgUri = Uri.parse("package:${ctx.packageName}")

    Column(
        Modifier.fillMaxSize().background(Page).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction("back", onBack)
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.help_title), fontSize = 26.sp, color = Ink)
        }
        Text(
            stringResource(R.string.help_intro),
            fontSize = 15.sp, color = Muted
        )

        HelpCard(
            title = stringResource(R.string.help_battery_title),
            body = stringResource(R.string.help_battery_body),
            status = stringResource(
                if (batteryOk) R.string.help_battery_ok else R.string.help_battery_restricted
            ),
            ok = batteryOk,
            button = if (batteryOk) null else stringResource(R.string.help_open_settings),
            onButton = {
                open(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            }
        )
        HelpCard(
            title = stringResource(R.string.help_exact_title),
            body = stringResource(R.string.help_exact_body),
            status = stringResource(R.string.help_no_action),
            ok = true,
            button = null,
            onButton = {}
        )
        HelpCard(
            title = stringResource(R.string.help_notifications_title),
            body = stringResource(R.string.help_notifications_body),
            status = stringResource(
                if (notifOk) R.string.help_notifications_on else R.string.help_notifications_off
            ),
            ok = notifOk,
            button = if (notifOk) null else stringResource(R.string.help_open_notifications),
            onButton = {
                open(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                )
            }
        )
        HelpCard(
            title = stringResource(R.string.help_full_screen_title),
            body = stringResource(R.string.help_full_screen_body),
            status = stringResource(if (fullScreenOk) R.string.help_allowed else R.string.help_denied),
            ok = fullScreenOk,
            button = if (fullScreenOk || Build.VERSION.SDK_INT < 34) {
                null
            } else {
                stringResource(R.string.help_open_settings)
            },
            onButton = {
                open(
                    Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", pkgUri),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                )
            }
        )
        // MIUI keeps its own autostart switch and lets no app read it, so the row says so and
        // opens the page. Phones without such a switch get no row at all.
        val autostartIntent = remember(tick) { Health.miuiAutostartIntent(ctx) }
        if (autostartIntent != null) {
            HelpCard(
                title = stringResource(R.string.help_autostart_title),
                body = stringResource(R.string.help_autostart_body),
                status = stringResource(R.string.help_autostart_unknown),
                ok = false,
                unknown = true,
                button = stringResource(R.string.help_open_autostart),
                onButton = { open(autostartIntent, Health.fallbackIntent(ctx)) }
            )
        }
        val overlayOk = remember(tick) { RingLauncher.canOpenOverApps(ctx) }
        HelpCard(
            title = stringResource(R.string.help_overlay_title),
            body = stringResource(R.string.help_overlay_body),
            status = stringResource(if (overlayOk) R.string.help_allowed else R.string.help_denied),
            ok = overlayOk,
            button = if (overlayOk) null else stringResource(R.string.help_open_overlay),
            onButton = {
                open(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                )
            }
        )
    }
}

@Composable
private fun HelpCard(
    title: String,
    body: String,
    status: String,
    ok: Boolean,
    button: String?,
    onButton: () -> Unit,
    unknown: Boolean = false
) {
    Column(
        Modifier.fillMaxWidth().background(CardBg, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Ink)
        Text(body, fontSize = 14.sp, color = Muted)
        Text(
            status,
            fontSize = 14.sp,
            color = when {
                unknown -> Muted
                ok -> Blue
                else -> Color(0xFFD9534F)
            },
            fontWeight = FontWeight.Medium
        )
        if (button != null) {
            TextButton(onClick = onButton) { Text(button, color = Blue) }
        }
    }
}
