package com.nikakvo.phonedrive.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore(name = "settings")

data class Settings(
    /** User path of the images folder, e.g. /storage/emulated/0/iso. "" = not chosen yet (first start). */
    val imageDir: String = "",
    val keepAwake: Boolean = true,
    /** nofua=1 for Writable images: faster writes, the phone flushes them a few seconds later (off by default). */
    val fastWrites: Boolean = false,
    /** Order of the image list (kept). The family filter is not kept: the list always opens showing all. */
    val sortBy: SortBy = SortBy.NAME_ASC,
    /** Two drives at once: Drive 2 (lun.1) next to Drive 1 (off by default). */
    val twoDrives: Boolean = false,
    /** USB speed the phone offers while hosting (max_speed), "" = the phone's own setting. */
    val usbSpeed: String = "",
    /** Boot key: the computer brand chosen last (Brand name), "" = none yet. */
    val bootBrand: String = "",
    /** False only until the stored settings are read, so "choose a folder" never flashes up for a moment. */
    val loaded: Boolean = false,
)

class Prefs(private val context: Context) {
    private object K {
        val imageDir = stringPreferencesKey("image_dir")
        val keepAwake = booleanPreferencesKey("keep_awake")
        val fastWrites = booleanPreferencesKey("fast_writes")
        val sortBy = stringPreferencesKey("sort_by")
        val shortcutToken = stringPreferencesKey("shortcut_token") // proves a "Host <image>" shortcut is ours
        val twoDrives = booleanPreferencesKey("two_drives")
        val usbSpeed = stringPreferencesKey("usb_speed")
        val bootBrand = stringPreferencesKey("boot_brand")
        val speed0 = stringPreferencesKey("speed_before")          // max_speed before PhoneDrive changed it
        val created = stringSetPreferencesKey("created_images")   // root paths of images PhoneDrive created
        val prevUsb = stringPreferencesKey("prev_usb_config")     // USB mode before hosting started
        val cdCapped = booleanPreferencesKey("cd_capped")         // kernel cuts CD-ROM images at 2.36 GB (learned)
        val cdCappedKernel = stringPreferencesKey("cd_capped_kernel") // `uname -r -v` the flag was learned on
    }

    val settings: Flow<Settings> = context.store.data.map {
        Settings(
            imageDir = it[K.imageDir].orEmpty(),
            keepAwake = it[K.keepAwake] ?: true,
            fastWrites = it[K.fastWrites] ?: false,
            sortBy = SortBy.of(it[K.sortBy]),
            twoDrives = it[K.twoDrives] ?: false,
            usbSpeed = it[K.usbSpeed].orEmpty(),
            bootBrand = it[K.bootBrand].orEmpty(),
            loaded = true,
        )
    }

    val createdImages: Flow<Set<String>> = context.store.data.map { it[K.created] ?: emptySet() }

    suspend fun current(): Settings = settings.first()

    suspend fun setImageDir(path: String) = context.store.edit { it[K.imageDir] = path }
    suspend fun setKeepAwake(v: Boolean) = context.store.edit { it[K.keepAwake] = v }
    suspend fun setFastWrites(v: Boolean) = context.store.edit { it[K.fastWrites] = v }
    suspend fun setSortBy(v: SortBy) = context.store.edit { it[K.sortBy] = v.name }
    suspend fun setTwoDrives(v: Boolean) = context.store.edit { it[K.twoDrives] = v }
    suspend fun setUsbSpeed(v: String) = context.store.edit { it[K.usbSpeed] = v }
    suspend fun setBootBrand(v: String) = context.store.edit { it[K.bootBrand] = v }
    suspend fun speed0(): String? = context.store.data.first()[K.speed0]
    suspend fun setSpeed0(v: String?) = context.store.edit { if (v == null) it.remove(K.speed0) else it[K.speed0] = v }

    /** Random token for home screen shortcuts, made on first use. */
    suspend fun shortcutToken(): String {
        context.store.data.first()[K.shortcutToken]?.let { return it }
        val t = java.util.UUID.randomUUID().toString()
        var out = t
        context.store.edit { out = it[K.shortcutToken] ?: t.also { v -> it[K.shortcutToken] = v } }
        return out
    }
    suspend fun existingShortcutToken(): String = context.store.data.first()[K.shortcutToken].orEmpty()

    suspend fun addCreated(rootPath: String) = context.store.edit {
        it[K.created] = (it[K.created] ?: emptySet()) + rootPath
    }

    suspend fun renameCreated(from: String, to: String) = context.store.edit {
        val s = it[K.created] ?: emptySet()
        if (from in s) it[K.created] = s - from + to
    }

    suspend fun removeCreated(rootPath: String) = context.store.edit {
        it[K.created] = (it[K.created] ?: emptySet()) - rootPath
    }

    /**
     * null = not known yet for [kernel] (no CD-ROM host of a big image since this kernel was flashed).
     * A new kernel (e.g. one without the 2.36 GB cap) makes PhoneDrive learn it again.
     */
    fun cdCapped(kernel: String): Flow<Boolean?> =
        context.store.data.map { if (it[K.cdCappedKernel] == kernel) it[K.cdCapped] else null }
    suspend fun setCdCapped(v: Boolean, kernel: String) = context.store.edit {
        it[K.cdCapped] = v; it[K.cdCappedKernel] = kernel
    }

    suspend fun prevUsbConfig(): String? = context.store.data.first()[K.prevUsb]
    suspend fun setPrevUsbConfig(v: String?) = context.store.edit {
        if (v == null) it.remove(K.prevUsb) else it[K.prevUsb] = v
    }
}
