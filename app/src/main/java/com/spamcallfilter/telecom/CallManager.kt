package com.spamcallfilter.telecom

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Fase da chamada do ponto de vista do app. */
enum class Phase { RINGING, DIALING, ACTIVE, HOLDING, ENDED }

data class CallUiState(
    val call: Call? = null,
    val number: String = "",
    val phase: Phase = Phase.ENDED,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val bluetooth: Boolean = false,
    val bluetoothAvailable: Boolean = false,
    val canHold: Boolean = false,
    /** Momento em que a chamada ficou ativa (para o cronômetro), ou 0. */
    val connectedAt: Long = 0L,
)

/** Estado observável da chamada "principal" para a InCallActivity e notificações. */
object CallManager {
    private val _state = MutableStateFlow(CallUiState())
    val state: StateFlow<CallUiState> = _state.asStateFlow()

    /** Referência ao serviço vinculado pelo sistema (para rota de áudio/mudo). */
    @Volatile var service: SpamInCallService? = null

    private val callback = object : Call.Callback() {
        override fun onDetailsChanged(call: Call, details: Call.Details) {
            if (call == _state.value.call) refreshCapabilities(call)
        }

        override fun onStateChanged(call: Call, state: Int) {
            if (call != _state.value.call) return
            setPhase(phaseOf(state))
            refreshCapabilities(call)
            if (state == Call.STATE_ACTIVE) service?.let {
                Ringer.stop()
                Notifications.show(it, Notifications.ID_CALL, Notifications.ongoing(it, _state.value.number))
            }
        }
    }

    fun track(call: Call, initialPhase: Phase? = null) {
        _state.value.call?.unregisterCallback(callback)
        call.registerCallback(callback)
        _state.value = CallUiState(
            call = call,
            number = call.details.handle?.schemeSpecificPart.orEmpty(),
            phase = initialPhase ?: phaseOf(call.state),
        )
        onAudioStateChanged(service?.callAudioState)
        refreshCapabilities(call)
    }

    private fun refreshCapabilities(call: Call) {
        val d = call.details
        val connectTime = d.connectTimeMillis
        _state.value = _state.value.copy(
            canHold = d.can(Call.Details.CAPABILITY_HOLD) || d.can(Call.Details.CAPABILITY_SUPPORT_HOLD),
            connectedAt = if (connectTime > 0) connectTime else _state.value.connectedAt,
        )
    }

    fun reset() {
        _state.value.call?.unregisterCallback(callback)
        _state.value = CallUiState()
    }

    fun untrack(call: Call) {
        call.unregisterCallback(callback)
        if (_state.value.call == call) _state.value = CallUiState()
    }

    fun setPhase(phase: Phase) {
        _state.value = _state.value.copy(phase = phase)
    }

    fun onAudioStateChanged(audio: CallAudioState?) {
        audio ?: return
        _state.value = _state.value.copy(
            muted = audio.isMuted,
            speaker = audio.route == CallAudioState.ROUTE_SPEAKER,
            bluetooth = audio.route == CallAudioState.ROUTE_BLUETOOTH,
            bluetoothAvailable = audio.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH != 0,
        )
    }

    // --- Ações da UI ---

    fun answer() {
        val s = _state.value
        val call = s.call ?: return
        Ringer.stop()
        when (s.phase) {
            Phase.RINGING -> call.answer(VideoProfile.STATE_AUDIO_ONLY)
            else -> Unit
        }
    }

    fun hangup() {
        Ringer.stop()
        val call = _state.value.call ?: return
        if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
    }

    fun toggleMute() {
        service?.setMuted(!_state.value.muted)
    }

    fun toggleSpeaker() {
        service?.setAudioRoute(
            if (_state.value.speaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER
        )
    }

    fun toggleBluetooth() {
        val s = _state.value
        if (!s.bluetoothAvailable) return
        service?.setAudioRoute(
            if (s.bluetooth) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_BLUETOOTH
        )
    }

    fun toggleHold() {
        val call = _state.value.call ?: return
        when (call.state) {
            Call.STATE_ACTIVE -> call.hold()
            Call.STATE_HOLDING -> call.unhold()
        }
    }

    /** Teclado durante a chamada (ex.: menus de URA de banco). */
    fun pressKey(key: Char) {
        val call = _state.value.call ?: return
        call.playDtmfTone(key)
        call.stopDtmfTone()
    }

    fun phaseOf(state: Int): Phase = when (state) {
        Call.STATE_RINGING -> Phase.RINGING
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_PULLING_CALL, Call.STATE_SELECT_PHONE_ACCOUNT -> Phase.DIALING
        Call.STATE_ACTIVE -> Phase.ACTIVE
        Call.STATE_HOLDING -> Phase.HOLDING
        Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> Phase.ENDED
        else -> Phase.DIALING
    }
}
