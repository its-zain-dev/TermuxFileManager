package dev.itszain.termuxfilemanager.data

import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.core.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class MissingRemoteAgent : IllegalStateException("Missing ~/.tfm-agent/remote_agent.py")

internal class RemoteAgent(private val graph: AppGraph, private val address: String) {
    companion object {
        // Use an existing Termux ssh_config alias or user@host. No shell fragments or inline passwords.
        fun destination(value: String): List<String> {
            require(value.matches(Regex("""(?:[A-Za-z0-9_][\w.-]*@)?[A-Za-z0-9_][\w.-]*(?::\d{1,5})?"""))) {
                "Use user@host:port or an SSH alias"
            }
            val port = value.substringAfter(':', "").toIntOrNull()
            require(port == null || port in 1..65535)
            return (if (port == null) emptyList() else listOf("-p", port.toString())) + value.substringBefore(':')
        }
    }

    private fun response(stdout: String) = JSONObject(stdout).also {
        if (it.optBoolean("agent_missing")) throw MissingRemoteAgent()
        check(!it.has("error")) { it.optString("error") }
    }

    suspend fun request(data: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val operation = data.getString("op")
        val install = operation == "install" || operation == "setup"
        if (operation == "setup") require(graph.ssh != null)
        if (operation == "install") data.put("op", "health")
        val runner = if (install) {
            data.put("source", graph.context.assets.open("remote_agent.py").bufferedReader().use { it.readText() })
            val bootstrap = """
                import os,json,sys,pathlib,tempfile,subprocess
                os.umask(0o077)
                d=pathlib.Path.home()/".tfm-agent"
                d.mkdir(mode=0o700,exist_ok=True)
                req=json.load(sys.stdin)
                with tempfile.NamedTemporaryFile(mode="w",dir=d,delete=False) as f:
                    f.write(req.pop("source"))
                os.replace(f.name,d/"remote_agent.py")
                sys.exit(subprocess.run([sys.executable,"-I",str(d/"remote_agent.py")],input=json.dumps(req).encode()).returncode)
            """.trimIndent()
            "python3 -I -c " + shellQuote(bootstrap)
        } else if (operation == "uninstall") {
            """set -e
                python3 -I ~/.tfm-agent/remote_agent.py >/dev/null
                rm -f -- ~/.tfm-agent/remote_agent.py
                echo '{"removed":true}'""".trimIndent().also { data.put("op", "disable") }
        } else """
            if [ -f "${'$'}HOME/.tfm-agent/remote_agent.py" ]; then
                exec python3 -I "${'$'}HOME/.tfm-agent/remote_agent.py"
            else
                echo '{"agent_missing":true}'
            fi
        """.trimIndent()
        graph.ssh?.let { ssh ->
            val result = ssh.exec(runner, data.toString())
            check(result.exitCode == 0) { result.stderr.take(300).ifBlank { "SSH error" } }
            return@withContext response(result.stdout)
        }
        val args = listOf("-T", "-oBatchMode=yes", "-oStrictHostKeyChecking=yes", "-oConnectTimeout=10",
            "-oForwardAgent=no", "-oClearAllForwardings=yes") + destination(address) + runner
        val result = graph.termux.execute(CommandSpec(
            command = "SSH · ${data.getString("op")}", label = "Remote Agent", ownerId = "remote",
            executable = "\$PREFIX/bin/ssh", arguments = args, stdin = data.toString(), kind = "workspace"
        ), timeoutMs = 35000)
        graph.termux.deleteCommand(result.id)
        check(result.exitCode == 0) { result.stderr.ifBlank { "SSH connection failed" } }
        response(result.stdout)
    }
}
