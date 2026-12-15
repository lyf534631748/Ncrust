package com.takahashirinta.ncrust.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest

/**
 * APK 元数据读取（minSdk 33+ 直接使用 Android 13 PackageInfoFlags 与 SigningInfo API）。
 */
internal object ApkArchive {

    data class Meta(
        val packageName: String,
        val versionCode: Long,
        val signerDigests: Set<String>
    )

    fun read(context: Context, apkFile: File): Meta? {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(
            apkFile.absolutePath,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        ) ?: return null
        return Meta(
            packageName = info.packageName ?: return null,
            versionCode = info.longVersionCode,
            signerDigests = signingDigests(info)
        )
    }

    fun installedSigners(context: Context): Set<String> {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        }.getOrNull() ?: return emptySet()
        return signingDigests(info)
    }

    private fun signingDigests(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val sigs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        val bytes = sigs?.map { it.toByteArray() } ?: return emptySet()
        return bytes.map(::sha256Hex).toSet()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b.toInt() and 0xff))
        }
    }
}
