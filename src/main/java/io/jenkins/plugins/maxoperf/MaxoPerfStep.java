package io.jenkins.plugins.maxoperf;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.AbortException;
import hudson.EnvVars;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Computer;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jenkinsci.plugins.structs.describable.CustomDescribableModel;
import org.jenkinsci.plugins.structs.describable.UninstantiatedDescribable;
import org.jenkinsci.plugins.workflow.actions.WarningAction;
import org.jenkinsci.plugins.workflow.graph.FlowNode;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.kohsuke.stapler.DataBoundConstructor;

/**
 * The Pipeline steps. They share every parameter: which of them a command takes is the CLI's decision. Values are
 * passed literally (Groovy already interpolates); unset means not sent.
 */
public abstract class MaxoPerfStep extends Step {
    private final ParamKeys params;

    MaxoPerfStep(ParamKeys params) {
        this.params = params == null ? new ParamKeys() : params;
    }

    public ParamKeys getParams() {
        return params;
    }

    abstract String command();

    @Override
    public StepExecution start(StepContext context) {
        return new Execution(context, command(), params.toArgs());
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

    /** Shared by the step descriptors. */
    public abstract static class MaxoPerfStepDescriptor extends StepDescriptor implements CustomDescribableModel {
        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Set.of(
                    Run.class, FilePath.class, Launcher.class, TaskListener.class, EnvVars.class, FlowNode.class);
        }

        /** Jenkinsfiles name the parameters directly: {@code maxoperfRun(paths: 'a.yml')}. */
        @NonNull
        @Override
        public Map<String, Object> customInstantiate(@NonNull Map<String, Object> arguments) {
            return ParamKeys.nest(arguments);
        }

        @NonNull
        @Override
        public UninstantiatedDescribable customUninstantiate(@NonNull UninstantiatedDescribable ud) {
            Map<String, Object> arguments = ParamKeys.flatten(ud.getArguments());
            // Declarative rejects a step without arguments, so the snippet of an untouched form spells out a default.
            return ud.withArguments(arguments.isEmpty() ? Map.of("onFailure", "failure") : arguments);
        }
    }

    public static final class MaxoPerfRunStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfRunStep(ParamKeys params) {
            super(params);
        }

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
        public MaxoPerfPushStep(ParamKeys params) {
            super(params);
        }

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
        public MaxoPerfApplyStep(ParamKeys params) {
            super(params);
        }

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
        public MaxoPerfPlanStep(ParamKeys params) {
            super(params);
        }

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
        public MaxoPerfExportStep(ParamKeys params) {
            super(params);
        }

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
        public MaxoPerfValidateStep(ParamKeys params) {
            super(params);
        }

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

    public static final class MaxoPerfPreparedReviewStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfPreparedReviewStep(ParamKeys params) {
            super(params);
        }

        @Override
        String command() {
            return "prepared-review";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfPreparedReview";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: review prepared steps";
            }
        }
    }

    public static final class MaxoPerfApprovePreparedStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfApprovePreparedStep(ParamKeys params) {
            super(params);
        }

        @Override
        String command() {
            return "approve-prepared";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfApprovePrepared";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: approve prepared steps";
            }
        }
    }

    public static final class MaxoPerfDeclinePreparedStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfDeclinePreparedStep(ParamKeys params) {
            super(params);
        }

        @Override
        String command() {
            return "decline-prepared";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfDeclinePrepared";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: decline prepared steps";
            }
        }
    }

    public static final class MaxoPerfPreparationStatusStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfPreparationStatusStep(ParamKeys params) {
            super(params);
        }

        @Override
        String command() {
            return "preparation-status";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfPreparationStatus";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: check the stored decision";
            }
        }
    }

    public static final class MaxoPerfPreparationReceiptStep extends MaxoPerfStep {
        @DataBoundConstructor
        public MaxoPerfPreparationReceiptStep(ParamKeys params) {
            super(params);
        }

        @Override
        String command() {
            return "preparation-receipt";
        }

        @Extension
        public static final class DescriptorImpl extends MaxoPerfStepDescriptor {
            @Override
            public String getFunctionName() {
                return "maxoperfPreparationReceipt";
            }

            @NonNull
            @Override
            public String getDisplayName() {
                return "MaxoPerf: read the operation receipt";
            }
        }
    }
}
