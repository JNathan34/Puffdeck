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
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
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

internal data class UpdateOffer(
    val release: Release,
    val ready: Boolean = false,
    val progress: Float? = null,
    val failed: Boolean = false,
)

internal enum class Check { Foreground, Scheduled, Manual }

internal val Updates = UpdateManager()

internal class UpdateManager(clientFactory: () -> OkHttpClient = {
    OkHttpClient.Builder().followSslRedirects(false).build()
}) {
    private val api = "https://api.github.com/repos/JNathan34/Simply-Sound/releases/latest"
    private val client by lazy(clientFactory)
    private val lock = Mutex()
    val status = MutableStateFlow("")
    val offer = MutableStateFlow<UpdateOffer?>(null)
    val busy = MutableStateFlow(false)
    val automatic = MutableStateFlow(true)
    val dismissed = MutableStateFlow(0)
    @Volatile private var visible = false

    fun preferences(context: Context) = context.getSharedPreferences("puffdeck_updates", Context.MODE_PRIVATE)
    fun file(context: Context, code: Int) = File(context.filesDir, "updates/Simply-Sound-$code.apk")

    // Process lifecycle tracks foreground visits across activity recreation and background playback.
    fun observe(context: Context, lifecycle: Lifecycle = ProcessLifecycleOwner.get().lifecycle) {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                visible = true
                if (!automatic.value) {
                    dismissed.value = offer.value?.release?.code ?: 0
                    return
                }
                dismissed.value = 0
                owner.lifecycleScope.launch { check(context, Check.Foreground) }
            }

            override fun onStop(owner: LifecycleOwner) {
                visible = false
            }
        })
    }

    private fun request(url: String) = Request.Builder().url(url)
        .header("User-Agent", "SimplySound/" + BuildConfig.VERSION_NAME)

    private fun latest(context: Context): Release? {
        val prefs = preferences(context)
        val cached = prefs.getString("latest", null)
        val request = request(api).header("Cache-Control", "no-cache")
        if (cached != null) prefs.getString("etag", null)?.let { request.header("If-None-Match", it) }
        val call = client.newCall(request.build())
        call.timeout().timeout(10, TimeUnit.SECONDS)
        return call.execute().use { response ->
            if (response.code == 304 && cached != null) {
                return@use parseRelease(JSONObject(cached), BuildConfig.VERSION_CODE)
            }
            if (!response.isSuccessful) throw IOException("HTTP " + response.code)
            val json = JSONObject(response.body.string())
            val release = parseRelease(json, BuildConfig.VERSION_CODE)
            // Keep only the fields needed to validate the release again after an upgrade.
            val metadata = JSONObject(json, arrayOf("draft", "prerelease", "tag_name", "assets"))
            prefs.edit().putString("latest", metadata.toString()).putString("etag", response.header("ETag")).apply()
            release
        }
    }

    suspend fun check(context: Context, mode: Check): Boolean = withContext(Dispatchers.IO) {
        // Joining an app visit to an in-flight check should never queue a second network request.
        if (mode == Check.Foreground) {
            if (!lock.tryLock()) return@withContext true
        } else lock.lock()
        try {
            if (mode != Check.Manual && !automatic.value) return@withContext true
            busy.value = true
            if (mode == Check.Manual) {
                status.value = "Checking GitHub…"
                dismissed.value = 0
            }
            try {
                if (mode == Check.Foreground && offer.value == null) restore(context)
                val release = latest(context)
                ensureActive()
                if (mode != Check.Manual && !automatic.value) return@withContext true
                if (release == null) {
                    offer.value = null
                    preferences(context).edit().remove("release").apply()
                    status.value = "Simply Sound is up to date"
                    file(context, 0).parentFile?.listFiles()?.forEach { it.delete() }
                    return@withContext true
                }
                val apk = file(context, release.code)
                val ready = valid(context, apk, release)
                offer.value = UpdateOffer(release, ready = ready)
                status.value = "Version " + release.version + if (ready) " is ready" else " is available"
                if (mode == Check.Foreground) return@withContext true
                if (!ready) fetch(context, release)
                if (mode == Check.Scheduled && automatic.value && !visible && Build.VERSION.SDK_INT >= 31 &&
                    context.packageManager.canRequestPackageInstalls() &&
                    !context.getSystemService(AudioManager::class.java).isMusicActive
                ) {
                    runCatching { install(context, apk) }
                }
                true
            } catch (failure: Exception) {
                ensureActive()
                if (mode == Check.Manual && offer.value?.failed != true) {
                    status.value = "Couldn’t verify the GitHub release. Try again later."
                }
                false
            } finally {
                busy.value = false
            }
        } finally {
            lock.unlock()
        }
    }

    suspend fun download(context: Context, release: Release) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (offer.value?.release != release || offer.value?.ready == true) return@withLock
            busy.value = true
            try {
                fetch(context, release)
            } catch (failure: Exception) {
                ensureActive() // fetch already published a retry action
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun fetch(context: Context, release: Release) {
        val apk = file(context, release.code)
        val temp = File(apk.parentFile, "download.part.apk")
        status.value = "Downloading " + release.version + "…"
        offer.value = UpdateOffer(release, progress = 0f)
        try {
            apk.parentFile!!.mkdirs()
            client.newCall(request(release.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP " + response.code)
                response.body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(65536)
                        var count = 0L
                        var percent = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            count += read
                            require(count <= release.size)
                            output.write(buffer, 0, read)
                            if (count * 100 / release.size > percent) {
                                percent = count * 100 / release.size
                                offer.value = UpdateOffer(release, progress = percent / 100f)
                            }
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            require(valid(context, temp, release))
            check(temp.renameTo(apk))
            val prefs = preferences(context)
            prefs.edit().putString("release", prefs.getString("latest", null)).apply()
            offer.value = UpdateOffer(release, ready = true)
            status.value = "Version " + release.version + " is ready"
        } catch (failure: Exception) {
            offer.value = UpdateOffer(release, failed = true)
            status.value = "Couldn’t download and verify the update. Try again."
            throw failure
        } finally {
            temp.delete()
        }
    }

    private fun restore(context: Context) {
        val prefs = preferences(context)
        val saved = prefs.getString("release", null) ?: return
        val release = runCatching { parseRelease(JSONObject(saved), BuildConfig.VERSION_CODE) }.getOrNull()
        if (release != null && valid(context, file(context, release.code), release)) {
            offer.value = UpdateOffer(release, ready = true)
        } else {
            prefs.edit().remove("release").apply()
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
        if (Updates.check(applicationContext, Check.Scheduled)) return Result.success()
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
