package io.jenkins.plugins.maxoperf;

import static java.util.Map.entry;

import hudson.Util;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;

/**
 * Jenkins parameter names and the {@code maxoperf ci} params keys they become. A parity test reads this file: keep one
 * {@code entry("jenkinsName", "params-key")} per line. Names are public (Jenkinsfiles, saved jobs): additive only.
 */
public final class ParamKeys {
    public static final Map<String, String> KEYS = Map.ofEntries(
            entry("projectId", "project-id"),
            entry("workspaceId", "workspace-id"),
            entry("paths", "paths"),
            entry("testIds", "test-ids"),
            entry("tags", "tags"),
            entry("noApply", "no-apply"),
            entry("noAdopt", "no-adopt"),
            entry("allowRestart", "allow-restart"),
            entry("dryRun", "dry-run"),
            entry("exitCode", "exit-code"),
            entry("target", "target"),
            entry("source", "source"),
            entry("lockTimeout", "lock-timeout"),
            entry("prune", "prune"),
            entry("kind", "kind"),
            entry("resource", "resource"),
            entry("apiBase", "api-base"),
            entry("vars", "vars"),
            entry("configOverrides", "config-overrides"),
            entry("wait", "wait"),
            entry("cancelOnAbort", "cancel-on-abort"),
            entry("failOn", "fail-on"),
            entry("timeoutMinutes", "timeout-minutes"),
            entry("prComment", "pr-comment"),
            entry("junitFile", "junit"));

    /** Parameters the plugin consumes itself: credentials, the account (environment only) and the verdict mapping. */
    static final List<String> ADAPTER_ONLY = List.of("credentialsId", "accountId", "githubCredentialsId", "onFailure");

    static final List<String> COMMANDS = List.of("run", "push", "apply", "plan", "export", "validate");

    private ParamKeys() {}

    /** The set parameters of a step or builder, by Jenkins name: its fields named in the two lists above. */
    static Map<String, Object> collect(Object source) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (Field field : source.getClass().getSuperclass().getDeclaredFields()) {
            add(args, field, source);
        }
        for (Field field : source.getClass().getDeclaredFields()) {
            add(args, field, source);
        }
        return args;
    }

    private static void add(Map<String, Object> args, Field field, Object source) {
        String name = field.getName();
        if (!KEYS.containsKey(name) && !ADAPTER_ONLY.contains(name)) {
            return;
        }
        try {
            field.setAccessible(true);
            Object value = field.get(source);
            if (value != null && !"".equals(value)) {
                args.put(name, value);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Form submissions: a checkbox left at the CLI default is not a value the user set. */
    static JSONObject dropDefaults(JSONObject form) {
        if (form != null) {
            for (String name : List.of("wait", "cancelOnAbort")) {
                if (form.optBoolean(name, false)) {
                    form.remove(name);
                }
            }
            for (String name : List.of("noApply", "noAdopt", "allowRestart", "dryRun", "exitCode", "prComment")) {
                if (!form.optBoolean(name, true)) {
                    form.remove(name);
                }
            }
        }
        return form;
    }

    static String fix(String value) {
        return Util.fixEmpty(value);
    }
}
