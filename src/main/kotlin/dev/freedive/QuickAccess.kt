package dev.freedive

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

enum class QuickEntry(val action: String) {
    TIMER("dev.freedive.quick.TIMER"),
    CATALOG("dev.freedive.quick.CATALOG"),
    PLACE("dev.freedive.quick.PLACE"),
    COMPOSE("dev.freedive.quick.COMPOSE")
}

// An entry chooses a screen only. Never read extras as commands or approvals.
fun quickEntry(intent: Intent): QuickEntry? {
    val target = intent.component ?: return null
    if (target.packageName != BuildConfig.APPLICATION_ID || target.className != MainActivity::class.java.name) return null
    if (intent.data != null || intent.type != null || intent.clipData != null || intent.selector != null) return null
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    return QuickEntry.entries.firstOrNull { it.action == intent.action }
}

internal fun quickComposeIntent(context: Context) = Intent(context, MainActivity::class.java)
    .setAction(QuickEntry.COMPOSE.action)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal const val ASK_PIP = "dev.freedive.quick.ASK_PIP"

internal fun Context.promptUnlocked(): Boolean {
    val lock = getSystemService(KeyguardManager::class.java)
    return getSystemService(PowerManager::class.java).isInteractive &&
        !lock.isKeyguardLocked && !lock.isDeviceLocked
}

internal fun quickTileIntent(context: Context) = if (BuildConfig.FLAVOR == "control") {
    Intent(ASK_PIP)
        .setClassName(context, "dev.freedive.PipEntry")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
} else quickComposeIntent(context)

class CommandTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.quick_tile)
            contentDescription = getString(R.string.quick_description)
            if (Build.VERSION.SDK_INT >= 29) subtitle = applicationInfo.loadLabel(packageManager)
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { openComposer() } else openComposer()
    }

    private fun openComposer() {
        if (isLocked) return
        val intent = quickTileIntent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            // The PendingIntent overload was added in Android 14.
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
