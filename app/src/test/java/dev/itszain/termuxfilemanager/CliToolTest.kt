package dev.itszain.termuxfilemanager

import dev.itszain.termuxfilemanager.data.CliTool
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CliToolTest {
    @Test fun launchWithoutInstalling() {
        for (tool in CliTool.entries) {
            val script = tool.launch(termux = false, installFirst = false)
            assertFalse(script.contains("curl"))
            assertFalse(script.contains("pkg "))
            assertTrue(script.endsWith("exec ${tool.executable}"))
            assertTrue(CliTool.matches(tool.executable + " --help"))
        }
        assertFalse(CliTool.matches("codex-other"))
    }

    @Test fun installsOnTargetAndStopsOnFailure() {
        val dir = Files.createTempDirectory("cli-target").toFile()
        try {
            fun stub(name: String, body: String) {
                File(dir, name).apply { writeText("#!/bin/sh\n$body\n"); check(setExecutable(true)) }
            }
            stub("uname", "echo \"\$OS\"")
            stub("dpkg", "echo aarch64")
            stub("pkg", "echo pkg \"\$@\"")
            stub("curl", "echo curl \"\$@\"; exit \"\$FAIL\"")
            fun run(tool: CliTool, termux: Boolean, os: String, fail: Boolean = false): String {
                stub(tool.executable, "echo launched \"\$@\"")
                val proc = ProcessBuilder("/bin/sh", "-c", tool.launch(termux, true)).apply {
                    environment().putAll(mapOf("PATH" to "$dir:/usr/bin:/bin", "OS" to os, "HOME" to dir.path,
                        "PREFIX" to "", "FAIL" to if (fail) "1" else "0"))
                    redirectErrorStream(true)
                }.start()
                val text = proc.inputStream.bufferedReader().readText()
                assertEquals(text, !fail, proc.waitFor() == 0)
                assertEquals(text, !fail, text.contains("launched"))
                return text
            }
            for (tool in CliTool.entries) {
                val linux = run(tool, false, "GNU/Linux")
                assertTrue(linux.contains("curl "))
                assertFalse(linux.contains("pkg "))
                run(tool, false, "GNU/Linux", fail = true)
                val local = run(tool, true, "Android")
                val remote = run(tool, false, "Android")
                for (output in listOf(local, remote)) {
                    if (tool == CliTool.ANTIGRAVITY) assertTrue(output.contains("antigravity.google"))
                    else {
                        assertTrue(output.contains("pkg install -y ${tool.executable}"))
                        assertFalse(output.contains("curl "))
                    }
                }
            }
        } finally { dir.deleteRecursively() }
    }
}
