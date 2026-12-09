package com.example.multispace.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.multispace.domain.gateway.TokenGateway
import com.example.multispace.domain.model.AdminToken
import com.example.multispace.domain.model.DomainError
import com.example.multispace.domain.model.TokenDuration
import com.example.multispace.domain.repository.DomainException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

class KeystoreTokenGateway(context: Context) : TokenGateway {

  private val tokenPrefs = context.getSharedPreferences("multispace_tokens", Context.MODE_PRIVATE)
  private val gatePrefs = context.getSharedPreferences("multispace_token_gates", Context.MODE_PRIVATE)

  override fun issueToken(
    packageName: String,
    duration: TokenDuration,
    nowMs: Long,
  ): Result<AdminToken> {
    return try {
      val tokenId = UUID.randomUUID().toString()
      val expiresAtMs = duration.millis?.let { nowMs + it }
      val sig = computeSignature(tokenId, packageName, nowMs, expiresAtMs)
      val pkgHash = sha256Hex(packageName).take(16)
      val signedPayload = "MS1.$tokenId.$pkgHash.${expiresAtMs ?: 0L}.$sig"
      val token =
        AdminToken(
          tokenId = tokenId,
          packageName = packageName,
          issuedAtMs = nowMs,
          expiresAtMs = expiresAtMs,
          signedPayload = signedPayload,
        )
      tokenPrefs.edit().putString(packageName, serialize(token, sig)).apply()
      Result.success(token)
    } catch (_: RuntimeException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    } catch (_: java.security.GeneralSecurityException) {
      Result.failure(DomainException(DomainError.SecurityDenied))
    }
  }

  override fun getToken(packageName: String): AdminToken? {
    val raw = tokenPrefs.getString(packageName, null) ?: return null
    return deserialize(packageName, raw)
  }

  override fun getAllTokens(): Map<String, AdminToken> {
    val result = LinkedHashMap<String, AdminToken>()
    for ((pkg, value) in tokenPrefs.all) {
      val raw = value as? String ?: continue
      deserialize(pkg, raw)?.let { result[pkg] = it }
    }
    return result
  }

  override fun revokeToken(packageName: String) {
    tokenPrefs.edit().remove(packageName).apply()
  }

  override fun verifyTokenSignature(token: AdminToken): Boolean {
    return try {
      val expectedSig = computeSignature(token.tokenId, token.packageName, token.issuedAtMs, token.expiresAtMs)
      val actualSig = token.signedPayload.substringAfterLast('.', "")
      MessageDigest.isEqual(
        expectedSig.toByteArray(Charsets.UTF_8),
        actualSig.toByteArray(Charsets.UTF_8),
      )
    } catch (_: RuntimeException) {
      false
    } catch (_: java.security.GeneralSecurityException) {
      false
    }
  }

  override fun isTokenGatingEnabled(packageName: String): Boolean {
    return gatePrefs.getBoolean(packageName, false)
  }

  override fun setTokenGatingEnabled(packageName: String, enabled: Boolean) {
    gatePrefs.edit().putBoolean(packageName, enabled).apply()
  }

  private fun computeSignature(
    tokenId: String,
    packageName: String,
    issuedAtMs: Long,
    expiresAtMs: Long?,
  ): String {
    val canonical = "$tokenId|${sha256Hex(packageName)}|$issuedAtMs|${expiresAtMs ?: -1L}"
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(getOrCreateHmacKey())
    val bytes = mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
  }

  private fun getOrCreateHmacKey(): SecretKey {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
      ).build()
    kg.init(spec)
    return kg.generateKey()
  }

  private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun serialize(token: AdminToken, sig: String): String {
    return "${token.tokenId}|${token.issuedAtMs}|${token.expiresAtMs ?: -1L}|$sig|${token.signedPayload}"
  }

  private fun deserialize(packageName: String, raw: String): AdminToken? {
    val parts = raw.split('|')
    if (parts.size != 5) return null
    val issuedAt = parts[1].toLongOrNull() ?: return null
    val expRaw = parts[2].toLongOrNull() ?: return null
    val expiresAt = if (expRaw < 0L) null else expRaw
    return AdminToken(
      tokenId = parts[0],
      packageName = packageName,
      issuedAtMs = issuedAt,
      expiresAtMs = expiresAt,
      signedPayload = parts[4],
    )
  }

  private companion object {
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val KEY_ALIAS = "multispace_token_hmac_key"
  }
}
