package com.glassous.brandy.feature.transfer

import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// Match the web channel's big-endian header and authenticated, ordered payloads.
internal class RelayChannel(
    private val id: String, private val round: Int, private val nonce: String,
    private val outgoing: Boolean, secret: ByteArray,
    private val write: (ByteArray) -> Boolean,
) {
    private val key = SecretKeySpec(secret, "AES")
    private var sent = 0L
    private var received = 0L

    private fun aad(sender: Boolean, seq: Long, type: Int) =
        "brandy-relay-v1:$id:$round:$nonce:${if (sender) "s" else "r"}:$seq:$type".toByteArray()

    fun send(bytes: ByteArray, binary: Boolean) {
        require(bytes.size in 1..FRAME)
        val type = if (binary) 1 else 0
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad(outgoing, sent++, type))
        val packet = ByteBuffer.allocate(bytes.size + 69).put(id.toByteArray()).putInt(round)
            .put(type.toByte()).put(cipher.iv).put(cipher.doFinal(bytes))
        if (!write(packet.array())) throw LinkClosed()
    }

    fun receive(packet: ByteArray, onFrame: (ByteArray, Boolean) -> Unit) {
        require(packet.size in 70..(FRAME + 69))
        val input = ByteBuffer.wrap(packet)
        if (input.getInt(36) != round) return
        val type = input.get(40).toInt()
        require(type in 0..1)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, packet, 41, 12))
        cipher.updateAAD(aad(!outgoing, received++, type))
        onFrame(cipher.doFinal(packet, 53, packet.size - 53), type == 1)
    }
}
