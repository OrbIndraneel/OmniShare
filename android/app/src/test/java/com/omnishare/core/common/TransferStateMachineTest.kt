package com.omnishare.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferStateMachineTest {

    @Test
    fun `happy path transitions succeed in order`() {
        val sm = TransferStateMachine()
        assertEquals(TransferState.INITIALIZED, sm.currentState)

        assertTrue(sm.transitionTo(TransferState.PAIRING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.CONNECTING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.AUTHENTICATING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.READY).isSuccess)
        assertTrue(sm.transitionTo(TransferState.TRANSFERRING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.VERIFYING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.COMPLETED).isSuccess)
        assertEquals(TransferState.COMPLETED, sm.currentState)
    }

    @Test
    fun `invalid transition is rejected without mutating state`() {
        val sm = TransferStateMachine()
        assertFalse(sm.canTransitionTo(TransferState.COMPLETED))

        val result = sm.transitionTo(TransferState.COMPLETED)
        assertTrue(result.isFailure)
        assertEquals(TransferState.INITIALIZED, sm.currentState)
    }

    @Test
    fun `interrupted transfer can resume without restarting`() {
        val sm = TransferStateMachine(TransferState.TRANSFERRING)

        assertTrue(sm.transitionTo(TransferState.INTERRUPTED).isSuccess)
        assertTrue(sm.transitionTo(TransferState.RESUMING).isSuccess)
        assertTrue(sm.transitionTo(TransferState.TRANSFERRING).isSuccess)
    }

    @Test
    fun `completed and cancelled are terminal states`() {
        val completed = TransferStateMachine(TransferState.COMPLETED)
        assertTrue(completed.transitionTo(TransferState.CANCELLED).isFailure)

        val cancelled = TransferStateMachine(TransferState.CANCELLED)
        assertTrue(cancelled.transitionTo(TransferState.INITIALIZED).isFailure)
    }
}
