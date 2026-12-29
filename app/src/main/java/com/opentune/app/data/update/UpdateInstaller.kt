package com.opentune.app.data.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** What Android knows about an app file, and its installer. */
internal interface UpdateInstaller {
    /** Whether [file] is a newer Melofy, signed by whoever signed this one. */
    fun accepts(file: File): Boolean

    /** Whether the user has let Melofy install apps. */
    fun isAllowed(): Boolean

    /** Opens Android's installer with [file]. False if there is none. */
    fun open(file: File): Boolean
}

/**
 * Android's own installer does the installing: it asks once whether Melofy may bring updates at all,
 * asks to confirm each one, refuses a file signed by anybody else, and offers to open Melofy again.
 */
internal class AndroidUpdateInstaller @Inject constructor(@param:ApplicationContext private val context: Context) : UpdateInstaller {

    override fun accepts(file: File): Boolean {
        val packages = context.packageManager
        val new = packages.getPackageArchiveInfo(file.path, SIGNATURES) ?: return false
        val own = packages.getPackageInfo(context.packageName, SIGNATURES)
        if (new.packageName != own.packageName) return false
        if (PackageInfoCompat.getLongVersionCode(new) <= PackageInfoCompat.getLongVersionCode(own)) return false
        // Some Android versions don't read the signature of a file; the installer then still checks it.
        val signers = new.signers()
        return signers.isEmpty() || signers == own.signers()
    }

    override fun isAllowed(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun open(file: File): Boolean {
        val address = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(address, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.signers(): Set<Signature> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) signingInfo?.apkContentsSigners else signatures)?.toSet().orEmpty()

    private companion object {
        @Suppress("DEPRECATION")
        val SIGNATURES = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    }
}
