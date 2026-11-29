package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.kohsuke.stapler.DataBoundSetter;

class ParamsTest {
    /** SPEC 5.2, Jenkins parameter to params key. */
    private static final String[][] MAPPING = {
        {"projectId", "project-id"},
        {"workspaceId", "workspace-id"},
        {"paths", "paths"},
        {"testIds", "test-ids"},
        {"tags", "tags"},
        {"noApply", "no-apply"},
        {"noAdopt", "no-adopt"},
        {"allowRestart", "allow-restart"},
        {"dryRun", "dry-run"},
        {"exitCode", "exit-code"},
        {"target", "target"},
        {"source", "source"},
        {"lockTimeout", "lock-timeout"},
        {"prune", "prune"},
        {"kind", "kind"},
        {"resource", "resource"},
        {"apiBase", "api-base"},
        {"vars", "vars"},
        {"configOverrides", "config-overrides"},
        {"wait", "wait"},
        {"cancelOnAbort", "cancel-on-abort"},
        {"failOn", "fail-on"},
        {"timeoutMinutes", "timeout-minutes"},
        {"prComment", "pr-comment"},
        {"junitFile", "junit"},
    };

    @Test
    void everyParameterBecomesItsKey() {
        Map<String, Object> args = new LinkedHashMap<>();
        Map<String, String> expected = new LinkedHashMap<>(Map.of("schemaVersion", "1.0", "command", "run"));
        for (String[] pair : MAPPING) {
            args.put(pair[0], "v-" + pair[0]);
            expected.put(pair[1], "v-" + pair[0]);
        }
        // adapter-only parameters never reach the file
        ParamKeys.ADAPTER_ONLY.forEach(name -> args.put(name, "secret-or-adapter"));
        assertEquals(expected, Params.build("run", args, null, 3));
        assertEquals(MAPPING.length, ParamKeys.KEYS.size());
    }

    @Test
    void unsetIsOmittedAndTypesBecomeStrings() {
        Map<String, String> run = Params.build("run", Map.of("paths", "a.yml", "wait", false), null, 12);
        assertEquals(Set.of("schemaVersion", "command", "paths", "wait", "junit"), run.keySet());
        assertEquals("false", run.get("wait"));
        assertTrue(run.get("junit").matches("maxoperf-reports/12/junit-[0-9a-f]{8}\\.xml"), run.get("junit"));

        assertEquals(
                Map.of("schemaVersion", "1.0", "command", "plan", "timeout-minutes", "5"),
                Params.build("plan", Map.of("timeoutMinutes", 5, "junitFile", "x.xml"), null, 1));
        assertEquals("https://mp.example", Params.build("plan", Map.of(), "https://mp.example", 1).get("api-base"));
        assertEquals(
                "https://step.example",
                Params.build("plan", Map.of("apiBase", "https://step.example"), "https://mp.example", 1)
                        .get("api-base"));
    }

    @Test
    void jsonKeepsValuesLiteral() {
        assertEquals(
                "{\"a\":\"function(x){y}\",\"b\":\"{\\\"q\\\":1}\",\"c\":\"l1\\u000al2\\\\\"}",
                Params.toJson(new LinkedHashMap<>() {
                    {
                        put("a", "function(x){y}");
                        put("b", "{\"q\":1}");
                        put("c", "l1\nl2\\");
                    }
                }));
    }

    @Test
    void effectiveApiBase() {
        assertEquals("https://app.maxoperf.com", Params.effectiveApiBase(null));
        assertEquals("https://app.maxoperf.com", Params.effectiveApiBase("  "));
        assertEquals("https://mp.example", Params.effectiveApiBase(" https://mp.example// "));
    }

    /** No setter may be accepted and then dropped: every one is a mapped key or consumed by the plugin. */
    @Test
    void everySetterIsForwardedOrConsumed() throws Exception {
        Set<String> expected = new TreeSet<>(ParamKeys.KEYS.keySet());
        expected.addAll(ParamKeys.ADAPTER_ONLY);
        for (Class<?> type : new Class<?>[] {MaxoPerfStep.class, MaxoPerfBuilder.class}) {
            Set<String> setters = new TreeSet<>();
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(DataBoundSetter.class)) {
                    String name = method.getName().substring(3);
                    setters.add(Character.toLowerCase(name.charAt(0)) + name.substring(1));
                }
            }
            assertEquals(expected, setters, type.getName());
        }
        MaxoPerfStep step = new MaxoPerfStep.MaxoPerfRunStep();
        step.setPaths("a.yml");
        step.setCredentialsId("c");
        step.setPaths("");
        assertEquals(Map.of("credentialsId", "c"), ParamKeys.collect(step));
        MaxoPerfBuilder builder = new MaxoPerfBuilder("run");
        builder.setWait(false);
        assertEquals(Map.of("wait", false), ParamKeys.collect(builder));
    }
}
