package com.example.data

import android.content.Context
import android.media.AudioManager
import android.util.Log
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Owns the native WebRTC peer connection for one active ChitChat call.
 * Firestore is used only for SDP/ICE signaling. Media remains peer-to-peer.
 */
class WebRtcCallClient(
    context: Context,
    private val signaling: CallSignalingRepository,
    private val scope: CoroutineScope,
    private val onConnected: () -> Unit,
    private val onDisconnected: () -> Unit,
    private val onRemoteVideoTrack: (VideoTrack) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val egl = EglBase.create()
    val eglContext: EglBase.Context get() = egl.eglBaseContext
    private val factory: PeerConnectionFactory
    private var peer: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var cameraCapturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var callId: String? = null
    private var localCandidateCollection = CallSignalingRepository.CALLER_CANDIDATES
    private var remoteCandidateCollection = CallSignalingRepository.CALLEE_CANDIDATES
    private var remoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    // Firestore snapshots contain the full candidate collection on every update.
    // Track candidates already queued/applied so existing ICE entries are not re-added.
    private val receivedRemoteCandidateKeys = mutableSetOf<String>()
    private var callObserver: Job? = null
    private var candidateObserver: Job? = null
    private var disconnectGraceJob: Job? = null
    private var released = false

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        val audioModule = JavaAudioDeviceModule.builder(appContext).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        audioModule.release()
    }

    suspend fun startOutgoing(
        calleeId: String,
        callType: CallType,
        callerId: String
    ): String {
        check(peer == null) { "A call is already active." }
        configureIceRoles(caller = true)
        createPeer(callType)
        val offer = createDescription(offer = true)
        val id = signaling.createCall(callerId, calleeId, callType, offer.description)
            .getOrElse { throw it }
        callId = id
        setLocalDescription(offer)
        observeRemoteCandidates(id)
        callObserver = scope.launch {
            signaling.observeCall(id).collect { call ->
                if (call == null) return@collect
                when (call.status) {
                    CallSignalingRepository.STATUS_ACCEPTED -> {
                        if (!remoteDescriptionSet && call.answerSdp.isNotBlank()) {
                            runCatching {
                                setRemoteDescription(
                                    SessionDescription(SessionDescription.Type.ANSWER, call.answerSdp)
                                )
                                remoteDescriptionSet = true
                                flushRemoteCandidates()
                            }.onFailure { onError(it.message ?: "Could not connect call.") }
                        }
                    }
                    CallSignalingRepository.STATUS_REJECTED,
                    CallSignalingRepository.STATUS_ENDED -> onDisconnected()
                }
            }
        }
        return id
    }

    suspend fun acceptIncoming(call: CallSignal, calleeId: String): String {
        check(peer == null) { "A call is already active." }
        configureIceRoles(caller = false)
        val type = CallType.safeValueOf(call.callType)
        createPeer(type)
        setRemoteDescription(SessionDescription(SessionDescription.Type.OFFER, call.offerSdp))
        remoteDescriptionSet = true
        flushRemoteCandidates()
        observeRemoteCandidates(call.id)
        val answer = createDescription(offer = false)
        callId = call.id
        setLocalDescription(answer)
        signaling.acceptCall(call.id, calleeId, answer.description).getOrElse { throw it }
        callObserver = scope.launch {
            signaling.observeCall(call.id).collect { current ->
                if (current == null) return@collect
                if (current.status == CallSignalingRepository.STATUS_ENDED ||
                    current.status == CallSignalingRepository.STATUS_REJECTED
                ) onDisconnected()
            }
        }
        return call.id
    }

    private fun configureIceRoles(caller: Boolean) {
        localCandidateCollection = if (caller) CallSignalingRepository.CALLER_CANDIDATES
            else CallSignalingRepository.CALLEE_CANDIDATES
        remoteCandidateCollection = if (caller) CallSignalingRepository.CALLEE_CANDIDATES
            else CallSignalingRepository.CALLER_CANDIDATES
    }

    private fun createPeer(callType: CallType) {
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
        )
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        disconnectGraceJob?.cancel()
                        disconnectGraceJob = null
                        onConnected()
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        // Mobile networks can briefly drop ICE while switching Wi-Fi/cellular.
                        // Give WebRTC a short window to recover before ending the call.
                        disconnectGraceJob?.cancel()
                        disconnectGraceJob = scope.launch {
                            delay(8_000L)
                            onDisconnected()
                        }
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> onDisconnected()
                    else -> Unit
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                val id = callId ?: return
                if (candidate == null) return
                scope.launch {
                    signaling.addIceCandidate(
                        id,
                        localCandidateCollection,
                        candidate.sdp,
                        candidate.sdpMid,
                        candidate.sdpMLineIndex
                    ).onFailure { onError(it.message ?: "Could not send network candidate.") }
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: org.webrtc.MediaStream?) = Unit
            override fun onRemoveStream(stream: org.webrtc.MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out org.webrtc.MediaStream>?) {
                (receiver?.track() as? VideoTrack)?.let(onRemoteVideoTrack)
            }
            override fun onTrack(transceiver: RtpTransceiver?) {
                (transceiver?.receiver?.track() as? VideoTrack)?.let(onRemoteVideoTrack)
            }
        }) ?: error("Could not create a WebRTC connection.")

        val source = factory.createAudioSource(MediaConstraints())
        audioSource = source
        val track = factory.createAudioTrack("chitchat-audio", source)
        audioTrack = track
        peer?.addTrack(track, listOf("chitchat-stream"))

        if (callType == CallType.VIDEO) {
            createLocalVideoTrack()
        }
    }

    private fun createLocalVideoTrack() {
        val enumerator = Camera2Enumerator(appContext)
        val cameraName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: enumerator.deviceNames.firstOrNull()
            ?: throw IllegalStateException("No camera is available.")
        val capturer = enumerator.createCapturer(cameraName, null) as? CameraVideoCapturer
            ?: throw IllegalStateException("Could not open the camera.")
        cameraCapturer = capturer
        val source = factory.createVideoSource(false)
        videoSource = source
        val helper = SurfaceTextureHelper.create("ChitChatCamera", egl.eglBaseContext)
        textureHelper = helper
        capturer.initialize(helper, appContext, source.capturerObserver)
        capturer.startCapture(640, 480, 24)
        val track = factory.createVideoTrack("chitchat-video", source)
        videoTrack = track
        peer?.addTrack(track, listOf("chitchat-stream"))
    }

    private suspend fun createDescription(offer: Boolean): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) {
                    if (description == null) continuation.resumeWithException(
                        IllegalStateException("WebRTC returned an empty session description.")
                    ) else continuation.resume(description)
                }
                override fun onSetSuccess() = Unit
                override fun onCreateFailure(error: String?) {
                    continuation.resumeWithException(IllegalStateException(error ?: "Could not create call offer."))
                }
                override fun onSetFailure(error: String?) = Unit
            }
            val constraints = MediaConstraints()
            val connection = peer
            if (connection == null) {
                continuation.resumeWithException(IllegalStateException("Call connection is unavailable."))
            } else if (offer) {
                connection.createOffer(observer, constraints)
            } else {
                connection.createAnswer(observer, constraints)
            }
        }

    private suspend fun setLocalDescription(description: SessionDescription) {
        setDescription(description, local = true)
    }

    private suspend fun setRemoteDescription(description: SessionDescription) {
        setDescription(description, local = false)
    }

    private suspend fun setDescription(description: SessionDescription, local: Boolean) =
        suspendCancellableCoroutine<Unit> { continuation ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(value: SessionDescription?) = Unit
                override fun onSetSuccess() {
                    if (continuation.isActive) continuation.resume(Unit)
                }
                override fun onCreateFailure(error: String?) = Unit
                override fun onSetFailure(error: String?) {
                    if (continuation.isActive) continuation.resumeWithException(
                        IllegalStateException(error ?: "Could not set call session description.")
                    )
                }
            }
            val connection = peer
            if (connection == null) {
                continuation.resumeWithException(IllegalStateException("Call connection is unavailable."))
            } else if (local) connection.setLocalDescription(observer, description)
            else connection.setRemoteDescription(observer, description)
        }

    private fun observeRemoteCandidates(id: String) {
        candidateObserver?.cancel()
        candidateObserver = scope.launch {
            signaling.observeCandidates(id, remoteCandidateCollection).collect { candidates ->
                candidates.forEach { item ->
                    val key = "${item.sdpMid.orEmpty()}|${item.sdpMLineIndex}|${item.candidate}"
                    if (receivedRemoteCandidateKeys.add(key)) {
                        val candidate = IceCandidate(item.sdpMid, item.sdpMLineIndex, item.candidate)
                        if (remoteDescriptionSet) peer?.addIceCandidate(candidate)
                        else pendingRemoteCandidates.add(candidate)
                    }
                }
            }
        }
    }

    private fun flushRemoteCandidates() {
        pendingRemoteCandidates.forEach { peer?.addIceCandidate(it) }
        pendingRemoteCandidates.clear()
    }

    fun setMuted(muted: Boolean) {
        audioTrack?.setEnabled(!muted)
    }

    fun setCameraEnabled(enabled: Boolean) {
        videoTrack?.setEnabled(enabled)
    }

    fun setSpeaker(enabled: Boolean) {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.isSpeakerphoneOn = enabled
    }

    suspend fun endCall(uid: String, reject: Boolean = false) {
        val id = callId
        if (id != null) {
            if (reject) signaling.rejectCall(id, uid) else signaling.endCall(id, uid)
        }
        close()
    }

    fun close() {
        if (released) return
        released = true
        callObserver?.cancel()
        candidateObserver?.cancel()
        disconnectGraceJob?.cancel()
        disconnectGraceJob = null
        runCatching { cameraCapturer?.stopCapture() }
        cameraCapturer?.dispose()
        videoTrack?.dispose()
        videoSource?.dispose()
        textureHelper?.dispose()
        audioTrack?.dispose()
        audioSource?.dispose()
        peer?.close()
        peer?.dispose()
        factory.dispose()
        egl.release()
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.isSpeakerphoneOn = false
        audio.mode = AudioManager.MODE_NORMAL
    }
}
