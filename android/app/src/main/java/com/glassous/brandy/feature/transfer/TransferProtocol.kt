package com.glassous.brandy.feature.transfer

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.*
import java.security.interfaces.ECPublicKey
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal fun obj(vararg fields: Pair<String, Any?>) = JSONObject().apply {
    fields.forEach { (k, v) -> put(k, v) }
}

internal fun JSONArray.objects() = List(length()) { getJSONObject(it) }
internal fun String.unbase64(): ByteArray = Base64.getDecoder().decode(this)
internal fun ByteArray.base64(): String = Base64.getEncoder().encodeToString(this)
internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
internal fun sha() = MessageDigest.getInstance("SHA-256")

// Uncompressed P-256 point and AES-GCM envelopes match the v1 WebCrypto wire format.
internal class TransferCrypto(private val pair: KeyPair) {
    private val public = pair.public as ECPublicKey
    private fun coordinate(n: BigInteger): ByteArray {
        val bytes = n.toByteArray()
        return ByteArray(32).also { bytes.copyInto(it, maxOf(0, 32 - bytes.size), maxOf(0, bytes.size - 32)) }
    }

    val exported = (byteArrayOf(4) + coordinate(public.w.affineX) + coordinate(public.w.affineY)).base64()

    fun shared(peer: String): ByteArray {
        val bytes = peer.unbase64()
        require(bytes.size == 65 && bytes[0] == 4.toByte())
        val point = ECPoint(BigInteger(1, bytes.copyOfRange(1, 33)), BigInteger(1, bytes.copyOfRange(33, 65)))
        val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, public.params))
        return KeyAgreement.getInstance("ECDH").run {
            init(pair.private)
            doPhase(key, true)
            generateSecret()
        }
    }

    companion object {
        fun seal(key: ByteArray, value: JSONObject, context: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(context.toByteArray())
            return (cipher.iv + cipher.doFinal(value.toString().toByteArray())).base64()
        }

        fun open(key: ByteArray, packet: String, context: String): JSONObject {
            val raw = packet.unbase64()
            require(raw.size >= 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw, 0, 12))
            cipher.updateAAD(context.toByteArray())
            return JSONObject(cipher.doFinal(raw, 12, raw.size - 12).decodeToString())
        }
    }
}

internal data class TransferFile(val name: String, val size: Long, val modified: Long = 0, val source: String = "") {
    fun json(local: Boolean = false) = obj("name" to name, "size" to size, "modified" to modified,
        "source" to source.takeIf { local && it.isNotEmpty() })

    companion object {
        fun parse(items: JSONArray, local: Boolean = false): List<TransferFile> {
            require(items.length() in 1..64)
            return items.objects().map {
                val name = it.getString("name")
                val size = it.getLong("size")
                require(name.length in 1..255 && size in 0..9007199254740991L)
                TransferFile(name, size, it.optLong("modified"), if (local) it.optString("source") else "")
            }
        }
    }
}

internal const val BLOCK = 256 * 1024
internal const val FRAME = 16 * 1024

internal class BlockReader(private val length: Int, private val digest: String) {
    init { require(length in 1..BLOCK) }
    private val data = ByteArray(length)
    private var position = 0
    fun append(frame: ByteArray): ByteArray? {
        require(frame.size in 1..FRAME && frame.size <= length - position) { "分块长度异常" }
        frame.copyInto(data, position)
        position += frame.size
        if (position < length) return null
        check(sha().digest(data).hex() == digest) { "分块校验失败" }
        return data
    }
}

internal fun validateAck(index: Int, offset: Long, previous: Int, files: List<TransferFile>) {
    require(index in previous..previous + 1 && index <= files.size)
    if (index == files.size) require(offset == 0L)
    else require(offset in 0..files[index].size && (offset == files[index].size || offset % BLOCK == 0L)) {
        "接收进度异常"
    }
}
