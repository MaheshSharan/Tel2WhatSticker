package com.maheshsharan.tel2what.data.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Hardware-backed per-device ECDSA P-256 client identity and request signer.
 *
 * Registration (/v1/auth/register) is signed once using the native app key so
 * the proxy issues a short-lived HMAC-signed device cert bound to this device's
 * Android Keystore public key. All sticker requests are then signed per call
 * with the non-exportable Keystore private key.
 */
class ProxyAuthManager(
    context: Context,
    private val client: OkHttpClient,
    private val baseUrl: String
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val registerMutex = Mutex()
    private val random = SecureRandom()

    suspend fun signedGet(path: String): Request {
        val cert = ensureDeviceCert()
        return buildSignedGet(path, cert)
    }

    /** Replaces the cert that [rejected] used. Parallel rejections share one new registration. */
    suspend fun refreshCertAndSignedGet(path: String, rejected: Request): Request {
        val cert = registerMutex.withLock {
            prefs.getString(KEY_CERT, null)?.takeIf { it != rejected.header(HEADER_CERT) } ?: registerNewCert()
        }
        return buildSignedGet(path, cert)
    }

    private fun buildSignedGet(path: String, cert: String): Request {
        val ts = System.currentTimeMillis().toString()
        val nonce = generateNonce()
        val canonical = "GET\n$path\n$ts\n$nonce"
        val sig = signWithDeviceKey(canonical.toByteArray(Charsets.UTF_8))
        return Request.Builder()
            .url(baseUrl.trimEnd('/') + path)
            .header(HEADER_CERT, cert)
            .header("X-Timestamp", ts)
            .header("X-Nonce", nonce)
            .header("X-Signature", sig)
            .build()
    }

    private suspend fun ensureDeviceCert(): String {
        val cached = prefs.getString(KEY_CERT, null)
        val exp = prefs.getLong(KEY_EXP, 0L)
        if (!cached.isNullOrEmpty() && exp - System.currentTimeMillis() > REFRESH_LEEWAY_MS) {
            return cached
        }
        return registerMutex.withLock {
            val fresh = prefs.getString(KEY_CERT, null)
            val freshExp = prefs.getLong(KEY_EXP, 0L)
            if (!fresh.isNullOrEmpty() && freshExp - System.currentTimeMillis() > REFRESH_LEEWAY_MS) {
                fresh
            } else {
                registerNewCert()
            }
        }
    }

    private suspend fun registerNewCert(): String = withContext(Dispatchers.IO) {
        val spkiB64Url = ensureDevicePublicKeySpki()
        val ts = System.currentTimeMillis()
        val nonce = generateNonce()
        val pubHash = sha256Hex(spkiB64Url)
        val canonical = "POST\n/v1/auth/register\n$ts\n$nonce\n$pubHash"
        val appSig = signWithAppRegistrationKey(canonical.toByteArray(Charsets.UTF_8))

        val bodyJson = JSONObject().apply {
            put("pubSpki", spkiB64Url)
            put("ts", ts)
            put("nonce", nonce)
        }.toString()

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/auth/register")
            .header("X-App-Sig", appSig)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).await().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val err = if (response.code == 429) TelegramError.NETWORK else TelegramError.BOT_UNAVAILABLE
                throw TelegramException(err)
            }
            val obj = JSONObject(raw)
            val cert = obj.optString("cert")
            val exp = obj.optLong("expiresAt", 0L)
            if (cert.isBlank() || exp <= 0L) throw TelegramException(TelegramError.UNEXPECTED)
            prefs.edit().putString(KEY_CERT, cert).putLong(KEY_EXP, exp).apply()
            cert
        }
    }

    private fun ensureDevicePublicKeySpki(): String {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getCertificate(KEY_ALIAS)?.publicKey
        if (existing != null) return b64Url(existing.encoded)

        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .build()
        generator.initialize(spec)
        return b64Url(generator.generateKeyPair().public.encoded)
    }

    private fun signWithDeviceKey(message: ByteArray): String {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val privateKey = ks.getKey(KEY_ALIAS, null) as? PrivateKey
            ?: run {
                ensureDevicePublicKeySpki()
                ks.getKey(KEY_ALIAS, null) as PrivateKey
            }
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(message)
            sign()
        }
        return b64Url(EcdsaEncoding.derToP1363(der))
    }

    private fun signWithAppRegistrationKey(message: ByteArray): String {
        val pkcs8 = nativeDecodeAppKey()
        try {
            val privKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            val der = Signature.getInstance("SHA256withECDSA").run {
                initSign(privKey)
                update(message)
                sign()
            }
            return b64Url(EcdsaEncoding.derToP1363(der))
        } finally {
            pkcs8.fill(0)
        }
    }

    private fun generateNonce(): String {
        val bytes = ByteArray(18)
        random.nextBytes(bytes)
        return b64Url(bytes)
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun b64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private external fun nativeDecodeAppKey(): ByteArray

    companion object {
        private const val PREFS_NAME = "tel2what_proxy_auth"
        private const val KEY_CERT = "device_cert"
        private const val HEADER_CERT = "X-Device-Cert"
        private const val KEY_EXP = "device_cert_exp"
        private const val KEY_ALIAS = "tel2what_device_ecdsa_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val REFRESH_LEEWAY_MS = 24L * 60 * 60 * 1000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        init {
            System.loadLibrary("native_webp_encoder")
        }
    }
}

internal object EcdsaEncoding {
    private const val COORDINATE_BYTES = 32

    /** Converts ASN.1 DER ECDSA (r, s) to 64-byte IEEE P1363 (r || s) for Web Crypto verify. */
    fun derToP1363(der: ByteArray): ByteArray {
        require(der.size >= 8 && der[0] == 0x30.toByte()) { "Invalid DER ECDSA signature" }
        var offset = if ((der[1].toInt() and 0x80) == 0) 2 else 2 + (der[1].toInt() and 0x7F)
        require(der[offset++] == 0x02.toByte()) { "Missing r integer" }
        val rLen = der[offset++].toInt() and 0xFF
        val rStart = offset
        offset += rLen
        require(der[offset++] == 0x02.toByte()) { "Missing s integer" }
        val sLen = der[offset++].toInt() and 0xFF
        val sStart = offset

        val out = ByteArray(COORDINATE_BYTES * 2)
        copyCoordinate(der, rStart, rLen, out, 0)
        copyCoordinate(der, sStart, sLen, out, COORDINATE_BYTES)
        return out
    }

    private fun copyCoordinate(src: ByteArray, start: Int, len: Int, dst: ByteArray, dstOffset: Int) {
        var s = start
        var l = len
        while (l > COORDINATE_BYTES && src[s] == 0.toByte()) {
            s++
            l--
        }
        val copyLen = minOf(l, COORDINATE_BYTES)
        val pad = COORDINATE_BYTES - copyLen
        System.arraycopy(src, s + (l - copyLen), dst, dstOffset + pad, copyLen)
    }
}

/** Suspends an OkHttp call cooperatively, cancelling the underlying socket immediately if cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isCancelled) return
            cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isCancelled) {
                response.close()
                return
            }
            cont.resume(response)
        }
    })
}
