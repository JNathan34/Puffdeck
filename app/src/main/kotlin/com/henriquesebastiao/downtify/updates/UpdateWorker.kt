package com.henriquesebastiao.downtify.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.henriquesebastiao.downtify.BuildConfig
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class Release(val code: Int, val version: String, val url: String, val size: Long, val digest: String)

internal fun parseRelease(json: JSONObject, installed: Int): Release? {
    if (json.getBoolean("draft") || json.getBoolean("prerelease")) return null
    val tag = json.getString("tag_name")
    require(Regex("v[0-9]+[.][0-9]+[.][0-9]+").matches(tag))
    val assets = json.getJSONArray("assets")
    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.single {
        it.optString("name").matches(Regex("Simply-Sound-[0-9]+[.]apk"))
    }
    val name = apk.getString("name")
    val code = name.removePrefix("Simply-Sound-").removeSuffix(".apk").toInt()
    if (code <= installed) return null
    val url = "https://github.com/JNathan34/Simply-Sound/releases/download/$tag/$name"
    require(apk.getString("browser_download_url") == url)
    val size = apk.getLong("size")
    require(size in 1..250_000_000L)
    val digest = apk.getString("digest")
    require(Regex("sha256:[a-f0-9]{64}").matches(digest))
    return Release(code, tag.drop(1), url, size, digest.substringAfter(':'))
}

internal object Updates {
    private const val API = "https://api.github.com/repos/JNathan34/Simply-Sound/releases/latest"
    private val client by lazy { OkHttpClient.Builder().followSslRedirects(false).build() }
    private val lock = Mutex()
    val status = MutableStateFlow("")
    val ready = MutableStateFlow<Release?>(null)
    val busy = MutableStateFlow(false)
    val automatic = MutableStateFlow(true)

    fun preferences(context: Context) = context.getSharedPreferences("puffdeck_updates", Context.MODE_PRIVATE)
    fun file(context: Context, code: Int) = File(context.filesDir, "updates/Simply-Sound-$code.apk")

    private fun request(url: String) = client.newCall(
        Request.Builder().url(url).header("User-Agent", "SimplySound/" + BuildConfig.VERSION_NAME).build(),
    ).execute().also {
        if (!it.isSuccessful) {
            it.close()
            throw IOException("HTTP " + it.code)
        }
    }

    suspend fun check(context: Context, manual: Boolean): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!manual && !automatic.value) return@withLock true
            busy.value = true
            status.value = "Checking GitHub…"
            try {
                val data = request(API).use { JSONObject(it.body.string()) }
                val release = parseRelease(data, BuildConfig.VERSION_CODE)
                if (release == null) {
                    ready.value = null
                    preferences(context).edit().remove("release").apply()
                    status.value = "Simply Sound is up to date"
                    file(context, 0).parentFile?.listFiles()?.forEach { it.delete() }
                    return@withLock true
                }
                val apk = file(context, release.code)
                if (!valid(context, apk, release)) {
                    status.value = "Downloading " + release.version + "…"
                    apk.parentFile!!.mkdirs()
                    val temp = File(apk.parentFile, "download.part.apk")
                    try {
                        request(release.url).use { response ->
                            response.body.byteStream().use { input ->
                                temp.outputStream().use { output ->
                                    val buffer = ByteArray(65536)
                                    var count = 0L
                                    while (true) {
                                        ensureActive()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        count += read
                                        require(count <= release.size)
                                        output.write(buffer, 0, read)
                                    }
                                }
                            }
                        }
                        require(valid(context, temp, release))
                        check(temp.renameTo(apk))
                    } finally {
                        temp.delete()
                    }
                }
                ensureActive()
                if (!manual && !automatic.value) return@withLock true
                preferences(context).edit().putString("release", data.toString()).apply()
                ready.value = release
                status.value = "Version " + release.version + " is ready"
                if (!manual && Build.VERSION.SDK_INT >= 31 && context.packageManager.canRequestPackageInstalls() &&
                    !context.getSystemService(AudioManager::class.java).isMusicActive
                ) {
                    runCatching { install(context, apk) }
                }
                true
            } catch (failure: Exception) {
                ensureActive()
                status.value = "Couldn’t verify the GitHub release. Try again later."
                false
            } finally {
                busy.value = false
            }
        }
    }

    suspend fun restore(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            val prefs = preferences(context)
            val saved = prefs.getString("release", null) ?: return@withLock
            val release = runCatching { parseRelease(JSONObject(saved), BuildConfig.VERSION_CODE) }.getOrNull()
            if (release != null && valid(context, file(context, release.code), release)) {
                ready.value = release
            } else {
                prefs.edit().remove("release").apply()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun valid(context: Context, apk: File, release: Release): Boolean {
        if (!apk.isFile || apk.length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        apk.inputStream().buffered().use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != release.digest) return false
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        val installed = pm.getPackageInfo(context.packageName, flags)
        fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners.orEmpty().toSet()
        } else {
            info.signatures.orEmpty().toSet()
        }
        return archive.packageName == context.packageName && archive.versionName == release.version &&
            PackageInfoCompat.getLongVersionCode(archive) == release.code.toLong() &&
            release.code > PackageInfoCompat.getLongVersionCode(installed) &&
            signers(installed).isNotEmpty() && signers(installed) == signers(archive)
    }

    @androidx.annotation.RequiresApi(31)
    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val callback = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallResult::class.java), PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
        } catch (failure: Exception) {
            installer.abandonSession(id)
            throw failure
        }
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            // Defer confirmation to the visible app and the verified, private APK.
            if (id >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (Updates.check(applicationContext, false)) return Result.success()
        return if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        fun schedule(context: Context) {
            val work = WorkManager.getInstance(context)
            Updates.automatic.value = Updates.preferences(context).getBoolean("auto", true)
            if (!Updates.automatic.value) {
                work.cancelUniqueWork("puffdeck-updates")
                return
            }
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
            work.enqueueUniquePeriodicWork(
                "puffdeck-updates", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS).setConstraints(constraints).build(),
            )
        }
    }
}
