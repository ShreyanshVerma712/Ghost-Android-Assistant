package com.ghost.assistant.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class InstalledApp(
    val label: String,
    val packageName: String,
    val activityName: String,
    val normalizedLabel: String = label.lowercase(Locale.ROOT).trim()
)

object AppMatcher {
    private val aliases: Map<String, List<String>> = mapOf(
        "browser" to listOf("chrome", "firefox", "brave", "edge", "opera", "samsung internet"),
        "web" to listOf("chrome", "firefox", "brave", "edge", "browser"),
        "internet" to listOf("chrome", "samsung internet", "firefox", "brave"),
        "mail" to listOf("gmail", "outlook", "email", "mail"),
        "email" to listOf("gmail", "outlook", "email", "mail"),
        "files" to listOf("files", "my files", "downloads", "file manager"),
        "downloads" to listOf("files", "downloads", "my files", "file manager"),
        "video" to listOf("youtube", "netflix", "prime video", "vlc"),
        "music" to listOf("spotify", "youtube music", "apple music", "music"),
        "store" to listOf("play store", "google play"),
        "playstore" to listOf("play store", "google play"),
        "photos" to listOf("photos", "gallery"),
        "gallery" to listOf("gallery", "photos"),
        "messages" to listOf("messages", "sms", "whatsapp"),
        "chat" to listOf("whatsapp", "telegram", "messages", "discord"),
        "preferences" to listOf("settings"),
        "system settings" to listOf("settings")
    )

    fun score(app: InstalledApp, rawQuery: String): Int {
        val query = rawQuery.lowercase(Locale.ROOT).trim()
        if (query.isEmpty()) return 0
        val label = app.normalizedLabel
        val pkg = app.packageName.lowercase(Locale.ROOT)

        if (pkg == query) return 120
        if (label == query) return 110
        if (label.startsWith(query)) return 95
        if (label.split(" ", "-", "_").any { it == query }) return 90
        if (label.contains(query)) return 80
        if (pkg.contains(query)) return 70

        val expanded = aliases[query].orEmpty()
        expanded.forEachIndexed { idx, alias ->
            if (label == alias) return 88 - idx
            if (label.contains(alias)) return 72 - idx
        }

        // Token overlap
        val queryTokens = query.split(" ", "-", "_").filter { it.length >= 2 }
        if (queryTokens.isNotEmpty()) {
            val hits = queryTokens.count { token -> label.contains(token) || pkg.contains(token) }
            if (hits > 0) {
                return (hits * 60) / queryTokens.size
            }
        }

        // Lightweight Levenshtein fallback for short typos
        if (query.length in 3..20 && label.length <= 28) {
            val dist = levenshtein(query, label)
            val maxAllowed = if (query.length <= 5) 1 else 2
            if (dist <= maxAllowed) {
                return 65 - dist * 10
            }
        }
        return 0
    }

    fun search(apps: List<InstalledApp>, query: String, limit: Int = 8): List<InstalledApp> {
        if (query.isBlank()) return apps.take(limit)
        return apps.mapNotNull { app ->
            val s = score(app, query)
            if (s > 0) app to s else null
        }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost
                )
            }
            for (j in prev.indices) prev[j] = curr[j]
        }
        return prev[b.length]
    }
}

/**
 * Discovers installed launchable apps, keeps a searchable cache updated when
 * packages change, and launches applications via standard Android intents.
 */
class AppRegistry(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            refresh()
        }
    }

    init {
        refresh()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(packageReceiver, filter)
        }
    }

    @Synchronized
    fun refresh(): List<InstalledApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        val discovered = resolved.mapNotNull { info ->
            val act = info.activityInfo ?: return@mapNotNull null
            val pkg = act.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = runCatching { info.loadLabel(packageManager)?.toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: pkg
            InstalledApp(
                label = label,
                packageName = pkg,
                activityName = act.name.orEmpty()
            )
        }
            .distinctBy { it.packageName }
            .sortedBy { it.normalizedLabel }

        _apps.value = discovered
        return discovered
    }

    fun findBestMatch(query: String): InstalledApp? {
        val list = _apps.value.ifEmpty { refresh() }
        return AppMatcher.search(list, query, limit = 1).firstOrNull()
    }

    fun search(query: String, limit: Int = 8): List<InstalledApp> {
        val list = _apps.value.ifEmpty { refresh() }
        return AppMatcher.search(list, query, limit)
    }

    fun getAppLabel(packageName: String): String {
        if (packageName.isBlank()) return ""
        _apps.value.firstOrNull { it.packageName == packageName }?.let { return it.label }
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun launchApp(app: InstalledApp): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } ?: return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openUrl(url: String, preferredAppQuery: String? = null): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            preferredAppQuery?.takeIf { it.isNotBlank() }?.let { query ->
                findBestMatch(query)?.let { match ->
                    setPackage(match.packageName)
                }
            }
        }
        val startedPreferred = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (startedPreferred) return true
        // Fall back to default handler if preferred package couldn't handle URI.
        val fallback = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    fun formatForPrompt(instruction: String, maxApps: Int = 12): String {
        val list = _apps.value.ifEmpty { refresh() }
        val relevant = if (instruction.isNotBlank()) {
            instruction.split(Regex("[^A-Za-z0-9]+"))
                .filter { it.length >= 3 }
                .flatMap { search(it, limit = 3) }
                .distinctBy { it.packageName }
        } else {
            emptyList()
        }
        val combined = (relevant + list).distinctBy { it.packageName }.take(maxApps)
        return combined.joinToString("\n") { "- ${it.label} (${it.packageName})" }
    }
}
