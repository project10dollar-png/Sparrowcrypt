package com.sparrowcrypt.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object SparrowcryptUpdater {
    private const val RELEASE_API = "https://api.github.com/repos/project10dollar-png/Sparrowcrypt/releases/latest"

    /** Checks the latest published debug release, downloads its APK, then opens Android's installer. */
    @Suppress("DEPRECATION")
    fun checkDownloadAndInstall(context: Context): String {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Sparrowcrypt-Android-Updater")
        }
        val release = try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("GitHub tidak dapat diperiksa (HTTP ${connection.responseCode}).")
            }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }

        val body = release.optString("body")
        val versionLine = Regex("(?m)^versionCode=(\\d+)\\s*$").find(body)
            ?: throw IllegalStateException("Rilis terbaru tidak memuat metadata versi APK.")
        val latestCode = versionLine.groupValues[1].toLong()
        val packageInfo = if (Build.VERSION.SDK_INT >= 28) context.packageManager.getPackageInfo(context.packageName, 0)
            else context.packageManager.getPackageInfo(context.packageName, 0)
        val currentCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else @Suppress("DEPRECATION") packageInfo.versionCode.toLong()
        if (latestCode <= currentCode) return "Sparrowcrypt sudah versi terbaru (versi $currentCode)."

        val assets = release.optJSONArray("assets") ?: throw IllegalStateException("APK tidak ditemukan pada GitHub Release.")
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name") == "sparrowcrypt-debug.apk") apkUrl = asset.optString("browser_download_url")
        }
        val downloadUrl = apkUrl ?: throw IllegalStateException("File APK tidak ditemukan pada rilis terbaru.")
        val apk = File(context.cacheDir, "sparrowcrypt-update.apk")
        val download = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 60000
            instanceFollowRedirects = true
        }
        try {
            if (download.responseCode !in 200..299) throw IllegalStateException("Unduhan APK gagal (HTTP ${download.responseCode}).")
            download.inputStream.use { input -> apk.outputStream().use { output -> input.copyTo(output) } }
        } finally { download.disconnect() }
        if (!apk.isFile || apk.length() < 1024) throw IllegalStateException("File APK hasil unduhan tidak valid.")

        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return "APK sudah diunduh. Izinkan pemasangan dari Sparrowcrypt, lalu tekan Periksa pembaruan lagi."
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apk)
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(install)
        return "APK versi $latestCode berhasil diunduh. Selesaikan pemasangan melalui dialog Android."
    }
}
