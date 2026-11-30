package com.bytestreamdevelopment.bytedroide.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.os.Build
import com.bytestreamdevelopment.bytedroide.data.ApiException
import com.bytestreamdevelopment.bytedroide.data.StoreApi
import com.bytestreamdevelopment.bytedroide.data.StoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

object ApkInstaller {

    private const val CACHE_DIR = "apks"
    private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000

    private fun safe(text: String) = text.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** Präfix aller Cache-Dateien einer App ("owner_name@"). */
    private fun prefix(fullName: String) = safe(fullName).take(80) + "@"

    /** Cache-Datei für genau diese Version und APK der App. */
    fun cacheFile(context: Context, app: StoreApp): File {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val key = "${app.release.tag}|${app.release.apk.name}|${app.release.apk.size}"
        val name = prefix(app.fullName) + safe(app.release.tag).take(40) + "-" +
            Integer.toHexString(key.hashCode()) + ".apk"
        return File(dir, name)
    }

    /** Bereits vollständig heruntergeladene, gültige APK dieser Version (oder null). */
    fun cached(context: Context, app: StoreApp): File? {
        val file = cacheFile(context, app)
        if (!file.isFile || file.length() == 0L) return null
        // Fertige Dateien entstehen nur per Umbenennen nach vollständigem Download; zusätzlich muss es eine APK sein.
        return if (inspect(context, file) != null) file else null.also { file.delete() }
    }

    /** Löscht alle zwischengespeicherten APKs einer App (z. B. nach erfolgreicher Installation). */
    fun clear(context: Context, fullName: String) {
        val p = prefix(fullName)
        File(context.cacheDir, CACHE_DIR).listFiles()?.filter { it.name.startsWith(p) }?.forEach { it.delete() }
    }

    /**
     * Liefert die APK – aus dem Cache, wenn diese Version schon heruntergeladen wurde (z. B. wenn die Installation
     * abgebrochen oder die Bestätigung weggeklickt wurde), sonst per Download. [onProgress] erhält 0..1 oder null
     * (Größe unbekannt).
     */
    suspend fun download(
        context: Context,
        api: StoreApi,
        app: StoreApp,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val now = System.currentTimeMillis()
        // Sehr alte Downloads aufräumen
        dir.listFiles()?.filter { now - it.lastModified() > MAX_AGE_MS }?.forEach { it.delete() }
        cached(context, app)?.let {
            onProgress(1f)
            return@withContext it
        }
        val file = cacheFile(context, app)
        // Ältere Versionen dieser App werden nicht mehr gebraucht
        val p = prefix(app.fullName)
        dir.listFiles()?.filter { it.name.startsWith(p) && it != file }?.forEach { it.delete() }
        // Erst in eine .part-Datei laden: ein abgebrochener Download gilt nie als fertig.
        val part = File(dir, file.name + ".part")

        val conn = api.openDownload(app.fullName, app.release.apk.name)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val msg = when (code) {
                    401 -> "Bitte zuerst anmelden"
                    403 -> "Für diese App ist ein Freischalt-Code nötig"
                    404 -> "App nicht (mehr) verfügbar"
                    else -> "Download fehlgeschlagen ($code)"
                }
                throw ApiException(code, msg)
            }
            val announced = conn.contentLengthLong.takeIf { it > 0 }
            val total = announced ?: app.release.apk.size.takeIf { it > 0 }
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReported = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total != null) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        } else {
                            onProgress(null)
                        }
                    }
                    if (announced != null && done != announced) {
                        throw ApiException(0, "Download unvollständig – bitte erneut versuchen")
                    }
                }
            }
            file.delete()
            if (!part.renameTo(file)) throw IllegalStateException("Download konnte nicht gespeichert werden")
        } catch (e: Throwable) {
            part.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        file
    }

    /** Liest Paketname und Version aus der heruntergeladenen APK. */
    fun inspect(context: Context, file: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(file.path, 0)

    /** Übergibt die APK an den System-Installer. Ergebnis kommt über [InstallEvents]. */
    suspend fun install(context: Context, file: File, fullName: String, packageName: String) =
        withContext(Dispatchers.IO) {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) {
                    // Updates von Apps, die dieser Store installiert hat, laufen ohne Rückfrage.
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            try {
                installer.openSession(sessionId).use { session ->
                    file.inputStream().use { input ->
                        session.openWrite("base.apk", 0, file.length()).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    }
                    val intent = Intent(context, InstallResultReceiver::class.java)
                        .putExtra(InstallResultReceiver.EXTRA_FULL_NAME, fullName)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                    session.commit(pending.intentSender)
                }
            } catch (e: Throwable) {
                runCatching { installer.abandonSession(sessionId) }
                throw e
            }
        }
}
