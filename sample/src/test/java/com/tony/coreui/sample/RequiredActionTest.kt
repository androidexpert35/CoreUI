package com.tony.coreui.sample

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Executable host contract for a required action. The maps stand in for a durable
 * database and an idempotent service. A real host atomically enqueues the action
 * with the business change and performs compare-and-delete in a transaction.
 */
class RequiredActionTest {
    private data class Action(val account: String, val id: String)

    private class Store {
        val pending = mutableMapOf<String, Action>()
        val executed = mutableSetOf<Action>()
    }

    private class Host(val account: String, val store: Store) {
        fun pending() = store.pending[account]

        fun execute(action: Action): Boolean {
            if (action != pending()) return false
            return store.executed.add(action)
        }

        fun acknowledge(action: Action): Boolean =
            action.account == account && store.pending.remove(account, action)
    }

    @Test fun recreationAndReplayUseTheSameIdempotencyKey() {
        val action = Action("first", "receipt")
        val store = Store()
        store.pending[action.account] = action
        val rotated = Host(action.account, store)
        assertTrue(rotated.execute(requireNotNull(rotated.pending())))

        // Recreate the host after the service accepted the request but before acknowledgement.
        val restarted = Host(action.account, store)
        val replay = requireNotNull(restarted.pending())
        assertFalse(restarted.execute(replay))
        assertTrue(restarted.acknowledge(replay))
        assertEquals(setOf(action), store.executed)
        assertTrue(store.pending.isEmpty())
    }

    @Test fun staleAcknowledgementAndAnotherAccountCannotConsumeNewWork() {
        val store = Store()
        val previous = Action("first", "1")
        val newer = Action("first", "2")
        val other = Action("second", "2")
        store.pending[newer.account] = newer
        store.pending[other.account] = other
        assertFalse(Host("first", store).acknowledge(previous))
        val current = Host("second", store)
        assertFalse(current.execute(newer))
        assertFalse(current.acknowledge(newer))
        assertTrue(current.execute(other))
        assertTrue(current.acknowledge(other))
        assertEquals(newer, Host("first", store).pending())
    }
}
