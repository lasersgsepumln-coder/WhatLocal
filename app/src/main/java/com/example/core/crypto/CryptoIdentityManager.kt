package com.example.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Manages the device's local ECDSA P-256 identity certificate and TLS contexts.
 * The PKCS12 password is randomly generated and sealed inside Android Keystore AES-GCM.
 */
class CryptoIdentityManager(private val context: Context) {

    private val keystoreFile = File(context.filesDir, "whatlocal_identity.p12")
    private val prefs = context.getSharedPreferences("whatlocal_crypto_meta", Context.MODE_PRIVATE)
    private val alias = "whatlocal_device_key"
    private val masterKeyAlias = "whatlocal_master_aes"

    @Volatile
    private var cachedKeyStore: KeyStore? = null

    @Volatile
    var localFingerprint: String = ""
        private set

    fun initialize(deviceId: String): String {
        val ks = loadOrCreateKeyStore(deviceId)
        cachedKeyStore = ks
        val cert = ks.getCertificate(alias) as X509Certificate
        localFingerprint = computeFingerprint(cert)
        return localFingerprint
    }

    fun getShortFingerprint(): String = localFingerprint.replace(":", "").take(16)

    fun createServerSslContext(deviceId: String): SSLContext {
        val ks = cachedKeyStore ?: loadOrCreateKeyStore(deviceId).also { cachedKeyStore = it }
        val password = getOrCreateStorePassword()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, password)

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, arrayOf(trustAllPeerCertsForFingerprintPinning()), SecureRandom())
        return sslContext
    }

    fun createClientSslContext(deviceId: String): SSLContext {
        val ks = cachedKeyStore ?: loadOrCreateKeyStore(deviceId).also { cachedKeyStore = it }
        val password = getOrCreateStorePassword()
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, password)

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, arrayOf(trustAllPeerCertsForFingerprintPinning()), SecureRandom())
        return sslContext
    }

    fun extractPeerFingerprint(socket: SSLSocket): String {
        val certs = runCatching { socket.session.peerCertificates }.getOrNull() ?: return ""
        val leaf = certs.firstOrNull() as? X509Certificate ?: return ""
        return computeFingerprint(leaf)
    }

    private fun trustAllPeerCertsForFingerprintPinning(): X509TrustManager {
        // WhatLocal is decentralized with no external CA; identity is authenticated
        // via explicit SHA-256 certificate fingerprint pinning after user approval/QR scan.
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                require(!chain.isNullOrEmpty()) { "Missing peer certificate" }
                chain[0].checkValidity()
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                require(!chain.isNullOrEmpty()) { "Missing peer certificate" }
                chain[0].checkValidity()
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
    }

    private fun loadOrCreateKeyStore(deviceId: String): KeyStore {
        val password = getOrCreateStorePassword()
        val ks = KeyStore.getInstance("PKCS12")
        if (keystoreFile.exists()) {
            val loaded = runCatching {
                keystoreFile.inputStream().use { ks.load(it, password) }
                ks.containsAlias(alias)
            }.getOrDefault(false)
            if (loaded) return ks
        }

        // Generate fresh ECDSA P-256 key pair and self-signed X.509v3 certificate
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()
        val serial = BigInteger(128, SecureRandom())
        val cn = "WhatLocal-${deviceId.take(12)}"
        val cert = SelfSignedCertGenerator.generate(keyPair, cn, serial)

        ks.load(null, null)
        ks.setKeyEntry(alias, keyPair.private, password, arrayOf<Certificate>(cert))
        keystoreFile.outputStream().use { ks.store(it, password) }
        return ks
    }

    private fun getOrCreateStorePassword(): CharArray {
        val encryptedB64 = prefs.getString("enc_pw", null)
        val ivB64 = prefs.getString("enc_iv", null)
        if (encryptedB64 != null && ivB64 != null) {
            val decrypted = runCatching { decryptWithAndroidKeyStore(encryptedB64, ivB64) }.getOrNull()
            if (!decrypted.isNullOrEmpty()) return decrypted.toCharArray()
        }

        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)
        val password = Base64.encodeToString(randomBytes, Base64.NO_WRAP)
        val (enc, iv) = encryptWithAndroidKeyStore(password)
        prefs.edit().putString("enc_pw", enc).putString("enc_iv", iv).apply()
        return password.toCharArray()
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val aks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = aks.getKey(masterKeyAlias, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            masterKeyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encryptWithAndroidKeyStore(plainText: String): Pair<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun decryptWithAndroidKeyStore(encB64: String, ivB64: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), spec)
        val decoded = cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP))
        return String(decoded, Charsets.UTF_8)
    }

    companion object {
        fun computeFingerprint(cert: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return digest.joinToString(":") { "%02X".format(it) }
        }

        fun formatShortFingerprint(full: String): String {
            val clean = full.replace(":", "")
            return if (clean.length >= 16) {
                clean.take(16).chunked(4).joinToString(" ")
            } else {
                clean.ifBlank { "Sin huella" }
            }
        }
    }
}
