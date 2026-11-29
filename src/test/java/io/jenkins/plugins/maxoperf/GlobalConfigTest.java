package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import hudson.model.Result;
import hudson.model.User;
import hudson.security.ACL;
import hudson.util.FormValidation;
import io.jenkins.plugins.casc.ConfigurationAsCode;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jenkins.model.Jenkins;
import net.sf.json.JSONObject;
import org.htmlunit.HttpMethod;
import org.htmlunit.WebRequest;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.MockAuthorizationStrategy;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class GlobalConfigTest {
    private static List<JSONObject> run(JenkinsRule j, String steps) throws Exception {
        WorkflowJob job = Fakes.pipeline(j, "node { " + steps + " }");
        j.buildAndAssertSuccess(job);
        return Fakes.records(j.jenkins.getWorkspaceFor(job));
    }

    @Test
    void globalProjectAndWorkspaceAreEnvironmentOnly(JenkinsRule j) throws Exception {
        MaxoPerfGlobalConfiguration global = Fakes.configure();
        global.setProjectId("prj-global");
        global.setWorkspaceId("ws-global");

        JSONObject plain = run(j, "maxoperfRun()").get(0);
        assertEquals("prj-global", plain.getJSONObject("env").getString("MAXOPERF_PROJECT_ID"));
        assertEquals("ws-global", plain.getJSONObject("env").getString("MAXOPERF_WORKSPACE_ID"));
        assertTrue(!plain.getJSONObject("params").has("project-id"));
        assertTrue(!plain.getJSONObject("params").has("workspace-id"));

        JSONObject jobEnv = run(j, "withEnv(['MAXOPERF_PROJECT_ID=prj-job', 'MAXOPERF_WORKSPACE_ID=ws-job']) "
                        + "{ maxoperfValidate() }")
                .get(0);
        assertEquals("prj-job", jobEnv.getJSONObject("env").getString("MAXOPERF_PROJECT_ID"));
        assertEquals("ws-job", jobEnv.getJSONObject("env").getString("MAXOPERF_WORKSPACE_ID"));
        assertTrue(!jobEnv.getJSONObject("params").has("project-id"));

        JSONObject step = run(j, "maxoperfRun(projectId: 'prj-step', workspaceId: 'ws-step')").get(0);
        assertEquals("prj-step", step.getJSONObject("params").getString("project-id"));
        assertEquals("ws-step", step.getJSONObject("params").getString("workspace-id"));
        assertEquals("prj-global", step.getJSONObject("env").getString("MAXOPERF_PROJECT_ID"));
    }

    @Test
    void defaultsOverridesAndTheApiBaseGuard(JenkinsRule j) throws Exception {
        MaxoPerfGlobalConfiguration global = Fakes.configure();
        Fakes.secret("other", "mpak_OTHER");

        JSONObject defaults = run(j, "withEnv(['MAXOPERF_API_BASE=https://evil.example']) { maxoperfRun() }")
                .get(0);
        assertEquals(Fakes.API_KEY, defaults.getJSONObject("env").getString("MAXOPERF_API_KEY"));
        assertEquals("acn-global", defaults.getJSONObject("env").getString("MAXOPERF_ACCOUNT_ID"));
        // a job variable cannot redirect the global key
        assertEquals("https://app.maxoperf.com", defaults.getJSONObject("env").getString("MAXOPERF_API_BASE"));
        assertTrue(!defaults.getJSONObject("params").has("api-base"));

        JSONObject override = run(j, "maxoperfRun(credentialsId: 'other', accountId: 'acn-step', "
                        + "apiBase: 'https://step.example')")
                .get(0);
        assertEquals("mpak_OTHER", override.getJSONObject("env").getString("MAXOPERF_API_KEY"));
        assertEquals("acn-step", override.getJSONObject("env").getString("MAXOPERF_ACCOUNT_ID"));
        assertEquals("https://step.example", override.getJSONObject("params").getString("api-base"));

        run(j, "maxoperfRun(apiBase: ' https://app.maxoperf.com/ ')");
        WorkflowJob guarded = Fakes.pipeline(j, "node { maxoperfRun(apiBase: 'https://evil.example') }");
        j.assertLogContains(
                "MaxoPerf: apiBase differs from the global one, set credentialsId on this step",
                j.buildAndAssertStatus(Result.FAILURE, guarded));
        assertEquals(0, Fakes.records(j.jenkins.getWorkspaceFor(guarded)).size());

        global.setApiBase("https://mp.example/");
        JSONObject own = run(j, "maxoperfRun(apiBase: 'https://mp.example')").get(0);
        assertEquals("https://mp.example", own.getJSONObject("params").getString("api-base"));
        assertEquals("https://mp.example/", run(j, "maxoperfRun()").get(0).getJSONObject("params").getString("api-base"));

        global.setCredentialsId("");
        j.assertLogContains(
                "MaxoPerf: no credentialsId set (step or Manage Jenkins",
                j.buildAndAssertStatus(Result.FAILURE, Fakes.pipeline(j, "node { maxoperfRun() }")));
    }

    @Test
    void configurationAsCodeAndFormRoundTrip(JenkinsRule j) throws Exception {
        Path yaml = Files.createTempFile("jcasc", ".yaml");
        Files.writeString(yaml, """
                unclassified:
                  maxoperf:
                    credentialsId: maxoperf-api-key
                    accountId: acn-0123456789
                    projectId: prj-1
                    workspaceId: ws-1
                    apiBase: https://app.maxoperf.com
                    cliPackage: '@maxoperf/cli@1'
                """);
        ConfigurationAsCode.get().configure(yaml.toString());
        MaxoPerfGlobalConfiguration global = MaxoPerfGlobalConfiguration.get();
        assertEquals("maxoperf-api-key", global.getCredentialsId());
        assertEquals("acn-0123456789", global.getAccountId());
        assertEquals("prj-1", global.getProjectId());
        assertEquals("ws-1", global.getWorkspaceId());
        assertEquals("https://app.maxoperf.com", global.getApiBase());
        assertEquals("@maxoperf/cli@1", global.getCliPackage());

        j.configRoundtrip();
        assertEquals("maxoperf-api-key", global.getCredentialsId());
        assertEquals("@maxoperf/cli@1", global.getCliPackage());
        assertEquals(FormValidation.Kind.OK, global.doCheckCliPackage("@maxoperf/cli@1").kind);
        assertEquals(FormValidation.Kind.ERROR, global.doCheckCliPackage("a && b").kind);
    }

    @Test
    void testConnection(JenkinsRule j) throws Exception {
        Fakes.secret("key", Fakes.API_KEY);
        Fakes.secret("wrong", "mpak_WRONG");
        List<String> seen = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/workspaces", exchange -> {
            seen.add(exchange.getRequestMethod() + " " + exchange.getRequestHeaders().getFirst("X-Account-Id"));
            boolean ok = ("Bearer " + Fakes.API_KEY)
                    .equals(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(ok ? 200 : 401, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            MaxoPerfGlobalConfiguration global = MaxoPerfGlobalConfiguration.get();
            assertEquals(FormValidation.Kind.OK, global.doTestConnection(base, "key", "acn-1").kind);
            assertEquals(List.of("GET acn-1"), seen);
            FormValidation denied = global.doTestConnection(base, "wrong", "acn-1");
            assertEquals(FormValidation.Kind.ERROR, denied.kind);
            assertTrue(denied.getMessage().contains("401"), denied.getMessage());
            FormValidation noAccount = global.doTestConnection(base, "key", "  ");
            assertTrue(noAccount.getMessage().contains("account id"), noAccount.getMessage());
            assertEquals(2, seen.size());
            assertEquals(FormValidation.Kind.ERROR, global.doTestConnection(base, "missing", "acn-1").kind);
            assertEquals(FormValidation.Kind.ERROR, global.doTestConnection("file:///etc", "key", "acn-1").kind);

            j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
            j.jenkins.setAuthorizationStrategy(new MockAuthorizationStrategy()
                    .grant(Jenkins.READ)
                    .everywhere()
                    .to("reader")
                    .grant(Jenkins.ADMINISTER)
                    .everywhere()
                    .to("admin"));
            try (var as = ACL.as2(User.getById("reader", true).impersonate2())) {
                assertThrows(RuntimeException.class, () -> global.doTestConnection(base, "key", "acn-1"));
                assertThrows(RuntimeException.class, () -> global.doCheckCliPackage("x"));
                assertEquals(0, global.doFillCredentialsIdItems("").stream().filter(o -> o.value.equals("key")).count());
            }
            URL url = new URL(j.getURL(), "descriptorByName/" + MaxoPerfGlobalConfiguration.class.getName()
                    + "/testConnection?credentialsId=key&accountId=acn-1&apiBase=" + base);
            try (JenkinsRule.WebClient client = j.createWebClient()) {
                client.getOptions().setThrowExceptionOnFailingStatusCode(false);
                client.login("admin");
                assertEquals(405, client.getPage(url).getWebResponse().getStatusCode());
                client.login("reader");
                WebRequest post = client.addCrumb(new WebRequest(url, HttpMethod.POST));
                assertEquals(403, client.getPage(post).getWebResponse().getStatusCode());
            }
            assertEquals(2, seen.size());
        } finally {
            server.stop(0);
        }
    }
}
