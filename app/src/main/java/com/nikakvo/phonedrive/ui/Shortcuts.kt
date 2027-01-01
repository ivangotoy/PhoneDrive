package com.nikakvo.phonedrive.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.nikakvo.phonedrive.R
import com.nikakvo.phonedrive.data.ImageFile
import com.nikakvo.phonedrive.usb.HostMode

/**
 * Home screen shortcuts "Host <image>". The shortcut opens PhoneDrive with the image and the mode; PhoneDrive
 * hosts it and shows the main screen. MainActivity is exported (launcher), so the intent carries a random token
 * kept in the settings: an intent from another app without it is ignored, so no other app can make PhoneDrive
 * host something.
 */
object Shortcuts {
    const val ACTION_HOST = "com.nikakvo.phonedrive.action.HOST"
    const val EXTRA_PATH = "path"
    const val EXTRA_MODE = "mode"
    const val EXTRA_TOKEN = "token"

    private fun manager(context: Context) = context.getSystemService(ShortcutManager::class.java)

    fun supported(context: Context): Boolean = manager(context)?.isRequestPinShortcutSupported == true

    private fun id(rootPath: String, mode: HostMode) = "host|${mode.name}|$rootPath"

    private fun hostIntent(context: Context, path: String, mode: HostMode, token: String): Intent =
        Intent(ACTION_HOST).setClass(context, MainActivity::class.java)
            .putExtra(EXTRA_PATH, path)
            .putExtra(EXTRA_MODE, mode.name)
            .putExtra(EXTRA_TOKEN, token)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** Asks the launcher to pin the shortcut. False when the launcher does not support pinned shortcuts. */
    fun pin(context: Context, img: ImageFile, mode: HostMode, token: String): Boolean {
        val m = manager(context) ?: return false
        if (!m.isRequestPinShortcutSupported) return false
        val intent = hostIntent(context, img.rootPath, mode, token)
        val name = img.name.substringBeforeLast('.').ifEmpty { img.name }
        val info = ShortcutInfo.Builder(context, id(img.rootPath, mode))
            .setShortLabel(name.take(25))
            .setLongLabel("Host $name (${mode.short})".take(80))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
        return runCatching { m.requestPinShortcut(info, null) }.getOrDefault(false)
    }

    /**
     * A renamed image: its pinned shortcuts are pointed at the new name, so they keep working. A deleted image
     * keeps its shortcuts (some launchers, e.g. HyperOS, show no reason for a disabled one); tapping it then
     * tells that the image is gone.
     */
    fun renamed(context: Context, from: String, to: String) {
        val m = manager(context) ?: return
        runCatching {
            val updated = m.pinnedShortcuts.filter { it.id.startsWith("host|") && it.intent?.getStringExtra(EXTRA_PATH) == from }.mapNotNull { old ->
                val mode = HostMode.entries.firstOrNull { it.name == old.id.split('|').getOrNull(1) } ?: return@mapNotNull null
                val token = old.intent?.getStringExtra(EXTRA_TOKEN) ?: return@mapNotNull null
                // The id holds the path, and an id cannot change: same id, new path in the intent and labels.
                val name = to.substringAfterLast('/').let { n -> n.substringBeforeLast('.').ifEmpty { n } }
                ShortcutInfo.Builder(context, old.id)
                    .setShortLabel(name.take(25))
                    .setLongLabel("Host $name (${mode.short})".take(80))
                    .setIntent(hostIntent(context, to, mode, token))
                    .build()
            }
            if (updated.isNotEmpty()) m.updateShortcuts(updated)
        }
    }

    /**
     * Request from a shortcut: (root path, mode), or null when the intent is not a valid PhoneDrive shortcut. Up to
     * Android 12L the first read unpacks every extra and throws when another app put in a class PhoneDrive does not
     * have: not a shortcut of PhoneDrive either (fork).
     */
    fun parse(intent: Intent?, token: String): Pair<String, HostMode>? = runCatching {
        ShortcutRequest.check(
            intent?.action, token, intent?.getStringExtra(EXTRA_TOKEN), intent?.getStringExtra(EXTRA_PATH), intent?.getStringExtra(EXTRA_MODE),
        )
    }.getOrNull()
}
