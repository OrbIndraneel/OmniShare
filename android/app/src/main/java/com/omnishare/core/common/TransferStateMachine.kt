package com.omnishare.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Enforces valid transitions across the 14-state OmniShare transfer lifecycle.
 */
class TransferStateMachine(initialState: TransferState = TransferState.INITIALIZED) {

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<TransferState> = _state.asStateFlow()

    val currentState: TransferState
        get() = _state.value

    fun transitionTo(target: TransferState): Result<TransferState> {
        val current = _state.value
        val allowed = ALLOWED_TRANSITIONS[current].orEmpty()
        if (target !in allowed) {
            return Result.failure(
                IllegalStateException("Invalid transfer state transition: $current -> $target")
            )
        }
        _state.value = target
        return Result.success(target)
    }

    fun canTransitionTo(target: TransferState): Boolean {
        return target in ALLOWED_TRANSITIONS[_state.value].orEmpty()
    }

    companion object {
        private val ALLOWED_TRANSITIONS: Map<TransferState, Set<TransferState>> = mapOf(
            TransferState.INITIALIZED to setOf(
                TransferState.DISCOVERING,
                TransferState.PAIRING,
                TransferState.CONNECTING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.DISCOVERING to setOf(
                TransferState.PAIRING,
                TransferState.CONNECTING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.PAIRING to setOf(
                TransferState.CONNECTING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.CONNECTING to setOf(
                TransferState.AUTHENTICATING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.AUTHENTICATING to setOf(
                TransferState.READY,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.READY to setOf(
                TransferState.TRANSFERRING,
                TransferState.RESUMING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.TRANSFERRING to setOf(
                TransferState.PAUSED,
                TransferState.INTERRUPTED,
                TransferState.VERIFYING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.PAUSED to setOf(
                TransferState.RESUMING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.INTERRUPTED to setOf(
                TransferState.RESUMING,
                TransferState.CONNECTING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.RESUMING to setOf(
                TransferState.TRANSFERRING,
                TransferState.INTERRUPTED,
                TransferState.VERIFYING,
                TransferState.CANCELLED,
                TransferState.FAILED
            ),
            TransferState.VERIFYING to setOf(
                TransferState.COMPLETED,
                TransferState.FAILED
            ),
            TransferState.COMPLETED to emptySet(),
            TransferState.FAILED to setOf(TransferState.RESUMING, TransferState.INITIALIZED),
            TransferState.CANCELLED to emptySet()
        )
    }
}
