package com.example.multispace.data.android

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.example.BuildConfig
import com.example.multispace.domain.model.SecurityStatus
import java.security.MessageDigest

class AndroidSecurityInspector(private val context: Context) {

  fun inspect(): SecurityStatus {
    val debugger = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
    val hasValidSignature = verifyOwnSigningCertificate()

    if (!hasValidSignature) {
      return SecurityStatus(
        isIntegrityValid = false,
        isDebuggerAttached = debugger,
        warningCode = "SIGNING_CERT_MISSING",
      )
    }
    if (debugger && !BuildConfig.DEBUG) {
      return SecurityStatus(
        isIntegrityValid = false,
        isDebuggerAttached = true,
        warningCode = "DEBUGGER_ATTACHED",
      )
    }
    return SecurityStatus(
      isIntegrityValid = true,
      isDebuggerAttached = debugger,
      warningCode = null,
    )
  }

  private fun verifyOwnSigningCertificate(): Boolean {
    return try {
      val pkgInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
          )
        } else {
          @Suppress("DEPRECATION")
          context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES,
          )
        }
      val signingInfo = pkgInfo.signingInfo ?: return false
      val certs = signingInfo.apkContentsSigners
      if (certs.isNullOrEmpty()) return false
      val digest = MessageDigest.getInstance("SHA-256").digest(certs[0].toByteArray())
      digest.size == 32
    } catch (_: RuntimeException) {
      false
    } catch (_: PackageManager.NameNotFoundException) {
      false
    }
  }
}
