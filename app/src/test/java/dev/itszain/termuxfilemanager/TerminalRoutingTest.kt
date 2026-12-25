package dev.itszain.termuxfilemanager

import dev.itszain.termuxfilemanager.data.BuiltinShellGateway
import dev.itszain.termuxfilemanager.data.TerminalChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TerminalRoutingTest {
    @Test fun primaryTerminalDefaultsToBuiltinAndFollowsSetting() {
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.normalizePrimary(null))
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.normalizePrimary("unknown"))
        assertEquals(TerminalChoice.TERMUX, TerminalChoice.normalizePrimary("termux"))
    }

    @Test fun agentTerminalDefaultsToPrimaryAndAcceptsExplicitChoice() {
        assertEquals(TerminalChoice.PRIMARY, TerminalChoice.normalizeAgent(null))
        assertEquals(TerminalChoice.PRIMARY, TerminalChoice.normalizeAgent("auto"))
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.normalizeAgent("builtin"))
        assertEquals(TerminalChoice.TERMUX, TerminalChoice.normalizeAgent("termux"))
    }

    @Test fun commandWithoutExplicitTerminalFollowsPrimary() {
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.resolve("auto", "builtin"))
        assertEquals(TerminalChoice.TERMUX, TerminalChoice.resolve("auto", "termux"))
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.resolve(null, "builtin"))
        assertEquals(TerminalChoice.BUILTIN, TerminalChoice.resolve("builtin", "termux"))
        assertEquals(TerminalChoice.TERMUX, TerminalChoice.resolve("termux", "builtin"))
    }

    @Test fun builtinShellUsesBundledBashWithSafeFlags() {
        val bash = File("/data/app/~~x/dev.itszain.termuxfilemanager-y/lib/arm64/libbash.so")
        assertTrue(BuiltinShellGateway.isBash(bash))
        assertEquals(
            listOf(bash.absolutePath, "--noprofile", "--norc", "-c", "echo hi"),
            BuiltinShellGateway.shellCommand(bash, "echo hi")
        )
        val mksh = File("/system/bin/sh")
        assertFalse(BuiltinShellGateway.isBash(mksh))
        assertEquals(listOf(mksh.absolutePath, "-c", "echo hi"), BuiltinShellGateway.shellCommand(mksh, "echo hi"))
    }

    @Test fun builtinWorkdirMapsTildeAndTermuxHomeIntoAppHome() {
        val home = File(System.getProperty("java.io.tmpdir"), "tfm-test-home-${System.nanoTime()}").absoluteFile
        assertEquals(home, BuiltinShellGateway.resolveWorkdir("~/", home))
        assertEquals(home, BuiltinShellGateway.resolveWorkdir("", home))
        assertEquals(File(home, "project"), BuiltinShellGateway.resolveWorkdir("~/project", home))
        assertEquals(home, BuiltinShellGateway.resolveWorkdir("/data/data/com.termux/files/home", home))
        assertEquals(File(home, "notes"), BuiltinShellGateway.resolveWorkdir("/data/data/com.termux/files/home/notes", home))
        assertEquals(File("/tmp"), BuiltinShellGateway.resolveWorkdir("/tmp", home))
        assertEquals(home, BuiltinShellGateway.resolveWorkdir("/does/not/exist", home))
    }
}
