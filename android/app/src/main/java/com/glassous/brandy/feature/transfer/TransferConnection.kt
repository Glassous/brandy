package com.glassous.brandy.feature.transfer

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.*
import java.nio.ByteBuffer

internal object TransferRtc {
    @Volatile private var factory: PeerConnectionFactory? = null

    @Synchronized fun factory(context: Context): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions()
        )
        return PeerConnectionFactory.builder().createPeerConnectionFactory().also { factory = it }
    }
}

// All native callbacks are serialized on the session dispatcher, including disposal.
// Copy DataChannel buffers while WebRTC still owns them.
internal class TransferConnection(
    private val scope: CoroutineScope,
    private val onSdp: (JSONObject) -> Unit,
    private val onOpen: () -> Unit,
    private val onRoute: (String) -> Unit,
    private val onFrame: (ByteArray, Boolean) -> Unit,
    private val onLost: () -> Unit,
    private val onError: (Exception) -> Unit,
) : PeerConnection.Observer {
    private lateinit var pc: PeerConnection
    private var data: DataChannel? = null
    private var closed = false
    private var opened = false
    private var published = false
    private var localSet = false
    @Volatile private var iceState = PeerConnection.IceConnectionState.NEW

    private fun dispatch(block: () -> Unit) {
        scope.launch {
            if (!closed) try { block() } catch (e: Exception) { onError(e) }
        }
    }

    fun start(context: Context, ice: JSONArray, offer: JSONObject?) {
        val servers = ice.objects().map { item ->
            val urls = item.getJSONArray("urls")
            PeerConnection.IceServer.builder(List(urls.length()) { urls.getString(it) })
                .setUsername(item.optString("username"))
                .setPassword(item.optString("credential")).createIceServer()
        }
        pc = checkNotNull(TransferRtc.factory(context).createPeerConnection(
            PeerConnection.RTCConfiguration(servers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            }, this
        ))
        if (offer == null) {
            bind(pc.createDataChannel("brandy-v1", DataChannel.Init().apply { ordered = true }))
            pc.createOffer(Sdp(), MediaConstraints())
        } else {
            pc.setRemoteDescription(Sdp { pc.createAnswer(Sdp(), MediaConstraints()) },
                SessionDescription(SessionDescription.Type.OFFER, offer.getString("sdp")))
        }
    }

    fun answer(sdp: String) {
        pc.setRemoteDescription(Sdp(), SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    private inner class Sdp(private val after: () -> Unit = {}) : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) = dispatch {
            pc.setLocalDescription(Sdp {
                localSet = true
                if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE) publish()
                scope.launch { delay(4500); dispatch { publish() } }
            }, description)
        }
        override fun onSetSuccess() = dispatch(after)
        override fun onCreateFailure(message: String) = dispatch(onLost)
        override fun onSetFailure(message: String) = dispatch(onLost)
    }

    private fun publish() {
        if (published || !localSet) return
        val local = pc.localDescription ?: return
        published = true
        onSdp(obj("type" to local.type.canonicalForm(), "sdp" to local.description))
    }

    private fun bind(channel: DataChannel) {
        require(data == null && channel.label() == "brandy-v1")
        data = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit
            override fun onStateChange() = dispatch { checkState(channel) }
            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.data.remaining() > FRAME) {
                    dispatch { error("传输帧过大") }
                    return
                }
                val payload = ByteArray(buffer.data.remaining())
                buffer.data.get(payload)
                val binary = buffer.binary
                dispatch { onFrame(payload, binary) }
            }
        })
        checkState(channel)
    }

    private fun checkState(channel: DataChannel) {
        when (channel.state()) {
            DataChannel.State.OPEN -> if (!opened) {
                opened = true
                onOpen()
                pc.getStats { report ->
                    val stats = report.statsMap
                    val selected = stats.values.firstOrNull { it.type == "candidate-pair" &&
                        it.members["nominated"] == true && it.members["state"] == "succeeded" } ?: return@getStats
                    val types = listOf("localCandidateId", "remoteCandidateId").map {
                        stats[selected.members[it].toString()]?.members?.get("candidateType")
                    }
                    dispatch { onRoute(when {
                        "relay" in types -> "加密中转"
                        types.all { it == "host" } -> "局域网直连"
                        else -> "P2P 直连"
                    }) }
                }
            }
            DataChannel.State.CLOSED -> onLost()
            else -> Unit
        }
    }

    fun send(bytes: ByteArray, binary: Boolean) {
        if (data?.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), binary)) != true) throw LinkClosed()
    }

    fun close() {
        if (closed) return
        closed = true
        data?.unregisterObserver()
        data?.close()
        data?.dispose()
        if (::pc.isInitialized) pc.dispose()
    }

    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
        if (state == PeerConnection.IceGatheringState.COMPLETE) dispatch { publish() }
    }
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
        iceState = state
        when (state) {
            PeerConnection.IceConnectionState.FAILED -> dispatch(onLost)
            PeerConnection.IceConnectionState.DISCONNECTED -> scope.launch {
                delay(4500)
                if (!closed && iceState == PeerConnection.IceConnectionState.DISCONNECTED) dispatch(onLost)
            }
            else -> Unit
        }
    }
    override fun onDataChannel(channel: DataChannel) = dispatch { bind(channel) }
    override fun onIceCandidate(candidate: IceCandidate) = Unit
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
    override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
    override fun onAddStream(stream: MediaStream) = Unit
    override fun onRemoveStream(stream: MediaStream) = Unit
    override fun onRenegotiationNeeded() = Unit
}

internal class LinkClosed : Exception("连接中断")
