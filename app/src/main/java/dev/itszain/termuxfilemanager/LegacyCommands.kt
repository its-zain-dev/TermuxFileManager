package dev.itszain.termuxfilemanager

import android.content.Context
import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.data.TerminalChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Compatibility boundary for the existing workspace format; callers run on IO. */
object LegacyCommands {
    @JvmStatic fun run(context: Context, command: String, workdir: String?, label: String?, background: Boolean): Int = runBlocking(Dispatchers.IO) {
        check(!context.graph().remote) { "Local integration unavailable on SSH" }
        context.graph().commands.submit(CommandSpec(command, workdir ?: "~/", label ?: "CodeSkiff", "settings", background, kind = "workspace", terminal = TerminalChoice.TERMUX)).toInt()
    }
}
