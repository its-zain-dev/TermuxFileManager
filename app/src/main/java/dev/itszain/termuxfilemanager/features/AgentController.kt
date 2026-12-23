package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ToolApproval(val id: String, val action: AgentAction)

private data class PreparedAgentTool(
    val action: AgentAction,
    val record: MessageRecord,
    val metadata: JSONObject
)

private data class CompletedAgentTool(
    val action: AgentAction,
    val record: MessageRecord,
    val metadata: JSONObject,
    val output: String
)

class AgentController(
    private val graph: AppGraph,
    private val ai: AiGateway = graph.ai,
    private val retryWait: suspend (Long) -> Unit = { waitMs -> delay(waitMs) }
) {
    private val jobs = ConcurrentHashMap<String, Job>()
    private val approvals = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val executor = AgentToolExecutor(graph)
    val active = MutableStateFlow<Set<String>>(emptySet())
    val pending = MutableStateFlow<Map<String, ToolApproval>>(emptyMap())

    fun start(chatId: String, prompt: String, image: String = "") {
        val job = graph.scope.launch(start = CoroutineStart.LAZY) {
            active.update { it + chatId }
            val taskId = "ai-$chatId"
            BackgroundWorkCoordinator.beginTask(
                graph.context, taskId, "ai",
                graph.context.getString(R.string.assistant),
                prompt.take(100),
                chatId = chatId
            )
            try {
                run(chatId, prompt, image)
            } catch (error: CancellationException) {
                withContext(NonCancellable) { message(chatId, "status", "agent_stopped") }
                throw error
            } catch (error: Exception) {
                message(chatId, "error", error.message.orEmpty())
            } finally {
                jobs.remove(chatId)
                approvals.remove(chatId)
                active.update { it - chatId }
                pending.value[chatId]?.let { BackgroundWorkCoordinator.clearApprovalNotification(graph.context, it.id) }
                pending.update { it - chatId }
                BackgroundWorkCoordinator.finishTask(graph.context, taskId)
            }
        }
        if (jobs.putIfAbsent(chatId, job) == null) job.start() else job.cancel()
    }

    fun stop(chatId: String) { jobs[chatId]?.cancel() }
    suspend fun stopAndJoin(chatId: String) { jobs[chatId]?.cancelAndJoin() }
    suspend fun stopAll() { val running = jobs.values.toList(); running.forEach { it.cancel() }; running.joinAll() }

    fun approve(chatId: String, allow: Boolean, requestId: String? = null) {
        val waiting = pending.value[chatId] ?: return
        if (requestId == null || requestId == waiting.id) {
            BackgroundWorkCoordinator.clearApprovalNotification(graph.context, waiting.id)
            approvals[chatId]?.complete(allow)
        }
    }

    private suspend fun message(chat: String, role: String, text: String, metadata: String = "{}") {
        graph.dao.saveMessage(MessageRecord(UUID.randomUUID().toString(), chat, role, text, metadata = metadata))
    }

    private suspend fun run(chatId: String, prompt: String, image: String) {
        var chat = graph.dao.chat(chatId) ?: return
        var effectiveProvider = chat.provider
        var effectiveModel = ""
        var fallbackUsed = false
        var fallbackReason = ""
        if (prompt.trim().equals("/compact", ignoreCase = true)) {
            val done = compact(chatId, chat.provider, AiSecureStore.getModel(graph.context, chat.provider), 0)
            if (!done) message(chatId, "status", "compact_nothing")
            return
        }
        val expanded = AgentSkillManager.expandSlashCommand(graph.context, prompt) ?: error("unknown_skill")
        message(chatId, "user", prompt, JSONObject().put("expanded_prompt", expanded).toString())
        val failures = mutableSetOf<String>()
        var invalid = 0
        var requestCount = 0
        var toolRounds = 0
        var silentThinkingContext = ""
        var overflowRetried = false
        var forceCompact = false
        while (true) {
            currentCoroutineContext().ensureActive()
            chat = graph.dao.chat(chatId) ?: return
            val preferences = AiSecureStore.settings(graph.context)
            if (requestCount > 0) delay(preferences.getInt("rate_gap_seconds", 3).coerceIn(0, 3600) * 1000L)
            val requestIndex = requestCount++
            val model = effectiveModel.ifBlank { AiSecureStore.getModel(graph.context, effectiveProvider) }
            val native = effectiveProvider == "chatgpt"
            val supportsNativeTools = native || AiProvider.byId(effectiveProvider).type in setOf("gemini", "openai")
            val account = if (native) graph.chatGpt.active.value else ""
            val enabled = AgentTools.all.filter { AgentTools.enabled(graph.context, it.name) }.map { it.name }.toSet()
            val autoCompact = preferences.getBoolean("auto_compact_enabled", true)
            var rows = AgentHistory.activeRows(graph.dao.history(chatId))
            val window = preferences.getInt("context_window_tokens", 32000)
            val reserved = 4000 + preferences.getInt("output_budget_tokens", 8192).coerceAtMost(window / 4)
            if (forceCompact || (autoCompact && AgentHistory.estimateTokens(rows) + reserved > window)) {
                val keep = if (forceCompact) 2 else 6
                forceCompact = false
                if (compact(chatId, effectiveProvider, model, keep)) rows = AgentHistory.activeRows(graph.dao.history(chatId))
            }
            // Without compaction, still bound the request size.
            if (!autoCompact) rows = rows.drop(AgentHistory.cutIndex(rows, 200.coerceAtMost(rows.size)))
            val history = AgentHistory.textHistory(rows)
            val facts = JSONObject().put("provider", effectiveProvider).put("model", model)
                .put("workdir", AgentPaths.sessionWorkdir(graph.dao.session(chat.sessionId)?.workdir.orEmpty()))
                .put("enabled_tools", JSONArray(enabled.toList()))
            val meta = JSONObject().put("request_provider", effectiveProvider).put("request_model", model).put("request_account", account).apply {
                if (fallbackUsed) {
                    put("fallback_used", true)
                        .put("fallback_provider", effectiveProvider)
                        .put("fallback_model", model)
                        .put("fallback_reason", fallbackReason)
                }
            }
            var record = MessageRecord(UUID.randomUUID().toString(), chatId, "assistant", "", status = "streaming", metadata = meta.toString())
            graph.dao.saveMessage(record)
            val requestContext = buildString {
                append("[SESSION FACTS]\n").append(facts)
                if (silentThinkingContext.isNotBlank()) append("\n[CONTINUATION CONTEXT]\n").append(silentThinkingContext)
            }
            val requestHistory = if (silentThinkingContext.isBlank()) history else
                history + ("user" to ("[CONTINUATION CONTEXT]\n" + silentThinkingContext))
            val calls = linkedMapOf<String, AiEvent.ToolCall>()
            val aiRequest = AiRequest(
                effectiveProvider, requestHistory, if (native || requestIndex == 0) image else "",
                if (supportsNativeTools) enabled else emptySet(),
                if (native) ResponsesHistory.build(rows, model, account) else null,
                model, requestContext,
                sessionKey = chatId, sessionTitle = chat.name,
                workdir = AgentPaths.sessionWorkdir(graph.dao.session(chat.sessionId)?.workdir.orEmpty()),
                autoApprove = chat.autoExecute ?: preferences.getBoolean("agent_auto_execute", false),
                chatMessages = AgentHistory.chatMessages(rows) +
                    if (silentThinkingContext.isBlank()) emptyList() else
                        listOf(JSONObject().put("role", "user").put("content", "[CONTINUATION CONTEXT]\n$silentThinkingContext").toString())
            )
            var retryCount = 0
            var activeRequest = aiRequest
            val maxRetries = preferences.getInt("provider_retry_max", 3).coerceIn(0, 10)
            val retryBaseSeconds = preferences.getInt("provider_retry_delay_seconds", 3).coerceIn(1, 300)
            var overflow = false
            while (true) {
                var lastSave = 0L
                try {
                    if (retryCount > 0) {
                        meta.remove("retry_attempt")
                        meta.remove("retry_delay_seconds")
                        meta.remove("retry_max")
                    }
                    calls.clear()
                    meta.remove("response_output")
                    record = record.copy(metadata = meta.toString())
                    graph.dao.saveMessage(record)
                    ai.stream(activeRequest).collect { event ->
                        when (event) {
                            is AiEvent.Text -> record = record.copy(text = record.text + event.value)
                            is AiEvent.Thinking -> record = record.copy(thinking = record.thinking + event.value)
                            is AiEvent.ToolCall -> calls[event.id] = event
                            is AiEvent.ResponseOutput -> {
                                meta.put("response_output", JSONArray(event.items.map { JSONObject(it) }))
                                record = record.copy(metadata = meta.toString())
                            }
                            is AiEvent.Complete -> record = record.copy(text = event.value, status = "complete")
                        }
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastSave > 80 || event is AiEvent.Complete) {
                            graph.dao.saveMessage(record)
                            lastSave = now
                        }
                    }
                    break
                } catch (cancelled: CancellationException) {
                    withContext(NonCancellable) { graph.dao.saveMessage(record.copy(status = "interrupted")) }
                    throw cancelled
                } catch (error: Exception) {
                    if (autoCompact && !overflowRetried && AgentHistory.isOverflow(error)) {
                        overflowRetried = true
                        overflow = true
                        break
                    }
                    val retryDelay = if (retryCount < maxRetries) {
                        ProviderRetryPolicy.delayMillis(
                            error,
                            retryCount + 1,
                            preferences.getInt("rate_gap_seconds", 3),
                            retryBaseSeconds
                        )
                    } else null
                    if (retryDelay == null) {
                        val fallbackProvider = preferences.getString("fallback_provider", "").orEmpty()
                        val fallbackModel = preferences.getString("fallback_model", "").orEmpty()
                        val fallbackEnabled = preferences.getBoolean("fallback_enabled", false)
                        val fallbackAllowed = fallbackEnabled && !fallbackUsed &&
                            fallbackProvider.isNotBlank() &&
                            AiProvider.all().any { it.id == fallbackProvider } &&
                            (fallbackProvider == "opencode" || fallbackModel.isNotBlank())
                        if (fallbackAllowed) {
                            val selectedFallbackModel = fallbackModel.ifBlank {
                                AiSecureStore.getModel(graph.context, fallbackProvider)
                            }
                            val fallbackNative = fallbackProvider == "chatgpt" ||
                                AiProvider.byId(fallbackProvider).type in setOf("gemini", "openai")
                            val fallbackAccount = if (fallbackProvider == "chatgpt") graph.chatGpt.active.value else ""
                            val fallbackFacts = JSONObject()
                                .put("provider", fallbackProvider)
                                .put("model", selectedFallbackModel)
                                .put("workdir", AgentPaths.sessionWorkdir(graph.dao.session(chat.sessionId)?.workdir.orEmpty()))
                                .put("enabled_tools", JSONArray(enabled.toList()))
                            effectiveProvider = fallbackProvider
                            effectiveModel = selectedFallbackModel
                            fallbackReason = error.message.orEmpty().take(400)
                            activeRequest = aiRequest.copy(
                                provider = fallbackProvider,
                                model = selectedFallbackModel,
                                nativeTools = if (fallbackNative) enabled else emptySet(),
                                responseItems = if (fallbackProvider == "chatgpt") {
                                    ResponsesHistory.build(rows, selectedFallbackModel, fallbackAccount)
                                } else null,
                                context = "[SESSION FACTS]\n$fallbackFacts\n[FALLBACK] The primary provider failed. Continue the same user task using provider=$fallbackProvider model=$selectedFallbackModel."
                            )
                            fallbackUsed = true
                            retryCount = 0
                            calls.clear()
                            meta.remove("response_output")
                            meta.put("fallback_used", true)
                                .put("fallback_provider", fallbackProvider)
                                .put("fallback_model", selectedFallbackModel)
                                .put("fallback_reason", error.message.orEmpty().take(400))
                                .put("request_provider", fallbackProvider)
                                .put("request_model", selectedFallbackModel)
                                .put("request_account", fallbackAccount)
                            record = record.copy(text = "", thinking = "", status = "streaming", metadata = meta.toString())
                            graph.dao.saveMessage(record)
                            continue
                        }
                        withContext(NonCancellable) { graph.dao.saveMessage(record.copy(status = "failed")) }
                        throw error
                    }

                    retryCount++
                    calls.clear()
                    meta.remove("response_output")
                    val waitSeconds = ((retryDelay + 999L) / 1000L).toInt()
                    meta.put("retry_attempt", retryCount)
                        .put("retry_delay_seconds", waitSeconds)
                        .put("retry_max", maxRetries)
                    record = record.copy(text = "", thinking = "", status = "streaming", metadata = meta.toString())
                    graph.dao.saveMessage(record)
                    try {
                        retryWait(retryDelay)
                    } catch (cancelled: CancellationException) {
                        withContext(NonCancellable) { graph.dao.saveMessage(record.copy(status = "interrupted")) }
                        throw cancelled
                    }
                }
            }
            if (overflow) {
                forceCompact = true
                graph.dao.saveMessage(record.copy(status = "invalid"))
                continue
            }
            if (calls.isNotEmpty() && !meta.has("response_output")) {
                meta.put(
                    "response_output",
                    JSONArray(calls.values.map {
                        JSONObject().put("type", "function_call").put("name", it.name)
                            .put("namespace", it.namespace).put("call_id", it.id).put("arguments", it.arguments)
                    })
                )
                record = record.copy(metadata = meta.toString())
                graph.dao.saveMessage(record)
            }
            currentCoroutineContext().ensureActive()
            val legacy = if (calls.isEmpty()) AgentAction.parse(record.text) else null
            if (calls.isEmpty() && legacy == null) {
                if (record.text.contains("\"tfm_action\"") && invalid++ < 2) {
                    graph.dao.saveMessage(record.copy(status = "invalid"))
                    message(chatId, "agent_control", "Your tool request was invalid. Use a provided native function, or ONLY one valid tfm_action object for the legacy protocol. Do not print raw JSON in your answer.")
                    continue
                }
                val hasReasoningOutput = runCatching {
                    val output = JSONObject(record.metadata).optJSONArray("response_output")
                    output != null && (0 until output.length()).any { output.getJSONObject(it).optString("type") == "reasoning" }
                }.getOrDefault(false)
                if (record.text.isBlank() && (record.thinking.isNotBlank() || hasReasoningOutput)) {
                    val continuation = buildString {
                        append("The previous model response contained internal reasoning only, without a user-facing answer or tool call. Continue solving the original user request from that work. Do not repeat or expose internal reasoning; provide the final answer or call an appropriate tool only when ready.")
                        if (record.thinking.isNotBlank()) append("\n\nPrevious reasoning context:\n").append(record.thinking)
                    }
                    silentThinkingContext = (silentThinkingContext + "\n\n" + continuation).takeLast(12000)
                    continue
                }
                return
            }
            if (legacy?.tool == "finish") {
                graph.dao.saveMessage(record.copy(text = legacy.value("message").ifBlank { legacy.value("content") }))
                return
            }
            if (legacy?.tool == "continue") continue
            if (legacy != null) {
                meta.put("tool_request", true)
                graph.dao.saveMessage(record.copy(text = JSONObject().put("tfm_action", JSONObject(legacy.json)).toString(), metadata = meta.toString()))
            }
            val work = if (calls.isNotEmpty()) calls.values.toList() else listOf<AiEvent.ToolCall?>(null)
            if (toolRounds + work.size > 24) {
                message(chatId, "status", "agent_step_limit")
                return
            }

            // Validate and collect approvals serially because the review UI presents one
            // pending decision at a time. No tool is executed until the batch is prepared.
            val prepared = mutableListOf<PreparedAgentTool>()
            for (call in work) {
                currentCoroutineContext().ensureActive()
                toolRounds++
                var action: AgentAction? = null
                var toolRecord = MessageRecord(UUID.randomUUID().toString(), chatId, "tool_call", "", status = "running")
                val toolMeta = JSONObject()
                    .put("tool_name", call?.name ?: legacy!!.tool)
                    .put("call_id", call?.id.orEmpty())
                var failedOutput: String? = null
                var declined = false
                try {
                    action = if (call != null) AgentAction.fromCall(call) else legacy!!
                    toolMeta.put("tool_name", action.tool)
                    toolRecord = toolRecord.copy(text = action.json, metadata = toolMeta.toString())
                    graph.dao.saveMessage(toolRecord)
                    check(AgentTools.enabled(graph.context, action.tool)) { "tool_disabled" }
                    check(!AgentTools.isGreeting(prompt) || action.tool == "app_info") {
                        "The user only greeted you. Reply normally; do not execute tools for this greeting."
                    }
                    val auto = chat.autoExecute ?: preferences.getBoolean("agent_auto_execute", false)
                    if (AgentTools.needsReview(action, auto)) {
                        val decision = CompletableDeferred<Boolean>()
                        approvals[chatId] = decision
                        pending.update { it + (chatId to ToolApproval(toolRecord.id, action)) }
                        toolRecord = toolRecord.copy(status = "awaiting_approval")
                        graph.dao.saveMessage(toolRecord)
                        val detail = action.value("command").ifBlank {
                            action.value("path").ifBlank { action.value("reason") }
                        }
                        BackgroundWorkCoordinator.notifyApprovalNeeded(
                            graph.context, toolRecord.id, chatId,
                            graph.context.getString(R.string.at_waiting),
                            "${action.tool}: $detail"
                        )
                        val approved = try {
                            decision.await()
                        } finally {
                            BackgroundWorkCoordinator.clearApprovalNotification(graph.context, toolRecord.id)
                            pending.update { current ->
                                if (current[chatId]?.id == toolRecord.id) current - chatId else current
                            }
                            approvals.remove(chatId, decision)
                        }
                        if (!approved) {
                            declined = true
                            throw IllegalStateException("action_declined")
                        }
                        toolRecord = toolRecord.copy(status = "running")
                        graph.dao.saveMessage(toolRecord)
                    }
                    prepared += PreparedAgentTool(action, toolRecord, toolMeta)
                } catch (cancelled: CancellationException) {
                    withContext(NonCancellable) {
                        graph.dao.saveMessage(toolRecord.copy(status = "interrupted", metadata = toolMeta.toString()))
                    }
                    throw cancelled
                } catch (error: Exception) {
                    failedOutput = JSONObject()
                        .put("ok", false)
                        .put("error", error.message ?: "tool_failed")
                        .toString()
                    toolRecord = toolRecord.copy(
                        status = if (declined) "declined" else "failed",
                        metadata = toolMeta.put("tool_status", if (declined) "declined" else "failed").toString()
                    )
                    withContext(NonCancellable) {
                        graph.dao.saveMessage(toolRecord)
                        message(chatId, "tool_output", failedOutput, toolMeta.toString())
                    }
                    if (!failures.add((action?.json ?: call?.arguments.orEmpty()) + failedOutput)) {
                        message(chatId, "status", "agent_no_progress")
                        return
                    }
                }
            }

            // All approvals are complete. Run the prepared batch concurrently, with a
            // bounded worker count to keep Termux responsive and avoid unbounded processes.
            val semaphore = Semaphore(4)
            val completed = coroutineScope {
                prepared.map { item ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            var toolRecord = item.record.copy(status = "running")
                            val toolMeta = item.metadata
                            val started = android.os.SystemClock.elapsedRealtime()
                            val result: String
                            try {
                                BackgroundWorkCoordinator.updateTask(
                                    graph.context,
                                    "ai-$chatId",
                                    "${item.action.tool}…"
                                )
                                result = executor.execute(item.action, chat, model)
                                val ok = runCatching { JSONObject(result).optBoolean("ok", true) }.getOrDefault(true)
                                toolRecord = toolRecord.copy(status = if (ok) "complete" else "failed")
                            } catch (timeout: TimeoutCancellationException) {
                                val timeoutResult = JSONObject()
                                    .put("ok", false)
                                    .put("error", "Tool timed out waiting for a result. A dispatched Termux command may still be running; do not repeat it automatically.")
                                    .toString()
                                toolRecord = toolRecord.copy(status = "failed")
                                toolMeta.put("elapsed_ms", android.os.SystemClock.elapsedRealtime() - started)
                                    .put("tool_status", "failed")
                                withContext(NonCancellable) {
                                    graph.dao.saveMessage(toolRecord.copy(metadata = toolMeta.toString()))
                                    message(chatId, "tool_output", timeoutResult, toolMeta.toString())
                                }
                                return@withPermit CompletedAgentTool(item.action, toolRecord, toolMeta, timeoutResult)
                            } catch (cancelled: CancellationException) {
                                withContext(NonCancellable) {
                                    graph.dao.saveMessage(toolRecord.copy(status = "interrupted", metadata = toolMeta.toString()))
                                }
                                throw cancelled
                            } catch (error: Exception) {
                                val failure = JSONObject()
                                    .put("ok", false)
                                    .put("error", error.message ?: "tool_failed")
                                    .toString()
                                toolRecord = toolRecord.copy(status = "failed")
                                toolMeta.put("elapsed_ms", android.os.SystemClock.elapsedRealtime() - started)
                                    .put("tool_status", "failed")
                                withContext(NonCancellable) {
                                    graph.dao.saveMessage(toolRecord.copy(metadata = toolMeta.toString()))
                                    message(chatId, "tool_output", failure, toolMeta.toString())
                                }
                                return@withPermit CompletedAgentTool(item.action, toolRecord, toolMeta, failure)
                            }

                            toolMeta.put("elapsed_ms", android.os.SystemClock.elapsedRealtime() - started)
                                .put("tool_status", toolRecord.status)
                            withContext(NonCancellable) {
                                graph.dao.saveMessage(toolRecord.copy(metadata = toolMeta.toString()))
                                message(chatId, "tool_output", result, toolMeta.toString())
                            }
                            CompletedAgentTool(item.action, toolRecord, toolMeta, result)
                        }
                    }
                }.awaitAll()
            }

            val repeatedFailure = completed.firstOrNull { item ->
                item.record.status == "failed" &&
                    !failures.add(item.action.json + item.output)
            }
            if (repeatedFailure != null) {
                message(chatId, "status", "agent_no_progress")
                return
            }
            if (completed.any { it.action.tool == "compact_context" && it.record.status == "complete" }) {
                compact(chatId, effectiveProvider, model, 0)
            }
        }
    }

    /** Replaces older rows with a model-written summary. Rows stay visible in the chat. */
    private suspend fun compact(chatId: String, provider: String, model: String, keep: Int): Boolean {
        val all = graph.dao.history(chatId)
        val rows = AgentHistory.activeRows(all)
        val head = rows.take(AgentHistory.cutIndex(rows, keep))
        if (head.size < 2) return false
        val preferences = AiSecureStore.settings(graph.context)
        val gap = preferences.getInt("rate_gap_seconds", 3).coerceIn(0, 3600) * 1000L
        val window = preferences.getInt("context_window_tokens", 32000)
        return try {
            delay(gap)
            var summary = ""
            val request = AiRequest(provider, listOf("user" to AgentHistory.summaryPrompt(head, window)), model = model, sessionKey = "compact-$chatId")
            ai.stream(request).collect { if (it is AiEvent.Complete) summary = it.value }
            delay(gap)
            check(summary.isNotBlank()) { "empty_summary" }
            val latest = all.lastOrNull { it.role == "user" }?.let { AgentHistory.userText(it).take(4000) }.orEmpty()
            if (latest.isNotBlank()) summary += "\n\nLatest user request (verbatim):\n$latest"
            message(chatId, AgentHistory.SUMMARY, summary, JSONObject().put("upto", head.last().id).toString())
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message(chatId, "status", "compact_failed")
            false
        }
    }
}
