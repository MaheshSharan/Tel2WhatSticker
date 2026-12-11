package com.maheshsharan.tel2what.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import java.io.File
import java.security.MessageDigest

/**
 * Verifies a downloaded APK against optional SHA-256 digest, package identity, anti-rollback
 * version code, and the installed app's own signing certificate before launching the installer.
 */
object ApkVerifier {

    @Suppress("DEPRECATION") // GET_SIGNING_CERTIFICATES works identically on API 30..36 without API 33 flag fork
    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        actualSha256: String,
        expectedSha256: String?
    ): Boolean {
        val fileValid = apkFile.exists() && apkFile.length() > 0L
        val hashValid = expectedSha256 == null || actualSha256.equals(expectedSha256, ignoreCase = true)
        if (!fileValid || !hashValid) return false

        val pm = context.packageManager
        val installed = runCatching {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull()
        val archive = runCatching {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull()

        return installed != null && archive != null && matchesInstalledApp(context.packageName, installed, archive)
    }

    private fun matchesInstalledApp(packageName: String, installed: PackageInfo, archive: PackageInfo): Boolean {
        if (archive.packageName != packageName || archive.longVersionCode < installed.longVersionCode) return false
        val trustedCerts = signerDigests(installed.signingInfo, includeHistory = true)
        val apkCerts = signerDigests(archive.signingInfo, includeHistory = false)
        return trustedCerts.isNotEmpty() && apkCerts.any { it in trustedCerts }
    }

    private fun signerDigests(info: SigningInfo?, includeHistory: Boolean): Set<String> {
        info ?: return emptySet()
        val signers = when {
            includeHistory && info.hasMultipleSigners() -> info.apkContentsSigners
            includeHistory && info.signingCertificateHistory != null -> info.signingCertificateHistory
            else -> info.apkContentsSigners
        } ?: return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return signers.map { sig -> digest.digest(sig.toByteArray()).toHex() }.toSet()
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
