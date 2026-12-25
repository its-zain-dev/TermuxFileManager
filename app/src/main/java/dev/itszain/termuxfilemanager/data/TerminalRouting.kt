package dev.itszain.termuxfilemanager.data

import android.content.Intent
import dev.itszain.termuxfilemanager.core.CommandGateway
import dev.itszain.termuxfilemanager.core.CommandResult
import dev.itszain.termuxfilemanager.core.CommandSpec

/** Terminal choices shared by Settings, the Terminal screen and the AI agent. */
object TerminalChoice {
    const val BUILTIN = "builtin"
    const val TERMUX = "termux"
    const val PRIMARY = "primary"
    const val AUTO = "auto"
    const val KEY_PRIMARY = "terminal_primary"
    const val KEY_AGENT = "terminal_agent"

    fun normalizePrimary(value: String?): String = if (value == TERMUX) TERMUX else BUILTIN

    fun normalizeAgent(value: String?): String = when (value) {
        TERMUX, BUILTIN -> value
        else -> PRIMARY
    }

    /** Command requests use "auto" to mean "follow the primary terminal". */
    fun requested(value: String?): String = when (value) {
        TERMUX, BUILTIN -> value
        else -> AUTO
    }

    /** Returns the concrete terminal ("builtin" or "termux") for a command request. */
    fun resolve(requested: String?, primary: String?): String {
        val explicit = requested(requested)
        return if (explicit != AUTO) explicit else normalizePrimary(primary)
    }
}

/** Routes each command to the built-in shell or to Termux. */
class TerminalRoutingGateway(
    private val termux: TermuxGateway,
    private val builtin: CommandGateway,
    private val primary: () -> String
) : CommandGateway {
    private fun gatewayFor(requested: String?): CommandGateway =
        if (TerminalChoice.resolve(requested, primary()) == TerminalChoice.TERMUX) termux else builtin

    override suspend fun submit(spec: CommandSpec): Long = gatewayFor(spec.terminal).submit(spec)

    override suspend fun execute(spec: CommandSpec, timeoutMs: Long): CommandResult =
        gatewayFor(spec.terminal).execute(spec, timeoutMs)

    /** Termux result callbacks only arrive for Termux commands. */
    suspend fun accept(intent: Intent) = termux.accept(intent)
}
