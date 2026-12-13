package com.elixir.ai

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

object BackupManager {
    private val PREF_FILES = listOf(
        "muse_multi_accounts",
        "muse_multi_groups",
        "muse_multi_settings",
        "muse_floating_bar_prefs",
        "muse_multi_team",
        "nfd_agents",
        "nfd_prefs",
        // v0.4.5: prefs Elixir sendiri — dulu tidak ikut backup,
        // jadi restore kehilangan server/tampilan/gelar/reaksi.
        "elixir_server",
        "elixir_auto_approve",
        "elixir_tampilan",
        "elixir_drawer",
        "elixir_titles",
        "elixir_reactions",
        "elixir_drafts",
        "elixir_group_read",
        "elixir_hidden_tasks",
        "elixir_scroll",
        "muse_multi_profile_photos",
        "muse_multi_usage"
    )

    fun exportTo(context: Context, uri: Uri): Boolean = runCatching {
        val root = JSONObject()
        root.put("app", "muse-multi")
        root.put("backupVersion", 1)
        val prefsJson = JSONObject()
        PREF_FILES.forEach { name ->
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val entries = JSONObject()
            prefs.all.forEach { (key, value) ->
                val entry = JSONObject()
                when (value) {
                    is String -> { entry.put("type", "string"); entry.put("value", value) }
                    is Boolean -> { entry.put("type", "boolean"); entry.put("value", value) }
                    is Int -> { entry.put("type", "int"); entry.put("value", value) }
                    is Long -> { entry.put("type", "long"); entry.put("value", value) }
                    is Float -> { entry.put("type", "float"); entry.put("value", value.toDouble()) }
                    is Set<*> -> {
                        entry.put("type", "stringSet")
                        entry.put("value", JSONArray(value.map { it.toString() }))
                    }
                    else -> return@forEach
                }
                entries.put(key, entry)
            }
            prefsJson.put(name, entries)
        }
        root.put("prefs", prefsJson)
        // v0.3.49 (Bos): sesi login WebView ikut backup (cookie).
        runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            val cookies = JSONObject()
            listOf("https://muse.ai", "https://www.muse.ai").forEach { url ->
                cm.getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookies.put(url, it) }
            }
            if (cookies.length() > 0) root.put("webCookies", cookies)
        }
        // v0.3.6 (Bos): gambar wallpaper ikut backup (base64).
        val wallpaper = java.io.File(context.filesDir, "elixir_wallpaper.jpg")
        if (wallpaper.exists()) {
            root.put(
                "wallpaperJpegBase64",
                android.util.Base64.encodeToString(
                    wallpaper.readBytes(), android.util.Base64.NO_WRAP,
                ),
            )
        }
        // v0.3.50 (Bos): file sesi WebView (Cookies + Local Storage
        // tiap profil) ikut backup sebagai zip base64.
        runCatching { android.webkit.CookieManager.getInstance().flush() }
        runCatching {
            val baos = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(baos).use { zip ->
                val dataDir = context.dataDir
                dataDir.listFiles()?.filter {
                    it.isDirectory && it.name.startsWith("app_webview")
                }?.forEach { dir ->
                    dir.walkTopDown().filter { f ->
                        f.isFile && !f.path.contains("Cache") && !f.name.endsWith("-journal")
                    }.forEach { f ->
                        val rel = f.relativeTo(dataDir).path
                        zip.putNextEntry(java.util.zip.ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            if (baos.size() > 22) root.put(
                "webSessionZipBase64",
                android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP),
            )
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(root.toString(2).toByteArray(Charsets.UTF_8))
        } ?: return false
        true
    }.getOrDefault(false)

    fun importFrom(context: Context, uri: Uri): Boolean = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: return false
        val root = JSONObject(text)
        if (root.optString("app") != "muse-multi") return false
        val prefsJson = root.optJSONObject("prefs") ?: return false
        PREF_FILES.forEach { name ->
            if (!prefsJson.has(name)) return@forEach
            val entries = prefsJson.optJSONObject(name) ?: return@forEach
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            editor.clear()
            entries.keys().forEach { key ->
                val entry = entries.optJSONObject(key) ?: return@forEach
                when (entry.optString("type")) {
                    "string" -> editor.putString(key, entry.optString("value"))
                    "boolean" -> editor.putBoolean(key, entry.optBoolean("value"))
                    "int" -> editor.putInt(key, entry.optInt("value"))
                    "long" -> editor.putLong(key, entry.optLong("value"))
                    "float" -> editor.putFloat(key, entry.optDouble("value").toFloat())
                    "stringSet" -> {
                        val arr = entry.optJSONArray("value") ?: JSONArray()
                        val set = mutableSetOf<String>()
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                        editor.putStringSet(key, set)
                    }
                }
            }
            // v0.4.5: commit() sinkron. Dulu apply() (async) lalu
            // proses langsung exit(0) untuk restart — prefs hasil
            // restore hilang sebelum sempat tertulis ke disk.
            if (!editor.commit()) return false
        }
        // v0.3.6 (Bos): wallpaper dari backup dipulihkan +
        // langsung dimuat ulang tanpa restart app.
        // v0.3.49 (Bos): cookie sesi dipulihkan.
        runCatching {
            val cookies = root.optJSONObject("webCookies")
            if (cookies != null) {
                val cm = android.webkit.CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cookies.keys().forEach { url ->
                    cookies.optString(url).split(";").forEach { part ->
                        val c = part.trim()
                        if (c.isNotEmpty()) cm.setCookie(url, c)
                    }
                }
                cm.flush()
            }
        }
        // v0.3.50 (Bos): file sesi WebView dipulihkan.
        runCatching {
            val zipB64 = root.optString("webSessionZipBase64", "")
            if (zipB64.isNotBlank()) {
                val bytes = android.util.Base64.decode(zipB64, android.util.Base64.DEFAULT)
                java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (entry.isDirectory) { entry = zip.nextEntry; continue }
                        val target = java.io.File(context.dataDir, entry.name)
                        if (target.canonicalPath.startsWith(context.dataDir.canonicalPath)) {
                            target.parentFile?.mkdirs()
                            target.writeBytes(zip.readBytes())
                        }
                        entry = zip.nextEntry
                    }
                }
            }
        }
        val wallpaperB64 = root.optString("wallpaperJpegBase64", "")
        if (wallpaperB64.isNotBlank()) {
            runCatching {
                java.io.File(context.filesDir, "elixir_wallpaper.jpg")
                    .writeBytes(android.util.Base64.decode(wallpaperB64, android.util.Base64.DEFAULT))
                com.elixir.ai.ui.CustomWallpaper.reload(context)
            }
        }
        true
    }.getOrDefault(false)
}
