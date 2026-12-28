package dev.itszain.termuxfilemanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.AtomicFile;
import dev.itszain.termuxfilemanager.data.AgentConfigMirror;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;

/** Persistent AI Agent settings and memory in Termux home: ~/.TFM-setting/. */
public final class AgentWorkspace {
    public static final String DIR = "~/.TFM-setting";
    public static final String CONFIG = "config.json";
    public static final String MEMORY = "Memory.md";
    public static final String INSTRUCTIONS = "instructions.md";
    // Keep the requested filename for compatibility with the original project/user naming.
    public static final String SYSTEM_PROMPT = "system-propmet.md";
    private AgentWorkspace() {}

    // User preferences only. API credentials, account/session tokens, and usage counters live elsewhere.
    private static final Set<String> TEXT_SETTINGS = new HashSet<>(Arrays.asList(
            "usage_rates", "desk_accent", "desk_font", "desk_layouts", "desk_extensions", "workspace_mode", "agent_ssh", "agent_browser", "agent_worker_model", "theme", "language", "sort", "terminal_primary", "terminal_agent", "terminal_snippets",
            "fallback_provider", "fallback_model",
            "image_endpoint", "image_model", "agent_instructions", "custom_system_prompt", "opencode_remote_url"
    ));
    private static final Set<String> BOOLEAN_SETTINGS = new HashSet<>(Arrays.asList(
            "desk_glass", "agent_remote", "dynamic_color", "grid", "hidden", "descending", "editor_word_wrap", "editor_line_numbers",
            "editor_syntax_highlight", "editor_auto_indent", "terminal_confirm_run", "background_notifications",
            "auto_compact_enabled", "fallback_enabled", "image_gen_enabled", "opencode_remote_enabled"
    ));
    private static final Set<String> INTEGER_SETTINGS = new HashSet<>(Arrays.asList(
            "desk_scale", "agent_minutes", "editor_font_size", "editor_tab_size", "context_window_tokens", "provider_retry_max",
            "provider_retry_delay_seconds", "provider_timeout_seconds"
    ));
    private static final Set<String> SETTINGS = new HashSet<>();
    static {
        SETTINGS.addAll(TEXT_SETTINGS);
        SETTINGS.addAll(BOOLEAN_SETTINGS);
        SETTINGS.addAll(INTEGER_SETTINGS);
    }

    public static boolean persistsPreference(String key) {
        return SETTINGS.contains(key) || key.startsWith("model_") || key.startsWith("endpoint_")
                || Arrays.asList("provider", "rate_daily_max", "rate_gap_seconds", "output_budget_tokens",
                "thinking_budget_tokens", "thinking_level", "agent_auto_execute", "auto_analyze_results",
                "agent_web_search_enabled", "agent_skills_enabled", "agent_team_parallelism", "agent_github_enabled",
                "agent_mcp_enabled", "agent_mcp_servers", "agent_embedding_endpoint", "agent_embedding_model").contains(key);
    }

    private static AtomicFile localConfig(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), CONFIG));
    }

    private static void saveLocal(Context context, JSONObject config) {
        AtomicFile file = localConfig(context);
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(config.toString(2).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (Exception error) {
            if (out != null) file.failWrite(out);
            throw new IllegalStateException("Could not save config.json", error);
        }
    }

    public static synchronized void initializeLocal(Context context) {
        // Existing preferences remain usable on upgrade, with config.json as their complete portable snapshot.
        saveLocal(context, defaultConfig(context));
    }

    public static synchronized byte[] localConfigBytes(Context context) throws java.io.IOException {
        return localConfig(context).readFully();
    }

    public static String syncCommand(Context context) {
        String memory64 = encode(defaultMemory());
        String instructions64 = encode(AiSecureStore.settings(context).getString("agent_instructions", ""));
        String system64 = encode(AiSecureStore.settings(context).getString("custom_system_prompt", ""));
        StringBuilder cmd = new StringBuilder("set +e; d=\"$HOME/.TFM-setting\"; mkdir -p \"$d\"; ");
        cmd.append("[ -f \"$d/Memory.md\" ] || printf '%s' '").append(memory64).append("' | base64 -d > \"$d/Memory.md\"; ");
        cmd.append("[ -f \"$d/instructions.md\" ] || printf '%s' '").append(instructions64).append("' | base64 -d > \"$d/instructions.md\"; ");
        cmd.append("[ -f \"$d/system-propmet.md\" ] || printf '%s' '").append(system64).append("' | base64 -d > \"$d/system-propmet.md\"; ");
        cmd.append("for f in Memory.md instructions.md system-propmet.md; do ")
                .append("printf '__TFM_FILE_%s__\\n' \"$f\"; ")
                .append("head -c 24000 \"$d/$f\" 2>/dev/null | base64 | tr -d '\\n'; printf '\\n'; ")
                .append("done");
        return cmd.toString();
    }

    public static synchronized void persistSettings(Context context) {
        saveLocal(context, defaultConfig(context));
        AgentConfigMirror.enqueue(context);
    }

    public static void persistPromptFiles(Context context) {
        SharedPreferences p = AiSecureStore.settings(context);
        String command = "mkdir -p \"$HOME/.TFM-setting\" && printf '%s' '" + encode(p.getString("agent_instructions", ""))
                + "' | base64 -d > \"$HOME/.TFM-setting/instructions.md\" && printf '%s' '"
                + encode(p.getString("custom_system_prompt", ""))
                + "' | base64 -d > \"$HOME/.TFM-setting/system-propmet.md\"";
        runQuietly(context, command, "CodeSkiff persist prompt files");
    }

    public static synchronized void persistChatOverride(Context context, String chatId, String provider, String terminalSessionId, Boolean autoExecute) {
        if (chatId == null || chatId.trim().isEmpty()) return;
        SharedPreferences p = AiSecureStore.settings(context);
        JSONObject root;
        try { root = new JSONObject(p.getString("agent_workspace_config", "")); }
        catch (Exception e) { root = defaultConfig(context); }
        try {
            JSONObject sessions = root.optJSONObject("sessions");
            if (sessions == null) sessions = new JSONObject();
            JSONObject specific = sessions.optJSONObject(chatId);
            if (specific == null) specific = new JSONObject();
            if (provider != null && AiProvider.byId(provider).id.equals(provider)) specific.put("provider", provider);
            if (terminalSessionId != null) specific.put("terminalSessionId", terminalSessionId);
            if (autoExecute != null) specific.put("autoExecute", autoExecute.booleanValue());
            else specific.put("autoExecute", JSONObject.NULL);
            sessions.put(chatId, specific);
            root.put("sessions", sessions);
            String json = root.toString();
            p.edit().putString("agent_workspace_config", json).apply();
            persistSettings(context);
        } catch (Exception ignored) { }
    }

    public static String appendMemoryCommand(String content) {
        String encoded = encode(content == null ? "" : content.trim());
        return "mkdir -p \"$HOME/.TFM-setting\" && touch \"$HOME/.TFM-setting/Memory.md\""
                + " && printf '\\n## %s\\n' \"$(date '+%Y-%m-%d %H:%M:%S %Z')\" >> \"$HOME/.TFM-setting/Memory.md\""
                + " && printf '%s' '" + encoded + "' | base64 -d >> \"$HOME/.TFM-setting/Memory.md\""
                + " && printf '\\n' >> \"$HOME/.TFM-setting/Memory.md\""
                + " && printf 'Saved durable memory to ~/.TFM-setting/Memory.md\\n'";
    }

    public static synchronized void applyRead(Context context, String output) {
        String configText = decodeFile(output, CONFIG);
        String memory = decodeFile(output, MEMORY);
        String instructions = decodeFile(output, INSTRUCTIONS);
        String systemPrompt = decodeFile(output, SYSTEM_PROMPT);
        SharedPreferences p = AiSecureStore.settings(context);
        SharedPreferences.Editor e = p.edit();
        if (memory != null) e.putString("agent_workspace_memory", trim(memory, 24000));
        if (instructions != null) {
            e.putString("agent_workspace_instructions", trim(instructions, 20000));
            e.putString("agent_instructions", trim(instructions, 20000));
        }
        if (systemPrompt != null) {
            e.putString("agent_workspace_system_prompt", trim(systemPrompt, 20000));
            e.putString("custom_system_prompt", trim(systemPrompt, 20000));
        }
        if (configText != null && !configText.isEmpty()) {
            try {
                JSONObject config = new JSONObject(configText);
                e.putString("agent_workspace_config", configText);
                JSONObject settings = config.optJSONObject("settings");
                if (settings != null) for (String key : SETTINGS) {
                    Object value = settings.opt(key);
                    if (BOOLEAN_SETTINGS.contains(key) && value instanceof Boolean) e.putBoolean(key, (Boolean) value);
                    if (INTEGER_SETTINGS.contains(key) && value instanceof Integer) e.putInt(key, (Integer) value);
                    if (TEXT_SETTINGS.contains(key) && value instanceof String && !"theme".equals(key)) e.putString(key, (String) value);
                    if (value instanceof String && "theme".equals(key)) {
                        context.getSharedPreferences("tfm_settings", 0).edit().putString(key, (String) value).apply();
                    }
                }
                String provider = config.optString("defaultProvider", "");
                if (isProvider(provider)) e.putString("provider", provider);
                JSONObject providers = config.optJSONObject("providers");
                if (providers != null) for (AiProvider known : AiProvider.all()) {
                    JSONObject item = providers.optJSONObject(known.id);
                    if (item == null) continue;
                    String model = item.optString("model", "").trim();
                    String endpoint = item.optString("endpoint", "").trim();
                    if (item.has("model")) e.putString("model_" + known.id, model);
                    if (AiProvider.isAllowedEndpoint(endpoint)) e.putString("endpoint_" + known.id, endpoint);
                }
                JSONObject agent = config.optJSONObject("agent");
                if (agent != null) {
                    if (agent.has("autoExecute")) e.putBoolean("agent_auto_execute", agent.optBoolean("autoExecute", false));
                    if (agent.has("autoAnalyzeResults")) e.putBoolean("auto_analyze_results", agent.optBoolean("autoAnalyzeResults", false));
                    if (agent.has("webSearch")) e.putBoolean("agent_web_search_enabled", agent.optBoolean("webSearch", true));
                    if (agent.has("thinkingBudgetTokens")) e.putInt("thinking_budget_tokens", clamp(agent.optInt("thinkingBudgetTokens", 0), -1, Integer.MAX_VALUE));
                    if (agent.has("outputBudgetTokens")) e.putInt("output_budget_tokens", clamp(agent.optInt("outputBudgetTokens", 8192), 0, Integer.MAX_VALUE));
                    String level = agent.optString("thinkingLevel", "");
                    if (Arrays.asList("minimal", "low", "medium", "high", "xhigh", "max").contains(level)) e.putString("thinking_level", level);
                    if (agent.has("teamParallelism")) e.putInt("agent_team_parallelism", Math.max(0, agent.optInt("teamParallelism", 0)));
                }
                JSONObject limits = config.optJSONObject("rateLimits");
                if (limits != null) {
                    if (limits.has("dailyMax")) e.putInt("rate_daily_max", Math.max(0, limits.optInt("dailyMax", 40)));
                    if (limits.has("gapSeconds")) e.putInt("rate_gap_seconds", clamp(limits.optInt("gapSeconds", 3), 0, 3600));
                }
                JSONObject tools = config.optJSONObject("tools");
                JSONArray enabledTools = tools == null ? null : tools.optJSONArray("enabled");
                if (enabledTools != null) e.putString("agent_enabled_tools", enabledTools.toString());
                if (tools != null) {
                    if (tools.has("githubEnabled")) e.putBoolean("agent_github_enabled", tools.optBoolean("githubEnabled"));
                    if (tools.has("mcpEnabled")) e.putBoolean("agent_mcp_enabled", tools.optBoolean("mcpEnabled"));
                    if (tools.optJSONArray("mcpServers") != null) e.putString("agent_mcp_servers", tools.optJSONArray("mcpServers").toString());
                    if (tools.optJSONArray("custom") != null) e.putString("agent_custom_tools", tools.optJSONArray("custom").toString());
                    if (tools.optJSONArray("disabled") != null) e.putString("agent_disabled_tools", tools.optJSONArray("disabled").toString());
                }
                JSONObject embeddings = config.optJSONObject("embeddings");
                if (embeddings != null) {
                    if (embeddings.has("endpoint")) e.putString("agent_embedding_endpoint", embeddings.optString("endpoint"));
                    if (embeddings.has("model")) e.putString("agent_embedding_model", embeddings.optString("model"));
                }
                JSONObject skills = config.optJSONObject("skills");
                if (skills != null && skills.has("enabled")) e.putBoolean("agent_skills_enabled", skills.optBoolean("enabled", true));
                e.remove("agent_workspace_config_error");
                e.apply();
                applySessionOverrides(context, config.optJSONObject("sessions"), provider);
                saveLocal(context, defaultConfig(context));
            } catch (Exception invalid) {
                e.putString("agent_workspace_config_error", "config.json is invalid JSON: " + invalid.getMessage()).apply();
            }
        } else e.apply();
    }

    private static void applySessionOverrides(Context context, JSONObject sessionSettings, String defaultProvider) {
        if (sessionSettings == null) return;
        JSONObject defaults = sessionSettings.optJSONObject("defaults");
        JSONArray chats = AiSecureStore.loadArray(context, AiSecureStore.CHATS, "items");
        boolean changed = false;
        for (int i = 0; i < chats.length(); i++) {
            JSONObject chat = chats.optJSONObject(i);
            if (chat == null) continue;
            JSONObject specific = sessionSettings.optJSONObject(chat.optString("id", ""));
            try {
                if (isProvider(defaultProvider)) chat.put("provider", defaultProvider);
                if (defaults != null) {
                    String provider = defaults.optString("provider", "");
                    if (isProvider(provider)) chat.put("provider", provider);
                    if (defaults.has("terminalSessionId")) chat.put("sessionId", defaults.optString("terminalSessionId", ""));
                }
                if (specific != null) {
                    String provider = specific.optString("provider", "");
                    if (isProvider(provider)) chat.put("provider", provider);
                    if (specific.has("terminalSessionId")) chat.put("sessionId", specific.optString("terminalSessionId", ""));
                    if (specific.has("autoExecute")) chat.put("agent_auto_execute", specific.optBoolean("autoExecute", false));
                    else chat.remove("agent_auto_execute");
                } else chat.remove("agent_auto_execute");
                changed = true;
            } catch (Exception ignored) { }
        }
        if (changed) AiSecureStore.saveArray(context, AiSecureStore.CHATS, "items", chats);
    }

    private static JSONObject defaultConfig(Context context) {
        SharedPreferences p = AiSecureStore.settings(context);
        JSONObject root = new JSONObject();
        try { root = new JSONObject(p.getString("agent_workspace_config", "{}")); } catch (Exception ignored) { }
        JSONObject providers = section(root, "providers"), agent = section(root, "agent"), limits = section(root, "rateLimits");
        try {
            root.put("version", 2);
            root.put("defaultProvider", AiSecureStore.getActiveProvider(context));
            for (AiProvider provider : AiProvider.all()) providers.put(provider.id, section(providers, provider.id)
                    .put("model", AiSecureStore.getModel(context, provider.id))
                    .put("endpoint", AiSecureStore.getEndpoint(context, provider.id)));
            agent.put("autoExecute", p.getBoolean("agent_auto_execute", false));
            agent.put("autoAnalyzeResults", p.getBoolean("auto_analyze_results", false));
            agent.put("webSearch", p.getBoolean("agent_web_search_enabled", true));
            agent.put("thinkingBudgetTokens", p.getInt("thinking_budget_tokens", 0));
            agent.put("thinkingLevel", p.getString("thinking_level", "medium"));
            agent.put("outputBudgetTokens", p.getInt("output_budget_tokens", 8192));
            agent.put("teamParallelism", p.getInt("agent_team_parallelism", 0));
            limits.put("dailyMax", p.getInt("rate_daily_max", 40));
            limits.put("gapSeconds", p.getInt("rate_gap_seconds", 3));
            root.put("providers", providers).put("agent", agent).put("rateLimits", limits);
            String savedTools = p.getString("agent_enabled_tools", "").trim();
            JSONArray configuredTools = null;
            try { if (!savedTools.isEmpty()) configuredTools = new JSONArray(savedTools); } catch (Exception ignored) { }
            if (configuredTools == null) configuredTools = new JSONArray().put("run_shell").put("web_search").put("save_memory").put("install_skill").put("activate_skill");
            root.put("tools", section(root, "tools").put("enabled", configuredTools)
                    .put("disabled", array(p, "agent_disabled_tools"))
                    .put("custom", array(p, "agent_custom_tools"))
                    .put("githubEnabled", p.getBoolean("agent_github_enabled", false))
                    .put("mcpEnabled", p.getBoolean("agent_mcp_enabled", false))
                    .put("mcpServers", array(p, "agent_mcp_servers")));
            root.put("embeddings", section(root, "embeddings")
                    .put("endpoint", p.getString("agent_embedding_endpoint", ""))
                    .put("model", p.getString("agent_embedding_model", "")));
            JSONObject settings = section(root, "settings");
            Map<String, ?> preferences = p.getAll();
            for (String key : SETTINGS) {
                Object value = "theme".equals(key) ? context.getSharedPreferences("tfm_settings", 0).getAll().get(key) : preferences.get(key);
                if (value != null) settings.put(key, value);
            }
            root.put("settings", settings);
            root.put("skills", new JSONObject().put("enabled", p.getBoolean("agent_skills_enabled", true)));
            root.put("apiKeyStorage", "API keys are intentionally excluded from this file and kept encrypted using Android Keystore.");
            root.put("workspace", new JSONObject().put("directory", "~/.TFM-setting")
                    .put("memory", MEMORY).put("instructions", INSTRUCTIONS).put("systemPrompt", SYSTEM_PROMPT));
            JSONObject cached = null;
            try { cached = new JSONObject(p.getString("agent_workspace_config", "")); } catch (Exception ignored) { }
            JSONObject sessions = cached == null ? null : cached.optJSONObject("sessions");
            if (sessions == null) sessions = new JSONObject();
            JSONObject defaults = sessions.optJSONObject("defaults");
            if (defaults == null) defaults = new JSONObject();
            // Preserve explicitly configured sessions.defaults. Do not override each chat's saved provider/session.
            sessions.put("defaults", defaults);
            root.put("sessions", sessions);
        } catch (Exception ignored) { }
        return root;
    }

    private static JSONObject section(JSONObject parent, String name) {
        JSONObject child = parent.optJSONObject(name);
        return child == null ? new JSONObject() : child;
    }

    private static JSONArray array(SharedPreferences preferences, String key) {
        try { return new JSONArray(preferences.getString(key, "[]")); }
        catch (Exception invalid) { return new JSONArray(); }
    }

    public static boolean isToolEnabled(Context context, String tool) {
        if (tool == null || tool.trim().isEmpty()) return false;
        String raw = AiSecureStore.settings(context).getString("agent_enabled_tools", "").trim();
        if (raw.isEmpty()) return true;
        try {
            JSONArray enabled = new JSONArray(raw);
            for (int i = 0; i < enabled.length(); i++) if (tool.equals(enabled.optString(i))) return true;
            return false;
        } catch (Exception ignored) { return true; }
    }

    private static void runQuietly(Context context, String command, String label) {
        try { TermuxCommandRunner.run(context, command, "~/", label, true); } catch (Exception ignored) { }
    }
    private static boolean isProvider(String id) { return id != null && !id.trim().isEmpty() && AiProvider.byId(id).id.equals(id); }
    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
    private static String encode(String s) { return Base64.encodeToString((s == null ? "" : s).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP); }
    private static String decodeFile(String output, String file) {
        if (output == null) return null;
        String marker = "__TFM_FILE_" + file + "__";
        int found = output.indexOf(marker);
        if (found < 0) return null;
        int valueStart = output.indexOf('\n', found);
        if (valueStart < 0) return null;
        valueStart++;
        int valueEnd = output.indexOf('\n', valueStart);
        if (valueEnd < 0) valueEnd = output.length();
        try { String data = output.substring(valueStart, valueEnd).trim(); return data.isEmpty() ? "" : new String(Base64.decode(data, Base64.DEFAULT), StandardCharsets.UTF_8); }
        catch (Exception e) { return null; }
    }
    private static String trim(String value, int max) { if (value == null) return ""; return value.length() <= max ? value : value.substring(value.length() - max); }
    private static String defaultMemory() {
        return "# ذاكرة الوكيل الدائمة\n\n"
                + "احفظ هنا المعلومات الطويلة الأمد اللازمة للمحادثات القادمة: تفضيلات المستخدم، بيئة العمل، المشاريع، القرارات والمهام المفتوحة.\n"
                + "لا تحفظ كلمات المرور أو مفاتيح API أو رموز الدخول أو الأسرار. حدّث المعلومات القديمة بدل تكرارها.\n";
    }
}
