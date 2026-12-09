package com.example.multispace.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.multispace.domain.gateway.AdminAuthGateway
import com.example.multispace.domain.gateway.Clock
import com.example.multispace.domain.model.AdminVerifyResult
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.repository.DomainException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

class KeystoreAdminAuthGateway(
  context: Context,
  private val clock: Clock,
) : AdminAuthGateway {

  private val prefs = context.getSharedPreferences("multispace_admin_auth", Context.MODE_PRIVATE)
  private val random = SecureRandom()

  override fun isAdminConfigured(): Boolean {
    return !prefs.getString(KEY_BLOB, null).isNullOrBlank()
  }

  override fun setupAdminPin(pin: String): Result<Unit> {
    if (pin.length < MIN_PIN_LENGTH) {
      return Result.failure(DomainException(DomainError.InvalidInput("pin")))
    }
    return persistPin(pin)
  }

  override fun verifyAdminPin(pin: String): AdminVerifyResult {
    val now = clock.nowMillis()
    val lockUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
    if (now < lockUntil) {
      val remaining = ((lockUntil - now) / 1000L).coerceAtLeast(1L)
      return AdminVerifyResult.LockedOut(remaining)
    }

    val blob = prefs.getString(KEY_BLOB, null) ?: return AdminVerifyResult.WrongPin
    val stored = decryptHashBlob(blob) ?: return AdminVerifyResult.WrongPin
    val candidate = pbkdf2(pin, stored.salt)

    return if (MessageDigest.isEqual(candidate, stored.hash)) {
      prefs.edit().putInt(KEY_FAILED_COUNT, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
      AdminVerifyResult.Success
    } else {
      val failed = prefs.getInt(KEY_FAILED_COUNT, 0) + 1
      val editor = prefs.edit().putInt(KEY_FAILED_COUNT, failed)
      if (failed >= MAX_FAILED_ATTEMPTS) {
        val lockoutMs = 30_000L
        editor.putLong(KEY_LOCKOUT_UNTIL, now + lockoutMs).putInt(KEY_FAILED_COUNT, 0).apply()
        AdminVerifyResult.LockedOut(30L)
      } else {
        editor.apply()
        AdminVerifyResult.WrongPin
      }
    }
  }

  override fun changeAdminPin(currentPin: String, newPin: String): Result<Unit> {
    if (newPin.length < MIN_PIN_LENGTH) {
      return Result.failure(DomainException(DomainError.InvalidInput("newPin")))
    }
    return when (verifyAdminPin(currentPin)) {
      is AdminVerifyResult.Success -> persistPin(newPin)
      is AdminVerifyResult.WrongPin,
      is AdminVerifyResult.LockedOut -> Result.failure(DomainException(DomainError.SecurityDenied))
    }
  }

  private fun persistPin(pin: String): Result<Unit> {
    return try {
      val salt = ByteArray(16).also { random.nextBytes(it) }
      val hash = pbkdf2(pin, salt)
      val payload = "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(hash, Base64.NO_WRAP)}"
      val encrypted = encryptBlob(payload.toByteArray(Charsets.UTF_8))
      prefs
        .edit()
        .putString(KEY_BLOB, encrypted)
        .putInt(KEY_FAILED_COUNT, 0)
        .putLong(KEY_LOCKOUT_UNTIL, 0L)
        .apply()
      Result.success(Unit)
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: java.security.GeneralSecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    }
  }

  private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
    return try {
      factory.generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  private fun getOrCreateWrapKey(): SecretKey {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    kg.init(spec)
    return kg.generateKey()
  }

  private fun encryptBlob(plain: ByteArray): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrapKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plain)
    return "${Base64.encodeToString(iv, Base64.NO_WRAP)}.${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
  }

  private fun decryptHashBlob(encoded: String): StoredCredential? {
    val parts = encoded.split('.')
    if (parts.size != 2) return null
    return try {
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateWrapKey(), GCMParameterSpec(128, iv))
      val plain = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
      val segs = plain.split(':')
      if (segs.size != 2) return null
      StoredCredential(
        salt = Base64.decode(segs[0], Base64.NO_WRAP),
        hash = Base64.decode(segs[1], Base64.NO_WRAP),
      )
    } catch (_: RuntimeException) {
      null
    } catch (_: java.security.GeneralSecurityException) {
      null
    }
  }

  private class StoredCredential(val salt: ByteArray, val hash: ByteArray)

  private companion object {
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val KEY_ALIAS = "multispace_admin_wrap_key"
    const val KEY_BLOB = "admin_blob"
    const val KEY_FAILED_COUNT = "failed_count"
    const val KEY_LOCKOUT_UNTIL = "lockout_until"
    const val MIN_PIN_LENGTH = 6
    const val MAX_FAILED_ATTEMPTS = 5
  }
}
