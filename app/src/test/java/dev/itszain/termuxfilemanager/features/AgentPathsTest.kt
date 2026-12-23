package dev.itszain.termuxfilemanager.features

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentPathsTest {
    @Test fun rootTildeHomeAndRelativePathsResolveToAbsoluteTermuxPaths() {
        val home = "/data/data/com.termux/files/home"
        assertEquals(home, AgentPaths.resolve("/", "~/"))
        assertEquals(home, AgentPaths.resolve("~/", "~/"))
        assertEquals("$home/notes.txt", AgentPaths.resolve("~/notes.txt", "~/"))
        assertEquals("$home/notes.txt", AgentPaths.resolve("\$HOME/notes.txt", home))
        assertEquals("$home/notes.txt", AgentPaths.resolve("\${HOME}/notes.txt", home))
        assertEquals("$home/project/app", AgentPaths.resolve("project/app", home))
        assertEquals("/data/data/com.termux/files/usr/bin", AgentPaths.resolve("\$PREFIX/bin", home))
        assertEquals("$home/project/app", AgentPaths.resolve("/data/data/com.termux/files/home/project/./app", home))
    }

    @Test fun shellWorkdirIsNeverEmptyOrAndroidRoot() {
        val home = "/data/data/com.termux/files/home"
        assertEquals(home, AgentPaths.workdir("", "~/"))
        assertEquals("$home/project", AgentPaths.workdir("", "~/project"))
        assertEquals(home, AgentPaths.workdir("/", "~/project"))
        assertEquals(home, AgentPaths.workdir("~/", "~/project"))
        assertEquals("$home/project", AgentPaths.workdir("~/project", "~/"))
        assertEquals("$home/project", AgentPaths.sessionWorkdir("~/project"))
    }
}
