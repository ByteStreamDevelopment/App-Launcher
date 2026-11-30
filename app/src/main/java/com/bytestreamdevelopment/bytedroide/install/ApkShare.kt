package com.bytestreamdevelopment.bytedroide.install

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import com.bytestreamdevelopment.bytedroide.data.Access
import com.bytestreamdevelopment.bytedroide.data.StoreApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Teilt Apps mit Personen in der Nähe (Quick Share, Bluetooth …) oder per Link.
 *
 * Als APK geteilt werden nur kostenlose, frei verfügbare Apps – Kauf-Apps und Apps mit Freischalt-Code nur als Link,
 * damit niemand den Kauf bzw. Code umgeht.
 */
object ApkShare {
    const val MIME_APK = "application/vnd.android.package-archive"
    private const val SHARE_DIR = "share"

    fun canShareApk(app: StoreApp) = !app.isPaid && app.access == Access.Open

    private fun shareDir(context: Context) = File(context.cacheDir, SHARE_DIR).apply {
        mkdirs()
        listFiles()?.forEach { it.delete() } // nur die zuletzt geteilte Datei behalten
    }

    private fun fileName(label: String, version: String) =
        "${label}-${version}".replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').take(80) + ".apk"

    /**
     * APK einer installierten App (ohne Download). null, wenn nicht installiert oder als Split-APK installiert
     * (die lässt sich nicht als einzelne Datei weitergeben).
     */
    suspend fun fromInstalled(context: Context, packageName: String, label: String): File? =
        withContext(Dispatchers.IO) {
            val info = try {
                context.packageManager.getPackageInfo(packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return@withContext null
            }
            val appInfo = info.applicationInfo ?: return@withContext null
            if (!appInfo.splitSourceDirs.isNullOrEmpty()) return@withContext null
            val source = File(appInfo.sourceDir ?: return@withContext null)
            if (!source.canRead()) return@withContext null
            val target = File(shareDir(context), fileName(label, info.versionName ?: "app"))
            source.copyTo(target, overwrite = true)
            target
        }

    /** Bereitet eine heruntergeladene APK zum Teilen vor (Kopie mit lesbarem Dateinamen). */
    suspend fun fromFile(context: Context, file: File, label: String, version: String): File =
        withContext(Dispatchers.IO) {
            val target = File(shareDir(context), fileName(label, version))
            file.copyTo(target, overwrite = true)
            target
        }

    /** Öffnet die Teilen-Auswahl des Systems mit der APK (Quick Share erscheint dort ganz oben). */
    fun shareApk(context: Context, file: File, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME_APK
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    /** Teilt den Link zur App-Seite (öffnet sich beim Empfänger direkt in ByteDroide oder im Browser). */
    fun shareLink(context: Context, name: String, url: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, name)
            putExtra(Intent.EXTRA_TEXT, "$name in ByteDroide: $url")
        }
        context.startActivity(Intent.createChooser(send, "Link teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
