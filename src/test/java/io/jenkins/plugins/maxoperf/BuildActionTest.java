package io.jenkins.plugins.maxoperf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hudson.model.Result;
import hudson.model.User;
import java.util.Map;
import jenkins.model.experimentalflags.UserExperimentalFlagsProperty;
import org.htmlunit.html.HtmlPage;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class BuildActionTest {
    @Test
    void rowsAccumulateAreEscapedAndSurviveReload(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowJob job = Fakes.pipeline(j, """
                node {
                  maxoperfRun()
                  withEnv(['FAKE_EXIT=1']) { maxoperfRun(onFailure: 'unstable') }
                  maxoperfPlan()
                }
                """);
        WorkflowRun run = j.buildAndAssertStatus(Result.UNSTABLE, job);
        assertPanel(j, run);
        assertIcon(j, run);

        String name = job.getFullName();
        j.jenkins.reload();
        WorkflowRun reloaded = j.jenkins.getItemByFullName(name, WorkflowJob.class).getBuildByNumber(1);
        assertEquals(3, reloaded.getAction(MaxoPerfBuildAction.class).getRows().size());
        assertPanel(j, reloaded);
    }

    /** The new build page is a per-user option: it links the results, which keep its tab bar. */
    @Test
    void theResultsOpenInsideTheNewBuildPage(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowRun run = j.buildAndAssertSuccess(Fakes.pipeline(j, "node { maxoperfRun() }"));
        j.jenkins.setSecurityRealm(j.createDummySecurityRealm());
        User.getById("alice", true)
                .addProperty(new UserExperimentalFlagsProperty(Map.of("new-build-page.flag", "true")));
        try (JenkinsRule.WebClient client = j.createWebClient().login("alice")) {
            HtmlPage build = client.getPage(run);
            assertEquals(1, build.querySelectorAll(".app-build-tabs").size(), "the new build page is on");
            assertFalse(build.getByXPath("//a[contains(@href,'maxoperf')]").isEmpty(), "link to the results");
            HtmlPage page = client.getPage(run, "maxoperf/");
            assertEquals(1, page.querySelectorAll(".app-build-tabs").size(), "tab bar on the results page");
            assertEquals(1, page.querySelectorAll(".app-build-content #maxoperf-results").size());
        }
    }

    /** A symbol, not an image file (jenkins.io hosting check), drawn on the build page's side panel and summary. */
    private static void assertIcon(JenkinsRule j, WorkflowRun run) throws Exception {
        assertEquals(
                "symbol-stats-chart-outline plugin-ionicons-api",
                run.getAction(MaxoPerfBuildAction.class).getIconFileName());
        try (JenkinsRule.WebClient client = j.createWebClient()) {
            String html = client.getPage(run).getWebResponse().getContentAsString();
            // The symbol resolved to inline SVG in both places, so its name never ends up in an image URL.
            assertFalse(html.matches("(?s).*src=\"[^\"]*symbol-stats-chart.*"), html);
            assertFalse(html.contains("graph.png"), html);
            HtmlPage page = client.getPage(run);
            assertFalse(
                    page.getByXPath("//a[contains(@href,'maxoperf')]//*[local-name()='svg']").isEmpty(),
                    "side panel icon");
            assertFalse(
                    page.getByXPath("//tr[@class='app-summary'][.//a[@href='maxoperf/']]//*[local-name()='svg']")
                            .isEmpty(),
                    "summary icon");
        }
        // A misspelled symbol renders a placeholder SVG, so also require the file itself.
        assertNotNull(BuildActionTest.class.getResource("/images/symbols/stats-chart-outline.svg"));
    }

    private static void assertPanel(JenkinsRule j, WorkflowRun run) throws Exception {
        try (JenkinsRule.WebClient client = j.createWebClient()) {
            HtmlPage page = client.getPage(run, "maxoperf/");
            assertEquals(1, page.querySelectorAll("#maxoperf-results").size());
            assertEquals(3, page.querySelectorAll("tr.maxoperf-test-row").size());
            assertEquals(0, page.querySelectorAll("table table").size(), "a table in a table");
            String text = page.getElementById("maxoperf-results").asNormalizedText();
            assertTrue(text.contains("Checkout"), text);
            assertTrue(text.contains("<script>alert(1)</script> search"), text);
            assertTrue(text.contains("gate <b>failed</b>"), text);
            assertTrue(text.contains("invalid resource file"), text);
            // the same test can run twice in one build: its criteria name the run they belong to
            assertFalse(page.querySelectorAll(
                            "#maxoperf-criteria a[href='https://app.maxoperf.com/runs/run-0123456789']")
                    .isEmpty());
            String criteria = page.getElementById("maxoperf-criteria").asNormalizedText();
            assertTrue(criteria.contains("Checkout"), criteria);
            assertTrue(
                    criteria.contains("p95 > 800 ms") && criteria.contains("breached") && criteria.contains("912"),
                    criteria);
            String html = page.getWebResponse().getContentAsString();
            assertFalse(html.contains("<script>alert(1)"), "unescaped name");
            assertFalse(html.contains("href=\"javascript:alert"), "javascript: link");
            assertFalse(page.querySelectorAll(
                            "a.jenkins-button[href='https://app.maxoperf.com/runs/run-0123456789']")
                    .isEmpty());

            HtmlPage build = client.getPage(run);
            assertTrue(build.asNormalizedText().contains("MaxoPerf results"));
        }
    }

    @Test
    void aRunWithoutRowsStillExplainsItself(JenkinsRule j) throws Exception {
        Fakes.configure();
        WorkflowRun run = j.buildAndAssertSuccess(
                Fakes.pipeline(j, "node { withEnv(['FAKE_FIXTURE=plan']) { maxoperfRun() } }"));
        try (JenkinsRule.WebClient client = j.createWebClient()) {
            assertTrue(client.getPage(run, "maxoperf/").asNormalizedText().contains("No test results"));
        }
    }
}
