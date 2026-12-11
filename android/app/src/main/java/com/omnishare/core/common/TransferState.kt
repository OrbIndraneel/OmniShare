package com.omnishare.core.common

/**
 * Formal 14-state lifecycle for every OmniShare file transfer session.
 */
enum class TransferState {
    INITIALIZED,
    DISCOVERING,
    PAIRING,
    CONNECTING,
    AUTHENTICATING,
    READY,
    TRANSFERRING,
    PAUSED,
    INTERRUPTED,
    RESUMING,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}
