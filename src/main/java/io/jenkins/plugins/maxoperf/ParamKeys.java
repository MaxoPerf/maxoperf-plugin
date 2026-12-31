package io.jenkins.plugins.maxoperf;

import static java.util.Map.entry;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.Util;
import hudson.model.AbstractDescribableImpl;
import hudson.model.Descriptor;
import hudson.model.Item;
import hudson.util.ListBoxModel;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.structs.describable.UninstantiatedDescribable;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.StaplerRequest2;
import org.kohsuke.stapler.verb.POST;

/**
 * The parameters the Pipeline steps and the Freestyle build step share, their form, and the {@code maxoperf ci} params
 * keys they become. A parity test reads this file: keep one {@code entry("jenkinsName", "params-key")} per line. Names
 * are public (Jenkinsfiles, saved jobs): additive only.
 */
public final class ParamKeys extends AbstractDescribableImpl<ParamKeys> {
    public static final Map<String, String> KEYS = Map.ofEntries(
            entry("projectId", "project-id"),
            entry("workspaceId", "workspace-id"),
            entry("paths", "paths"),
            entry("testIds", "test-ids"),
            entry("miniPerfApprovalFile", "miniperf-approval-file"),
            entry("runId", "run-id"),
            entry("reviewKey", "review-key"),
            entry("requestId", "request-id"),
            entry("authorizePreparation", "authorize-preparation"),
            entry("authorizeLive", "authorize-live"),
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

    static final List<String> COMMANDS = List.of(
            "run", "push", "apply", "plan", "export", "validate",
            "prepared-review", "approve-prepared", "decline-prepared", "preparation-status", "preparation-receipt");

    private String credentialsId;
    private String accountId;
    private String projectId;
    private String workspaceId;
    private String paths;
    private String testIds;
    private String miniPerfApprovalFile;
    private String runId;
    private String reviewKey;
    private String requestId;
    private Boolean authorizePreparation;
    private Boolean authorizeLive;
    private String tags;
    private Boolean noApply;
    private Boolean noAdopt;
    private Boolean allowRestart;
    private Boolean dryRun;
    private Boolean exitCode;
    private String target;
    private String source;
    private String lockTimeout;
    private String prune;
    private String kind;
    private String resource;
    private String apiBase;
    private String vars;
    private String configOverrides;
    private Boolean wait;
    private Boolean cancelOnAbort;
    private String failOn;
    private Integer timeoutMinutes;
    private Boolean prComment;
    private String githubCredentialsId;
    private String junitFile;
    private String onFailure;

    @DataBoundConstructor
    public ParamKeys() {}

    /** The set parameters, by Jenkins name. */
    Map<String, Object> toArgs() {
        Map<String, Object> args = new LinkedHashMap<>();
        for (Field field : ParamKeys.class.getDeclaredFields()) {
            if (isParameter(field.getName())) {
                try {
                    Object value = field.get(this);
                    if (value != null && !"".equals(value)) {
                        args.put(field.getName(), value);
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return args;
    }

    /** Sets a parameter from its saved text. Unknown names and bad numbers are ignored: the job must still load. */
    void load(String name, String value) {
        if (!isParameter(name)) {
            return;
        }
        try {
            Field field = ParamKeys.class.getDeclaredField(name);
            if (field.getType() == Boolean.class) {
                field.set(this, Boolean.valueOf(value));
            } else if (field.getType() == Integer.class) {
                Number number = Util.tryParseNumber(value, null);
                field.set(this, number == null ? null : (Integer) number.intValue());
            } else {
                field.set(this, fix(value));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isParameter(String name) {
        return KEYS.containsKey(name) || ADAPTER_ONLY.contains(name);
    }

    /** Moves directly named parameters into {@code params}; an explicit {@code params} is kept. */
    static Map<String, Object> nest(Map<String, Object> arguments) {
        if (!arguments.containsKey("params")) {
            return Map.of("params", arguments);
        }
        if (arguments.size() > 1) {
            throw new IllegalArgumentException("MaxoPerf: cannot mix params with other parameters: " + arguments.keySet());
        }
        return arguments;
    }

    /** The reverse of {@link #nest}. */
    static Map<String, Object> flatten(Map<String, ?> arguments) {
        Map<String, Object> flat = new TreeMap<>(arguments);
        if (flat.remove("params") instanceof UninstantiatedDescribable params) {
            flat.putAll(params.getArguments());
        }
        return flat;
    }

    public String getCredentialsId() {
        return credentialsId;
    }

    @DataBoundSetter
    public void setCredentialsId(String value) {
        credentialsId = fix(value);
    }

    public String getAccountId() {
        return accountId;
    }

    @DataBoundSetter
    public void setAccountId(String value) {
        accountId = fix(value);
    }

    public String getProjectId() {
        return projectId;
    }

    @DataBoundSetter
    public void setProjectId(String value) {
        projectId = fix(value);
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    @DataBoundSetter
    public void setWorkspaceId(String value) {
        workspaceId = fix(value);
    }

    public String getPaths() {
        return paths;
    }

    @DataBoundSetter
    public void setPaths(String value) {
        paths = fix(value);
    }

    public String getTestIds() {
        return testIds;
    }

    @DataBoundSetter
    public void setTestIds(String value) {
        testIds = fix(value);
    }

    public String getMiniPerfApprovalFile() {
        return miniPerfApprovalFile;
    }

    @DataBoundSetter
    public void setMiniPerfApprovalFile(String value) {
        miniPerfApprovalFile = fix(value);
    }

    public String getRunId() {
        return runId;
    }

    @DataBoundSetter
    public void setRunId(String value) {
        runId = fix(value);
    }

    public String getReviewKey() {
        return reviewKey;
    }

    @DataBoundSetter
    public void setReviewKey(String value) {
        reviewKey = fix(value);
    }

    public String getRequestId() {
        return requestId;
    }

    @DataBoundSetter
    public void setRequestId(String value) {
        requestId = fix(value);
    }

    public Boolean getAuthorizePreparation() {
        return authorizePreparation;
    }

    @DataBoundSetter
    public void setAuthorizePreparation(Boolean value) {
        authorizePreparation = value;
    }

    public Boolean getAuthorizeLive() {
        return authorizeLive;
    }

    @DataBoundSetter
    public void setAuthorizeLive(Boolean value) {
        authorizeLive = value;
    }

    public String getTags() {
        return tags;
    }

    @DataBoundSetter
    public void setTags(String value) {
        tags = fix(value);
    }

    public Boolean getNoApply() {
        return noApply;
    }

    @DataBoundSetter
    public void setNoApply(Boolean value) {
        noApply = value;
    }

    public Boolean getNoAdopt() {
        return noAdopt;
    }

    @DataBoundSetter
    public void setNoAdopt(Boolean value) {
        noAdopt = value;
    }

    public Boolean getAllowRestart() {
        return allowRestart;
    }

    @DataBoundSetter
    public void setAllowRestart(Boolean value) {
        allowRestart = value;
    }

    public Boolean getDryRun() {
        return dryRun;
    }

    @DataBoundSetter
    public void setDryRun(Boolean value) {
        dryRun = value;
    }

    public Boolean getExitCode() {
        return exitCode;
    }

    @DataBoundSetter
    public void setExitCode(Boolean value) {
        exitCode = value;
    }

    public String getTarget() {
        return target;
    }

    @DataBoundSetter
    public void setTarget(String value) {
        target = fix(value);
    }

    public String getSource() {
        return source;
    }

    @DataBoundSetter
    public void setSource(String value) {
        source = fix(value);
    }

    public String getLockTimeout() {
        return lockTimeout;
    }

    @DataBoundSetter
    public void setLockTimeout(String value) {
        lockTimeout = fix(value);
    }

    public String getPrune() {
        return prune;
    }

    @DataBoundSetter
    public void setPrune(String value) {
        prune = fix(value);
    }

    public String getKind() {
        return kind;
    }

    @DataBoundSetter
    public void setKind(String value) {
        kind = fix(value);
    }

    public String getResource() {
        return resource;
    }

    @DataBoundSetter
    public void setResource(String value) {
        resource = fix(value);
    }

    public String getApiBase() {
        return apiBase;
    }

    @DataBoundSetter
    public void setApiBase(String value) {
        apiBase = fix(value);
    }

    public String getVars() {
        return vars;
    }

    @DataBoundSetter
    public void setVars(String value) {
        vars = fix(value);
    }

    public String getConfigOverrides() {
        return configOverrides;
    }

    @DataBoundSetter
    public void setConfigOverrides(String value) {
        configOverrides = fix(value);
    }

    public Boolean getWait() {
        return wait;
    }

    @DataBoundSetter
    public void setWait(Boolean value) {
        wait = value;
    }

    public Boolean getCancelOnAbort() {
        return cancelOnAbort;
    }

    @DataBoundSetter
    public void setCancelOnAbort(Boolean value) {
        cancelOnAbort = value;
    }

    public String getFailOn() {
        return failOn;
    }

    @DataBoundSetter
    public void setFailOn(String value) {
        failOn = fix(value);
    }

    public Integer getTimeoutMinutes() {
        return timeoutMinutes;
    }

    @DataBoundSetter
    public void setTimeoutMinutes(Integer value) {
        timeoutMinutes = value;
    }

    public Boolean getPrComment() {
        return prComment;
    }

    @DataBoundSetter
    public void setPrComment(Boolean value) {
        prComment = value;
    }

    public String getGithubCredentialsId() {
        return githubCredentialsId;
    }

    @DataBoundSetter
    public void setGithubCredentialsId(String value) {
        githubCredentialsId = fix(value);
    }

    public String getJunitFile() {
        return junitFile;
    }

    @DataBoundSetter
    public void setJunitFile(String value) {
        junitFile = fix(value);
    }

    public String getOnFailure() {
        return onFailure;
    }

    @DataBoundSetter
    public void setOnFailure(String value) {
        onFailure = fix(value);
    }

    /** Form submissions: a checkbox left at the CLI default is not a value the user set. */
    static JSONObject dropDefaults(JSONObject form) {
        if (form != null) {
            for (String name : List.of("wait", "cancelOnAbort")) {
                if (form.optBoolean(name, false)) {
                    form.remove(name);
                }
            }
            for (String name : List.of("noApply", "noAdopt", "allowRestart", "dryRun", "exitCode", "prComment", "authorizePreparation", "authorizeLive")) {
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

    @Extension
    public static final class DescriptorImpl extends Descriptor<ParamKeys> {
        @NonNull
        @Override
        public String getDisplayName() {
            return "MaxoPerf parameters";
        }

        @Override
        public ParamKeys newInstance(StaplerRequest2 req, @NonNull JSONObject formData) throws FormException {
            return super.newInstance(req, dropDefaults(formData));
        }

        @POST
        public ListBoxModel doFillCredentialsIdItems(
                @AncestorInPath Item item, @QueryParameter String credentialsId) {
            return Forms.secretTexts(item, credentialsId);
        }

        @POST
        public ListBoxModel doFillGithubCredentialsIdItems(
                @AncestorInPath Item item, @QueryParameter String githubCredentialsId) {
            return Forms.secretTexts(item, githubCredentialsId);
        }

        @POST
        public ListBoxModel doFillFailOnItems(@AncestorInPath Item item) {
            return Forms.options(item, "criteria (default)", "", "never", "never");
        }

        @POST
        public ListBoxModel doFillOnFailureItems(@AncestorInPath Item item) {
            return Forms.options(item, "failure (default)", "", "unstable", "unstable");
        }
    }
}
