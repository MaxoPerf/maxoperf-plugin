package io.jenkins.plugins.maxoperf;

import com.cloudbees.plugins.credentials.CredentialsProvider;
import hudson.AbortException;
import hudson.EnvVars;
import hudson.FilePath;
import hudson.Launcher;
import hudson.Proc;
import hudson.model.Result;
import hudson.model.Run;
import hudson.model.TaskListener;
import hudson.remoting.VirtualChannel;
import hudson.slaves.WorkspaceList;
import hudson.util.ArgumentListBuilder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jenkins.MasterToSlaveFileCallable;
import org.jenkinsci.plugins.plaincredentials.StringCredentials;

/**
 * Pipeline steps and the Freestyle builder both end here: resolve credentials, install the CLI into a private temp dir on
 * the agent, run {@code maxoperf ci} with a params file and read its result file. No run, sync or gate logic.
 */
final class MaxoPerfExecutor {
    static final String DEFAULT_CLI_PACKAGE = "@maxoperf/cli@1";
    static final Pattern CLI_PACKAGE = Pattern.compile("^(?!-)[@A-Za-z0-9._~:/\\\\ -]+$");
    /** How long an aborted build waits for the CLI to cancel its runs. Not final for tests only. */
    static long abortWaitSeconds = 30;

    private static final List<String> SECRET_ENV =
            List.of("MAXOPERF_API_KEY", "MAXOPERF_ACCOUNT_ID", "MAXOPERF_GITHUB_TOKEN");

    record Outcome(Map<String, Object> result, Result verdict, String message) {}

    private final Run<?, ?> run;
    private final FilePath workspace;
    private final Launcher launcher;
    private final TaskListener listener;
    private final EnvVars env;

    MaxoPerfExecutor(Run<?, ?> run, FilePath workspace, Launcher launcher, TaskListener listener, EnvVars env) {
        this.run = run;
        this.workspace = workspace;
        this.launcher = launcher;
        this.listener = listener;
        this.env = env;
    }

    /** Exit 0 passes; 1 (gate) and 4 (pending plan) may be softened to unstable; everything else fails. */
    static Result verdict(int exitCode, String onFailure) {
        if (exitCode == 0) {
            return Result.SUCCESS;
        }
        return (exitCode == 1 || exitCode == 4) && "unstable".equals(onFailure) ? Result.UNSTABLE : Result.FAILURE;
    }

    static ArgumentListBuilder installCommand(String npm, String dir, String cliPackage, boolean unix) {
        ArgumentListBuilder args = new ArgumentListBuilder(
                npm, "install", "--prefix", dir, cliPackage, "--no-audit", "--no-fund", "--ignore-scripts");
        // npm is npm.cmd on Windows: let Jenkins do the cmd.exe quoting.
        return unix ? args : args.toWindowsCommand();
    }

    /** Throws {@link AbortException} for a FAILURE verdict and for anything that stops the CLI from answering. */
    Outcome execute(String command, Map<String, Object> args) throws IOException, InterruptedException {
        MaxoPerfGlobalConfiguration global = MaxoPerfGlobalConfiguration.get();
        String onFailure = (String) args.getOrDefault("onFailure", "failure");
        if (!onFailure.equals("failure") && !onFailure.equals("unstable")) {
            throw new AbortException("MaxoPerf: onFailure must be 'failure' or 'unstable' (got '" + onFailure + "')");
        }
        String stepCredentials = (String) args.get("credentialsId");
        String stepApiBase = (String) args.get("apiBase");
        if (stepApiBase != null
                && stepCredentials == null
                && !Params.effectiveApiBase(stepApiBase).equals(Params.effectiveApiBase(global.getApiBase()))) {
            throw new AbortException(
                    "MaxoPerf: apiBase differs from the global one, set credentialsId on this step");
        }
        String credentialsId = stepCredentials != null ? stepCredentials : global.getCredentialsId();
        if (credentialsId == null) {
            throw new AbortException("MaxoPerf: no credentialsId set (step or Manage Jenkins → System)");
        }
        String githubCredentialsId = (String) args.get("githubCredentialsId");
        if (Boolean.TRUE.equals(args.get("prComment")) && githubCredentialsId == null) {
            throw new AbortException("MaxoPerf: prComment needs githubCredentialsId");
        }
        String cliPackage = global.getCliPackage() != null ? global.getCliPackage() : DEFAULT_CLI_PACKAGE;
        if (!CLI_PACKAGE.matcher(cliPackage).matches()) {
            throw new AbortException("MaxoPerf: invalid cliPackage in Manage Jenkins → System: " + cliPackage);
        }

        EnvVars cliEnv = new EnvVars(env);
        cliEnv.put("MAXOPERF_API_KEY", secret(credentialsId));
        String accountId = args.containsKey("accountId") ? (String) args.get("accountId") : global.getAccountId();
        if (accountId != null) {
            cliEnv.put("MAXOPERF_ACCOUNT_ID", accountId);
        }
        if (githubCredentialsId != null) {
            cliEnv.put("MAXOPERF_GITHUB_TOKEN", secret(githubCredentialsId));
        }
        // Env, not params: a flag would outrank the repository's targets and file placement.
        putIfUnset(cliEnv, "MAXOPERF_PROJECT_ID", global.getProjectId());
        putIfUnset(cliEnv, "MAXOPERF_WORKSPACE_ID", global.getWorkspaceId());
        if (stepCredentials == null) {
            // The apiBase guard must also hold against a job that sets the variable the CLI falls back to.
            cliEnv.put("MAXOPERF_API_BASE", Params.effectiveApiBase(global.getApiBase()));
        }

        EnvVars toolEnv = new EnvVars(env);
        SECRET_ENV.forEach(toolEnv::remove);
        String node = requireNode(toolEnv);

        FilePath tmp = WorkspaceList.tempDir(workspace);
        if (tmp == null) {
            throw new AbortException("MaxoPerf: the workspace has no temporary directory");
        }
        workspace.mkdirs();
        tmp.mkdirs();
        // ws@tmp is shared with other steps: only this private directory is ever deleted.
        FilePath dir = tmp.createTempDir("maxoperf", "");
        try {
            install(dir, cliPackage, toolEnv);
            Map<String, String> params = Params.build(command, args, global.getApiBase(), run.getNumber());
            FilePath paramsFile = dir.child("params.json");
            paramsFile.write(Params.toJson(params), "UTF-8");
            return runCli(command, args, node, dir, cliEnv, onFailure);
        } finally {
            cleanup("delete " + dir.getRemote(), dir::deleteRecursive);
        }
    }

    private interface Cleanup {
        void run() throws IOException, InterruptedException;
    }

    /** A failed cleanup is a warning: it must not replace the step's own result or exception. */
    private void cleanup(String what, Cleanup action) {
        try {
            action.run();
        } catch (IOException | RuntimeException e) {
            listener.getLogger().println("MaxoPerf: warning, could not " + what + ": " + e);
        } catch (InterruptedException e) {
            listener.getLogger().println("MaxoPerf: warning, interrupted, could not " + what);
            Thread.currentThread().interrupt();
        }
    }

    private Outcome runCli(
            String command, Map<String, Object> args, String node, FilePath dir, EnvVars cliEnv, String onFailure)
            throws IOException, InterruptedException {
        FilePath resultFile = dir.child("result.json");
        FilePath abortFile = dir.child("abort");
        ArgumentListBuilder cli = new ArgumentListBuilder(
                node,
                dir.child("node_modules/@maxoperf/cli/dist/maxoperf.js").getRemote(),
                "ci",
                dir.child("params.json").getRemote(),
                "--result",
                resultFile.getRemote(),
                "--abort-file",
                abortFile.getRemote());
        boolean cancellable = "run".equals(command)
                && !Boolean.FALSE.equals(args.get("wait"))
                && !Boolean.FALSE.equals(args.get("cancelOnAbort"));
        TailStream stderr = new TailStream(listener.getLogger());
        Proc proc = launcher.launch()
                .cmds(cli)
                .envs(cliEnv)
                .pwd(workspace)
                .quiet(true)
                .stdout(OutputStream.nullOutputStream())
                .stderr(stderr)
                .start();
        int exit = await(proc, cancellable ? abortFile : null);
        Map<String, Object> result = CliResult.read(resultFile, exit, stderr.tail());

        String message = String.valueOf(result.getOrDefault("message", ""));
        if (!"run".equals(command)) {
            String output = String.valueOf(result.getOrDefault("output", ""));
            if (!output.isEmpty() && !command.equals("prepared-review") && !command.equals("preparation-receipt")) {
                listener.getLogger().println(output);
            }
        } else {
            MaxoPerfBuildAction.record(run, result);
        }
        if (!message.isEmpty()) {
            listener.getLogger().println(message);
        }
        Result verdict = verdict(exit, onFailure);
        if (verdict == Result.FAILURE) {
            throw new AbortException(message.isEmpty() ? "MaxoPerf: exit " + exit + ": " + stderr.tail() : message);
        }
        return new Outcome(result, verdict, message);
    }

    /**
     * Never {@code join()} a live process: join kills it on interrupt. On abort the CLI is asked, through the abort file,
     * to cancel its runs and gets time to do so before it is killed.
     */
    private int await(Proc proc, FilePath abortFile) throws IOException, InterruptedException {
        try {
            while (proc.isAlive()) {
                Thread.sleep(200);
            }
            return proc.join();
        } catch (InterruptedException aborted) {
            if (abortFile != null) {
                listener.getLogger().println("MaxoPerf: aborting, cancelling the runs this step started");
                cleanup(
                        "cancel through the CLI; runs may still be running, check the MaxoPerf console",
                        () -> awaitCancel(proc, abortFile));
            }
            throw aborted;
        } finally {
            cleanup("stop the CLI process", () -> {
                if (proc.isAlive()) {
                    proc.kill();
                }
            });
        }
    }

    /**
     * Gives the CLI until the deadline to cancel and exit. Every {@code stop()} and repeated abort click interrupts
     * again: those are swallowed, or the CLI would be killed mid-cancel. The caller rethrows the first interrupt.
     */
    private void awaitCancel(Proc proc, FilePath abortFile) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(abortWaitSeconds);
        boolean asked = false;
        while (System.nanoTime() < deadline) {
            try {
                if (!asked) {
                    abortFile.write("abort", "UTF-8");
                    asked = true;
                }
                if (!proc.isAlive()) {
                    // join drains stderr: on a remote agent the CLI's last lines would otherwise be lost.
                    proc.join();
                    return;
                }
                Thread.sleep(200);
            } catch (InterruptedException again) {
                // keep waiting until the same deadline
            }
        }
        listener.getLogger()
                .println("MaxoPerf: the CLI did not stop in " + abortWaitSeconds
                        + " s; runs may still be running, check the MaxoPerf console");
    }

    private String secret(String credentialsId) throws AbortException {
        StringCredentials credentials =
                CredentialsProvider.findCredentialById(credentialsId, StringCredentials.class, run);
        if (credentials == null) {
            throw new AbortException("MaxoPerf: no Secret text credential with id '" + credentialsId + "'");
        }
        return credentials.getSecret().getPlainText();
    }

    private void putIfUnset(EnvVars target, String name, String value) {
        if (value != null && env.getOrDefault(name, "").isEmpty()) {
            target.put(name, value);
        }
    }

    private String requireNode(EnvVars toolEnv) throws IOException, InterruptedException {
        String node = which("node");
        String found = "none";
        if (node != null) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Proc proc = launcher.launch()
                    .cmds(node, "--version")
                    .envs(toolEnv)
                    .quiet(true)
                    .stdout(out)
                    .stderr(OutputStream.nullOutputStream())
                    .start();
            await(proc, null);
            found = out.toString(StandardCharsets.UTF_8).trim();
            Matcher version = Pattern.compile("^v(\\d+)\\.").matcher(found);
            if (version.find() && Integer.parseInt(version.group(1)) >= 20) {
                return node;
            }
        }
        throw new AbortException("MaxoPerf: Node.js 20+ is required on the agent (found: " + found + ")");
    }

    private void install(FilePath dir, String cliPackage, EnvVars toolEnv) throws IOException, InterruptedException {
        String npm = which(launcher.isUnix() ? "npm" : "npm.cmd");
        if (npm == null) {
            throw new AbortException("MaxoPerf: npm was not found on the agent's PATH");
        }
        Proc proc = launcher.launch()
                .cmds(installCommand(npm, dir.getRemote(), cliPackage, launcher.isUnix()))
                .envs(toolEnv)
                .pwd(dir)
                .quiet(true)
                .stdout(listener.getLogger())
                .stderr(listener.getLogger())
                .start();
        int exit = await(proc, null);
        if (exit != 0) {
            throw new AbortException("MaxoPerf: could not install " + cliPackage + " (npm exit " + exit + ")");
        }
    }

    private String which(String name) throws IOException, InterruptedException {
        String file = !launcher.isUnix() && "node".equals(name) ? "node.exe" : name;
        return workspace.act(new Which(file, env.get("PATH")));
    }

    /** The JVM would search its own PATH, not the step's ({@code tools}, {@code withEnv}): search it on the agent. */
    private static final class Which extends MasterToSlaveFileCallable<String> {
        private static final long serialVersionUID = 1L;

        private final String name;
        private final String path;

        Which(String name, String path) {
            this.name = name;
            this.path = path;
        }

        @Override
        public String invoke(File workspace, VirtualChannel channel) {
            String search = path != null ? path : System.getenv("PATH");
            if (search == null) {
                return null;
            }
            for (String dir : search.split(File.pathSeparator)) {
                File candidate = new File(dir, name);
                // Relative entries would run files out of the workspace.
                if (new File(dir).isAbsolute() && candidate.isFile() && candidate.canExecute()) {
                    return candidate.getPath();
                }
            }
            return null;
        }
    }

    /** Copies the CLI's stderr to the build log and remembers its end for the error message. */
    private static final class TailStream extends OutputStream {
        private static final int KEEP = 4096;

        private final OutputStream log;
        private final ByteArrayOutputStream last = new ByteArrayOutputStream();

        TailStream(OutputStream log) {
            this.log = log;
        }

        @Override
        public synchronized void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public synchronized void write(byte[] bytes, int offset, int length) throws IOException {
            log.write(bytes, offset, length);
            last.write(bytes, offset, length);
            if (last.size() > 2 * KEEP) {
                byte[] all = last.toByteArray();
                last.reset();
                last.write(all, all.length - KEEP, KEEP);
            }
        }

        @Override
        public void flush() throws IOException {
            log.flush();
        }

        synchronized String tail() {
            List<String> lines = last.toString(StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .toList();
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 3), lines.size()));
        }
    }
}
