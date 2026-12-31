package io.jenkins.plugins.maxoperf;

import com.thoughtworks.xstream.converters.Converter;
import com.thoughtworks.xstream.converters.MarshallingContext;
import com.thoughtworks.xstream.converters.UnmarshallingContext;
import com.thoughtworks.xstream.io.HierarchicalStreamReader;
import com.thoughtworks.xstream.io.HierarchicalStreamWriter;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.AbortException;
import hudson.EnvVars;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.PluginWrapper;
import hudson.model.AbstractBuild;
import hudson.model.AbstractProject;
import hudson.model.BuildListener;
import hudson.model.Item;
import hudson.model.Result;
import hudson.tasks.BuildStepDescriptor;
import hudson.tasks.Builder;
import hudson.util.ListBoxModel;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jenkins.model.Jenkins;
import org.kohsuke.stapler.AncestorInPath;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.verb.POST;

/** The Freestyle build step. Parameter names are persisted in job configuration: additive only. */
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
    private final ParamKeys params;

    @DataBoundConstructor
    public MaxoPerfBuilder(String command, ParamKeys params) {
        this.command = ParamKeys.fix(command) == null ? "run" : command;
        this.params = params == null ? new ParamKeys() : params;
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
        Map<String, Object> args = params.toArgs();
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

    public ParamKeys getParams() {
        return params;
    }

    /** Keeps {@code command} and the parameters side by side in config.xml, the format of the jobs saved by 1.0.x. */
    public static final class ConverterImpl implements Converter {
        @Override
        @SuppressWarnings("rawtypes")
        public boolean canConvert(Class type) {
            return type == MaxoPerfBuilder.class;
        }

        @Override
        public void marshal(Object source, HierarchicalStreamWriter writer, MarshallingContext context) {
            MaxoPerfBuilder builder = (MaxoPerfBuilder) source;
            PluginWrapper plugin = Jenkins.get().getPluginManager().whichPlugin(MaxoPerfBuilder.class);
            if (plugin != null) {
                writer.addAttribute("plugin", plugin.getShortName() + "@" + plugin.getVersionNumber());
            }
            Map<String, Object> saved = new LinkedHashMap<>();
            saved.put("command", builder.command);
            saved.putAll(builder.params.toArgs());
            saved.forEach((name, value) -> {
                writer.startNode(name);
                writer.setValue(String.valueOf(value));
                writer.endNode();
            });
        }

        @Override
        public Object unmarshal(HierarchicalStreamReader reader, UnmarshallingContext context) {
            String command = null;
            ParamKeys params = new ParamKeys();
            while (reader.hasMoreChildren()) {
                reader.moveDown();
                if ("command".equals(reader.getNodeName())) {
                    command = reader.getValue();
                } else {
                    params.load(reader.getNodeName(), reader.getValue());
                }
                reader.moveUp();
            }
            return new MaxoPerfBuilder(command, params);
        }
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

        @POST
        public ListBoxModel doFillCommandItems(@AncestorInPath Item item) {
            ListBoxModel items = new ListBoxModel();
            ParamKeys.COMMANDS.forEach(items::add);
            return Forms.allowed(item) ? items : new ListBoxModel();
        }
    }
}
