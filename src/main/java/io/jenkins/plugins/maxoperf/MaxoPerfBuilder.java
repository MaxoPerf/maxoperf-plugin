package io.jenkins.plugins.maxoperf;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.AbortException;
import hudson.EnvVars;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.BuildListener;
import hudson.model.Item;
import hudson.model.Result;
import hudson.tasks.BuildStepDescriptor;
import hudson.tasks.Builder;
import hudson.util.ListBoxModel;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.sf.json.JSONObject;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.StaplerRequest2;
import org.kohsuke.stapler.verb.POST;

/** The Freestyle build step. Field names are persisted in job configuration: additive only. */
public final class MaxoPerfBuilder extends Builder {
    /** AC2.2: build variables are expanded in these only, never in credential ids or apiBase. */
    private static final List<String> EXPANDED = List.of(
            "paths",
            "testIds",
            "tags",
            "configOverrides",
            "vars",
            "accountId",
            "projectId",
            "workspaceId",
            "target",
            "source",
            "junitFile");

    private final String command;
    private String credentialsId;
    private String accountId;
    private String projectId;
    private String workspaceId;
    private String paths;
    private String testIds;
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
    public MaxoPerfBuilder(String command) {
        this.command = ParamKeys.fix(command) == null ? "run" : command;
    }

    @Override
    public boolean perform(AbstractBuild<?, ?> build, Launcher launcher, BuildListener listener)
            throws InterruptedException, IOException {
        if (!ParamKeys.COMMANDS.contains(command)) {
            throw new AbortException("MaxoPerf: unknown command '" + command + "'");
        }
        FilePath workspace = build.getWorkspace();
        if (workspace == null) {
            throw new AbortException("MaxoPerf: the build has no workspace");
        }
        EnvVars env = build.getEnvironment(listener);
        env.overrideAll(build.getBuildVariables());
        Map<String, Object> args = ParamKeys.collect(this);
        for (String name : EXPANDED) {
            args.computeIfPresent(name, (key, value) -> env.expand((String) value));
        }
        args.values().removeIf(""::equals);
        MaxoPerfExecutor.Outcome outcome =
                new MaxoPerfExecutor(build, workspace, launcher, listener, env).execute(command, args);
        if (outcome.verdict() == Result.UNSTABLE) {
            build.setResult(Result.UNSTABLE);
        }
        return true;
    }

    public String getCommand() {
        return command;
    }

    public String getCredentialsId() {
        return credentialsId;
    }

    @DataBoundSetter
    public void setCredentialsId(String value) {
        credentialsId = ParamKeys.fix(value);
    }

    public String getAccountId() {
        return accountId;
    }

    @DataBoundSetter
    public void setAccountId(String value) {
        accountId = ParamKeys.fix(value);
    }

    public String getProjectId() {
        return projectId;
    }

    @DataBoundSetter
    public void setProjectId(String value) {
        projectId = ParamKeys.fix(value);
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    @DataBoundSetter
    public void setWorkspaceId(String value) {
        workspaceId = ParamKeys.fix(value);
    }

    public String getPaths() {
        return paths;
    }

    @DataBoundSetter
    public void setPaths(String value) {
        paths = ParamKeys.fix(value);
    }

    public String getTestIds() {
        return testIds;
    }

    @DataBoundSetter
    public void setTestIds(String value) {
        testIds = ParamKeys.fix(value);
    }

    public String getTags() {
        return tags;
    }

    @DataBoundSetter
    public void setTags(String value) {
        tags = ParamKeys.fix(value);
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
        target = ParamKeys.fix(value);
    }

    public String getSource() {
        return source;
    }

    @DataBoundSetter
    public void setSource(String value) {
        source = ParamKeys.fix(value);
    }

    public String getLockTimeout() {
        return lockTimeout;
    }

    @DataBoundSetter
    public void setLockTimeout(String value) {
        lockTimeout = ParamKeys.fix(value);
    }

    public String getPrune() {
        return prune;
    }

    @DataBoundSetter
    public void setPrune(String value) {
        prune = ParamKeys.fix(value);
    }

    public String getKind() {
        return kind;
    }

    @DataBoundSetter
    public void setKind(String value) {
        kind = ParamKeys.fix(value);
    }

    public String getResource() {
        return resource;
    }

    @DataBoundSetter
    public void setResource(String value) {
        resource = ParamKeys.fix(value);
    }

    public String getApiBase() {
        return apiBase;
    }

    @DataBoundSetter
    public void setApiBase(String value) {
        apiBase = ParamKeys.fix(value);
    }

    public String getVars() {
        return vars;
    }

    @DataBoundSetter
    public void setVars(String value) {
        vars = ParamKeys.fix(value);
    }

    public String getConfigOverrides() {
        return configOverrides;
    }

    @DataBoundSetter
    public void setConfigOverrides(String value) {
        configOverrides = ParamKeys.fix(value);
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
        failOn = ParamKeys.fix(value);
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
        githubCredentialsId = ParamKeys.fix(value);
    }

    public String getJunitFile() {
        return junitFile;
    }

    @DataBoundSetter
    public void setJunitFile(String value) {
        junitFile = ParamKeys.fix(value);
    }

    public String getOnFailure() {
        return onFailure;
    }

    @DataBoundSetter
    public void setOnFailure(String value) {
        onFailure = ParamKeys.fix(value);
    }

    @Extension
    public static final class DescriptorImpl extends BuildStepDescriptor<Builder> {
        @Override
        @SuppressWarnings("rawtypes")
        public boolean isApplicable(Class<? extends AbstractProject> jobType) {
            return true;
        }

        @NonNull
        @Override
        public String getDisplayName() {
            return "MaxoPerf Load Test";
        }

        @Override
        public Builder newInstance(StaplerRequest2 req, @NonNull JSONObject formData) throws FormException {
            return super.newInstance(req, ParamKeys.dropDefaults(formData));
        }

        @POST
        public ListBoxModel doFillCommandItems(@AncestorInPath Item item) {
            ListBoxModel items = new ListBoxModel();
            ParamKeys.COMMANDS.forEach(items::add);
            return Forms.allowed(item) ? items : new ListBoxModel();
        }

        @POST
        public ListBoxModel doFillCredentialsIdItems(@AncestorInPath Item item, @QueryParameter String credentialsId) {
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
