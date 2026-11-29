package io.jenkins.plugins.maxoperf;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.AbortException;
import hudson.EnvVars;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Computer;
import hudson.model.Item;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.util.ListBoxModel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.StaplerRequest2;
import org.kohsuke.stapler.verb.POST;

/**
 * The six Pipeline steps. They share every parameter: which of them a command takes is the CLI's decision. Values are
 * passed literally (Groovy already interpolates); unset means not sent.
 */
public abstract class MaxoPerfStep extends Step {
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

    abstract String command();

    @Override
    public StepExecution start(StepContext context) {
        return new Execution(context, command(), ParamKeys.collect(this));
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

    /** Runs on a worker thread. Not resumable across a controller restart (the MaxoPerf run itself continues). */
    private static final class Execution extends StepExecution {
        private static final long serialVersionUID = 1L;

        private final String command;
        // String, Boolean and Integer values; never secrets.
        private final LinkedHashMap<String, Object> args;
        private transient Thread worker;
        private transient Throwable stopCause;

        Execution(StepContext context, String command, Map<String, Object> args) {
            super(context);
            this.command = command;
            this.args = new LinkedHashMap<>(args);
        }

        @Override
        public boolean start() {
            Computer.threadPoolForRemoting.submit(this::work);
            return false;
        }

        /**
         * Only interrupts: reporting the failure here would end the enclosing {@code node} block and kill the CLI before
         * it cancelled its runs. The worker reports once its abort handling is done. Never waits (CPS thread).
         */
        @Override
        public synchronized void stop(@NonNull Throwable cause) {
            stopCause = cause;
            if (worker != null) {
                worker.interrupt();
            } else {
                getContext().onFailure(cause);
            }
        }

        @Override
        public void onResume() {
            getContext()
                    .onFailure(new AbortException(
                            "MaxoPerf: the controller restarted; the step cannot resume (the MaxoPerf run continues)"));
        }

        private void work() {
            synchronized (this) {
                if (stopCause != null) {
                    return;
                }
                worker = Thread.currentThread();
            }
            try {
                getContext().onSuccess(execute());
            } catch (Throwable e) {
                // an Error too: uncaught, the Pipeline step would hang forever
                Throwable cause;
                synchronized (this) {
                    cause = stopCause != null ? stopCause : e;
                }
                getContext().onFailure(cause);
            } finally {
                synchronized (this) {
                    worker = null;
                    Thread.interrupted();
                }
            }
        }

        private Map<String, Object> execute() throws Exception {
            StepContext context = getContext();
            Run<?, ?> run = context.get(Run.class);
            MaxoPerfExecutor.Outcome outcome = new MaxoPerfExecutor(
                            run,
                            context.get(FilePath.class),
                            context.get(Launcher.class),
                            context.get(TaskListener.class),
                            context.get(EnvVars.class))
                    .execute(command, args);
            if (outcome.verdict() == Result.UNSTABLE) {
                run.setResult(Result.UNSTABLE);
                context.get(FlowNode.class)
                        .addOrReplaceAction(new WarningAction(Result.UNSTABLE).withMessage(outcome.message()));
            }
            return outcome.result();
        }
    }

    /** Shared by the six descriptors. */
    public abstract static class MaxoPerfStepDescriptor extends StepDescriptor {
        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Set.of(
                    Run.class, FilePath.class, Launcher.class, TaskListener.class, EnvVars.class, FlowNode.class);
        }

        @Override
        public Step newInstance(StaplerRequest2 req, @NonNull JSONObject formData) throws FormException {
            return (Step) super.newInstance(req, ParamKeys.dropDefaults(formData));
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

    public static final class MaxoPerfRunStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfRunStep() {}

        @Override
        String command() {
            return "run";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfRun";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: run load and browser tests";
            }
        }
    }

    public static final class MaxoPerfPushStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfPushStep() {}

        @Override
        String command() {
            return "push";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfPush";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: push resource files";
            }
        }
    }

    public static final class MaxoPerfApplyStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfApplyStep() {}

        @Override
        String command() {
            return "apply";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfApply";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: apply resource files";
            }
        }
    }

    public static final class MaxoPerfPlanStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfPlanStep() {}

        @Override
        String command() {
            return "plan";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfPlan";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: plan resource changes";
            }
        }
    }

    public static final class MaxoPerfExportStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfExportStep() {}

        @Override
        String command() {
            return "export";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfExport";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: export a resource";
            }
        }
    }

    public static final class MaxoPerfValidateStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfValidateStep() {}

        @Override
        String command() {
            return "validate";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfValidate";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: validate resource files";
            }
        }
    }
}
