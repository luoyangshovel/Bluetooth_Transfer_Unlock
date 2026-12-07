package app.bluetoothtransferunlock.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import app.bluetoothtransferunlock.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Update flow for the settings app, built for GitHub-only hosting.
 *
 * Both requests go to github.com and nothing else. That is deliberate: this
 * feature first shipped against api.github.com for the version and
 * raw.githubusercontent.com for a manifest, and on the test device the Java DNS
 * resolver answered UnknownHostException for raw.githubusercontent.com while
 * github.com resolved fine. api.github.com is also routinely reset on mobile
 * networks in China. So the newest tag is read off the redirect that
 * /releases/latest already performs - its Location is .../releases/tag/<tag> -
 * and the APK comes from /releases/latest/download/<fixed name>, which GitHub
 * points at whichever release is newest. No token, no API quota, one host.
 *
 * State lives in this object rather than in the composition so a rotation, or a
 * trip to the installer, does not lose a download that is already running.
 */
object Updater {

    private const val TAG = "BTUUpdater"

    private const val REPO =
        "https://github.com/luoyangshovel/Bluetooth_Transfer_Unlock"

    /** Redirects to .../releases/tag/<newest tag>; the tag is the whole version. */
    private const val LATEST = REPO + "/releases/latest"

    /** Always serves the newest release's asset, as long as the name is kept. */
    private const val APK_URL = REPO + "/releases/latest/download/Bluetooth-Transfer-Unlock.apk"

    private const val UA = "BluetoothTransferUnlock"

    /** A source that delivers less than this in [STALL_MS] is treated as stalled. */
    private const val STALL_MS = 20_000L
    private const val STALL_BYTES = 8 * 1024L

    sealed interface State {
        /** Nothing asked yet. */
        data object Idle : State

        /** A request is in flight. */
        data object Checking : State

        /** Checked; [version] is what the check found and it is not newer. */
        data class UpToDate(val version: String) : State

        /** [version] is newer; [apkUrl] is the redirect that serves it. */
        data class Available(val version: String, val apkUrl: String) : State

        /** Download progress, 0..100. */
        data class Downloading(val percent: Int) : State

        /** [file] is on disk and verified; tapping opens the installer. */
        data class Downloaded(val file: File) : State

        /** The check or the download failed. */
        data object Failed : State

        /** Downloaded, but Android must be allowed to install from this app first. */
        data object NeedsPermission : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)

    val state: StateFlow<State> = _state.asStateFlow()

    /** Set once per process; the auto-check (and its cache wipe) then never runs again. */
    @Volatile
    private var started = false

    /**
     * Startup path: wipe whatever the previous run left in the update directory
     * (a finished APK or a partial download - both are stale once the process
     * that downloaded them is gone), then run the check. Runs at most once per
     * process - navigating between tabs disposes and recreates the About
     * section, and that must neither re-check nor delete a download in flight.
     * Blocking network call: run it off the main thread.
     */
    fun startup(context: Context, currentVersionCode: Long, currentVersionName: String) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
        }
        File(context.cacheDir, "update").deleteRecursively()
        check(currentVersionCode, currentVersionName)
    }

    /**
     * Blocking network call: run it off the main thread. Reads the newest tag off
     * the /releases/latest redirect and compares it with the running version.
     */
    fun check(currentVersionCode: Long, currentVersionName: String) {
        _state.value = State.Checking
        _state.value = try {
            val tag = latestTag()
            val remote = tag.trim().removePrefix("v").removePrefix("V")
            when {
                remote.isEmpty() -> State.Failed
                // No manifest can carry a versionCode, so the installed code is
                // compared with the dotted name; equal names mean up to date.
                !isNewer(remote, currentVersionName) -> State.UpToDate(remote)
                else -> State.Available(remote, APK_URL)
            }
        } catch (t: Throwable) {
            // The only way to tell a blocked network apart from a bad redirect is
            // this line; the UI deliberately shows one plain "failed" state.
            Log.w(TAG, "update check failed: " + t.javaClass.name + ": " + t.message)
            State.Failed
        }
    }

    /** Follows no redirects; the tag is read off the very first Location header. */
    private fun latestTag(): String {
        val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "HEAD"
            setRequestProperty("User-Agent", UA)
        }
        try {
            val code = conn.responseCode
            if (code !in 300..399) throw IllegalStateException("HTTP " + code)
            val location = conn.getHeaderField("Location")
                ?: throw IllegalStateException("no Location header")
            // .../releases/tag/v1.2 -> v1.2; anything else means the repo shape changed.
            val marker = "/releases/tag/"
            val at = location.indexOf(marker)
            if (at < 0) throw IllegalStateException("unexpected redirect: " + location)
            return location.substring(at + marker.length).trimEnd('/')
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Blocking download: run it off the main thread. Returns the verified APK or
     * null. A dropped connection resumes from the byte already on disk instead of
     * starting over, which is what makes a big APK finish on a flaky network.
     */
    fun download(context: Context, apkUrl: String): File? {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "update.apk")
        val part = File(dir, "update.apk.part")
        part.delete()
        return try {
            _state.value = State.Downloading(0)
            var attempt = 0
            while (true) {
                try {
                    fetch(apkUrl, part)
                    break
                } catch (t: Throwable) {
                    // Nothing came down at all: no point resuming a zero-byte file.
                    if (++attempt >= 3 || part.length() == 0L) throw t
                }
            }
            if (!part.renameTo(target)) throw IllegalStateException("cannot keep the download")
            val info = verify(context, target)
            if (info == null) {
                target.delete()
                _state.value = State.Failed
                null
            } else {
                _state.value = State.Downloaded(target)
                target
            }
        } catch (t: Throwable) {
            Log.w(TAG, "update download failed: " + t.javaClass.name + ": " + t.message)
            _state.value = State.Failed
            null
        } finally {
            part.delete()
        }
    }

    /** Fetches [url] into [part], continuing from its current length when possible. */
    private fun fetch(url: String, part: File) {
        val from = part.length()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", UA)
        }
        if (from > 0L) conn.setRequestProperty("Range", "bytes=" + from + "-")
        try {
            val code = conn.responseCode
            // A server that ignores the range sends the whole file again.
            val append = from > 0L && code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !append) {
                throw IllegalStateException("HTTP " + code)
            }
            val length = conn.contentLengthLong
            val total = if (length < 0L) -1L else if (append) from + length else length
            var done = if (append) from else 0L
            var shown = -1
            // Progress is published at most once a second and only in whole
            // percents - that is the precision the UI ever shows, so a faster
            // stream just burns recompositions for frames nobody can read.
            var lastPublish = 0L
            var windowAt = SystemClock.elapsedRealtime()
            var windowFrom = done
            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val now = SystemClock.elapsedRealtime()
                        // A throttled route can dribble a byte at a time and never let
                        // read() time out, so progress is judged in windows, not per read.
                        if (now - windowAt >= STALL_MS) {
                            if (done - windowFrom < STALL_BYTES) {
                                throw IllegalStateException("stalled at " + done + " bytes")
                            }
                            windowAt = now
                            windowFrom = done
                        }
                        if (total > 0L) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != shown && now - lastPublish >= 1_000L) {
                                shown = percent
                                lastPublish = now
                                _state.value = State.Downloading(percent)
                            }
                        }
                    }
                }
            }
            // The tail of a fast download never crosses the one-second gate:
            // publish the final percent (or 0 for an unknown length) once here.
            if (total > 0L) {
                _state.value = State.Downloading((done * 100 / total).toInt().coerceIn(0, 100))
            } else {
                _state.value = State.Downloading(0)
            }
            if (total > 0L && done != total) {
                throw IllegalStateException("got " + done + " of " + total + " bytes")
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Hands the APK to the system installer. When this app lacks the "install
     * unknown apps" grant, [State.NeedsPermission] is reported instead so the
     * screen can send the user to that one setting page - never to a browser.
     */
    fun install(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _state.value = State.NeedsPermission
            return
        }
        try {
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (t: Throwable) {
            Toast.makeText(context, R.string.update_install_failed, Toast.LENGTH_LONG).show()
        }
    }

    /** Opens the per-app "install unknown apps" page for this app. */
    fun requestInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                .setData(Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (t: Throwable) {
            Toast.makeText(context, R.string.update_install_failed, Toast.LENGTH_LONG).show()
        }
    }

    /** The APK's package info when it parses as this package, else null. */
    private fun verify(context: Context, file: File): android.content.pm.PackageInfo? {
        if (!file.isFile) return null
        val flags = PackageManager.GET_ACTIVITIES
        val info = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(file.path, flags)
        }.getOrNull() ?: return null
        return info.takeIf { it.packageName == context.packageName }
    }

    /** True when [remote] names a higher dotted version than [local]. */
    fun isNewer(remote: String, local: String): Boolean {
        val a = numbers(remote)
        val b = numbers(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun numbers(version: String): List<Int> =
        version.split('.', '-', '+', '_').mapNotNull { it.trim().toIntOrNull() }
}
