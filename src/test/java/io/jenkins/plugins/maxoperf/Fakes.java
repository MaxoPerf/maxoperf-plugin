package io.jenkins.plugins.maxoperf;

import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import hudson.FilePath;
import hudson.util.Secret;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.sf.json.JSONObject;
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jvnet.hudson.test.JenkinsRule;

/** Global setup against the fake CLI package in src/test/resources/fake-cli, and access to what it recorded. */
final class Fakes {
    static final String API_KEY = "mpak_TEST_SECRET_KEY";

    private Fakes() {}

    static MaxoPerfGlobalConfiguration configure() throws Exception {
        secret("key", API_KEY);
        MaxoPerfGlobalConfiguration global = MaxoPerfGlobalConfiguration.get();
        global.setCredentialsId("key");
        global.setAccountId("acn-global");
        global.setCliPackage(new File("target/test-classes/fake-cli").getAbsolutePath());
        return global;
    }

    static void secret(String id, String value) throws Exception {
        SystemCredentialsProvider provider = SystemCredentialsProvider.getInstance();
        provider.getCredentials()
                .add(new StringCredentialsImpl(CredentialsScope.GLOBAL, id, "", Secret.fromString(value)));
        provider.save();
    }

    static WorkflowJob pipeline(JenkinsRule j, String script) throws Exception {
        WorkflowJob job = j.createProject(WorkflowJob.class);
        job.setDefinition(new CpsFlowDefinition(script, true));
        return job;
    }

    /** Fake CLI calls made in a directory, oldest first. Params files are kept for the schema check of the build. */
    static List<JSONObject> records(FilePath directory) throws Exception {
        FilePath records = directory.child("fake-cli-records");
        List<JSONObject> out = new ArrayList<>();
        if (!records.exists()) {
            return out;
        }
        List<FilePath> files = new ArrayList<>(records.list());
        files.sort(Comparator.comparing(FilePath::getName));
        Path keep = Files.createDirectories(Path.of("target", "recorded-params"));
        for (FilePath file : files) {
            JSONObject record = JSONObject.fromObject(file.readToString());
            out.add(record);
            Files.writeString(
                    Files.createTempFile(keep, "params", ".json"),
                    record.getJSONObject("params").toString(),
                    StandardCharsets.UTF_8);
        }
        return out;
    }
}
