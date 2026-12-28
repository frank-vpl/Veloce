/**
 * Quick Settings tile and home-screen widget.
 *
 * Both surfaces toggle the selected config exactly like the power
 * button on Home, and both show the live phase and the selected
 * server. Anything that needs a screen first — no config selected,
 * an OpenVPN profile asking for credentials, a plain-link warning,
 * or the one-time VPN permission — opens the app instead of
 * connecting silently, so no warning or prompt is ever skipped.
 */
package com.pira.veloce

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Shared toggle + state for the tile and the widget. */
object QuickToggle {
    /** What a tap did, so the caller can open the app if needed. */
    enum class Result {
        TOGGLED,
        OPEN_APP,
    }

    private fun profile(c: Context): Profile =
        runCatching { Vault.read(c.applicationContext) }.getOrElse { Profile() }

    /** Selected server name (or the pick-a-server hint) + language. */
    fun label(c: Context): Pair<String, String> {
        val p = profile(c)
        val lang = p.policy.language
        return (p.current?.name ?: tr(lang, "Select a server")) to lang
    }

    /** Localized phase text: Connected / Connecting / … */
    fun status(c: Context): String {
        val lang = profile(c).policy.language
        return tr(
            lang,
            when (Tunnel.live.value.phase) {
                Phase.ON -> "Connected"
                Phase.STARTING -> "Connecting"
                Phase.STOPPING -> "Disconnecting"
                Phase.OFF -> "Disconnected"
            },
        )
    }

    /*
     * The Home power-button rule, minus the screens: disconnect
     * when on or starting; connect the selected config when off,
     * unless a prompt, warning or permission must come first.
     */
    fun toggle(c: Context): Result {
        when (Tunnel.live.value.phase) {
            Phase.ON, Phase.STARTING -> {
                Tunnel.stop(c.applicationContext)
                return Result.TOGGLED
            }
            Phase.STOPPING -> return Result.TOGGLED
            Phase.OFF -> Unit
        }
        val p = profile(c)
        val chosen = p.current ?: return Result.OPEN_APP
        if (VpnProfiles.needsCredentials(chosen) || chosen.plain) return Result.OPEN_APP
        if (p.policy.serviceMode != "proxy" && VpnService.prepare(c) != null)
            return Result.OPEN_APP
        Tunnel.launch(c.applicationContext)
        return Result.TOGGLED
    }

    /** Refresh the tile and every widget after a phase change. */
    fun refresh(c: Context) {
        val app = c.applicationContext
        runCatching { VeloceWidget.updateAll(app) }
        runCatching { VeloceToggleWidget.updateAll(app) }
        if (Build.VERSION.SDK_INT >= 24)
            runCatching {
                TileService.requestListeningState(
                    app,
                    ComponentName(app, VeloceTileService::class.java),
                )
            }
    }

    fun openAppIntent(c: Context): Intent =
        Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** Quick Settings tile: tap to connect/disconnect the selection. */
@RequiresApi(24)
class VeloceTileService : TileService() {
    /*
     * While the Quick Settings panel is open this tile is already
     * listening, so requestListeningState() is a no-op and
     * onStartListening() is not called again when the phase
     * changes. Without observing the live session here, tapping
     * the tile to disconnect left it painted active (the white
     * circle on Samsung) until the panel was reopened, because
     * the only update ran before the service had stopped.
     */
    private var scope: CoroutineScope? = null
    private var watch: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        update()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        watch =
            s.launch {
                Tunnel.live.collect { update() }
            }
    }

    override fun onStopListening() {
        watch?.cancel()
        watch = null
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val act = {
            if (QuickToggle.toggle(this) == QuickToggle.Result.OPEN_APP) openApp()
            update()
        }
        if (Build.VERSION.SDK_INT >= 26 && isLocked) unlockAndRun { act() } else act()
    }

    private fun openApp() {
        val intent = QuickToggle.openAppIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending =
                PendingIntent.getActivity(
                    this,
                    7,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    private fun update() {
        val tile = qsTile ?: return
        val phase = Tunnel.live.value.phase
        tile.state =
            when (phase) {
                Phase.ON, Phase.STARTING -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
        tile.label = "Veloce"
        tile.icon = Icon.createWithResource(this, R.drawable.status)
        if (Build.VERSION.SDK_INT >= 29) {
            val (server, _) = QuickToggle.label(this)
            tile.subtitle =
                if (phase == Phase.OFF) server else QuickToggle.status(this) + " · " + server
        }
        tile.updateTile()
    }
}

/** Home-screen widget: status, selected server, tap to toggle. */
class VeloceWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            if (QuickToggle.toggle(context) == QuickToggle.Result.OPEN_APP)
                context.startActivity(QuickToggle.openAppIntent(context))
            updateAll(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.pira.veloce.WIDGET_TOGGLE"

        fun updateAll(c: Context) {
            val manager = AppWidgetManager.getInstance(c) ?: return
            val ids =
                manager.getAppWidgetIds(ComponentName(c, VeloceWidget::class.java))
            if (ids.isEmpty()) return
            val views = views(c)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun views(c: Context): RemoteViews {
            val phase = Tunnel.live.value.phase
            val on = phase == Phase.ON || phase == Phase.STARTING
            val (server, _) = QuickToggle.label(c)
            val views = RemoteViews(c.packageName, R.layout.widget_veloce)
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (on) R.drawable.widget_bg_on else R.drawable.widget_bg_off,
            )
            views.setInt(
                R.id.widget_power,
                "setBackgroundResource",
                if (on) R.drawable.widget_power_on else R.drawable.widget_power_off,
            )
            views.setImageViewResource(
                R.id.widget_power,
                if (on) R.drawable.power_dark else R.drawable.power,
            )
            views.setTextViewText(R.id.widget_status, QuickToggle.status(c))
            views.setTextViewText(R.id.widget_server, server)
            views.setTextColor(
                R.id.widget_status,
                if (on) 0xff80f4da.toInt() else 0xfff5f7ff.toInt(),
            )
            val toggle =
                PendingIntent.getBroadcast(
                    c,
                    8,
                    Intent(c, VeloceWidget::class.java).setAction(ACTION_TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            views.setOnClickPendingIntent(R.id.widget_root, toggle)
            return views
        }
    }
}

/** Compact 1x1 home-screen widget: one power button, no text. */
class VeloceToggleWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == VeloceWidget.ACTION_TOGGLE) {
            if (QuickToggle.toggle(context) == QuickToggle.Result.OPEN_APP)
                context.startActivity(QuickToggle.openAppIntent(context))
            updateAll(context)
        }
    }

    companion object {
        fun updateAll(c: Context) {
            val manager = AppWidgetManager.getInstance(c) ?: return
            val ids =
                manager.getAppWidgetIds(ComponentName(c, VeloceToggleWidget::class.java))
            if (ids.isEmpty()) return
            val views = views(c)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun views(c: Context): RemoteViews {
            val phase = Tunnel.live.value.phase
            val on = phase == Phase.ON || phase == Phase.STARTING
            val views = RemoteViews(c.packageName, R.layout.widget_veloce_toggle)
            views.setInt(
                R.id.widget_toggle_root,
                "setBackgroundResource",
                if (on) R.drawable.widget_bg_on else R.drawable.widget_bg_off,
            )
            views.setInt(
                R.id.widget_toggle_power,
                "setBackgroundResource",
                if (on) R.drawable.widget_power_on else R.drawable.widget_power_off,
            )
            views.setImageViewResource(
                R.id.widget_toggle_power,
                if (on) R.drawable.power_dark else R.drawable.power,
            )
            views.setContentDescription(
                R.id.widget_toggle_power,
                "Veloce: " + QuickToggle.status(c),
            )
            val toggle =
                PendingIntent.getBroadcast(
                    c,
                    9,
                    Intent(c, VeloceToggleWidget::class.java)
                        .setAction(VeloceWidget.ACTION_TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            views.setOnClickPendingIntent(R.id.widget_toggle_root, toggle)
            return views
        }
    }
}
