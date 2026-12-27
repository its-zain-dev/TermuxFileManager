package dev.itszain.termuxfilemanager.features

import kotlinx.coroutines.channels.Channel

internal data class AgentNote(val text: String, val sender: String = "")

internal class AgentSteering {
    val wake = Channel<Unit>(Channel.CONFLATED)
    private val notes = mutableListOf<AgentNote>()
    private var closed = false

    @Synchronized
    fun offer(note: AgentNote): Boolean {
        if (closed) return false
        notes += note
        wake.trySend(Unit)
        return true
    }

    @Synchronized
    fun drain(): List<AgentNote> {
        wake.tryReceive()
        return notes.toList().also { notes.clear() }
    }

    @Synchronized
    fun hasNotes() = notes.isNotEmpty()

    /** Atomically decide whether one more request is necessary before completing the turn. */
    @Synchronized
    fun seal(): Boolean {
        if (notes.isNotEmpty()) return false
        closed = true
        return true
    }
}
