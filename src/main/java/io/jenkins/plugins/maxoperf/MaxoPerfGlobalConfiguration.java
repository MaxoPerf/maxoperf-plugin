package io.jenkins.plugins.maxoperf;

import com.cloudbees.plugins.credentials.CredentialsMatchers;
import com.cloudbees.plugins.credentials.CredentialsProvider;
import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.Extension;
import hudson.ExtensionList;
import hudson.ProxyConfiguration;
import hudson.Util;
import hudson.security.ACL;
import hudson.util.FormValidation;
import hudson.util.ListBoxModel;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import jenkins.model.GlobalConfiguration;
import jenkins.model.Jenkins;
import org.jenkinsci.Symbol;
import org.jenkinsci.plugins.plaincredentials.StringCredentials;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;
import org.kohsuke.stapler.interceptor.RequirePOST;
import org.kohsuke.stapler.verb.POST;

/** Manage Jenkins → System, and JCasC {@code unclassified.maxoperf}. */
@Extension
@Symbol("maxoperf")
public final class MaxoPerfGlobalConfiguration extends GlobalConfiguration {
    private String credentialsId;
    private String accountId;
    private String projectId;
    private String workspaceId;
    private String apiBase;
    private String cliPackage;

    public MaxoPerfGlobalConfiguration() {
        load();
    }

    static MaxoPerfGlobalConfiguration get() {
        return ExtensionList.lookupSingleton(MaxoPerfGlobalConfiguration.class);
    }

    @NonNull
    @Override
    public String getDisplayName() {
        return "MaxoPerf";
    }

    public String getCredentialsId() {
        return credentialsId;
    }

    @DataBoundSetter
    public void setCredentialsId(String value) {
        credentialsId = Util.fixEmptyAndTrim(value);
        save();
    }

    public String getAccountId() {
        return accountId;
    }

    @DataBoundSetter
    public void setAccountId(String value) {
        accountId = Util.fixEmptyAndTrim(value);
        save();
    }

    public String getProjectId() {
        return projectId;
    }

    @DataBoundSetter
    public void setProjectId(String value) {
        projectId = Util.fixEmptyAndTrim(value);
        save();
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    @DataBoundSetter
    public void setWorkspaceId(String value) {
        workspaceId = Util.fixEmptyAndTrim(value);
        save();
    }

    public String getApiBase() {
        return apiBase;
    }

    @DataBoundSetter
    public void setApiBase(String value) {
        apiBase = Util.fixEmptyAndTrim(value);
        save();
    }

    public String getCliPackage() {
        return cliPackage;
    }

    @DataBoundSetter
    public void setCliPackage(String value) {
        cliPackage = Util.fixEmptyAndTrim(value);
        save();
    }

    @POST
    public ListBoxModel doFillCredentialsIdItems(@QueryParameter String credentialsId) {
        return Forms.secretTexts(null, credentialsId);
    }

    @POST
    public FormValidation doCheckCliPackage(@QueryParameter String value) {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);
        String pkg = Util.fixEmptyAndTrim(value);
        return pkg == null || MaxoPerfExecutor.CLI_PACKAGE.matcher(pkg).matches()
                ? FormValidation.ok()
                : FormValidation.error("Use an npm package spec or a path, for example @maxoperf/cli@1");
    }

    @RequirePOST
    public FormValidation doTestConnection(
            @QueryParameter String apiBase, @QueryParameter String credentialsId, @QueryParameter String accountId)
            throws InterruptedException {
        Jenkins.get().checkPermission(Jenkins.ADMINISTER);
        String account = Util.fixEmptyAndTrim(accountId);
        if (account == null) {
            return FormValidation.error("Set an account id first");
        }
        StringCredentials credentials = CredentialsMatchers.firstOrNull(
                CredentialsProvider.lookupCredentialsInItemGroup(
                        StringCredentials.class, Jenkins.get(), ACL.SYSTEM2, List.of()),
                CredentialsMatchers.withId(Util.fixNull(credentialsId)));
        if (credentials == null) {
            return FormValidation.error("Select a Secret text credential holding the API key");
        }
        String base = Params.effectiveApiBase(apiBase);
        if (!base.matches("(?i)https?://.+")) {
            return FormValidation.error("The API base must be an http(s) URL");
        }
        try {
            HttpRequest request = ProxyConfiguration.newHttpRequestBuilder(URI.create(base + "/v1/workspaces"))
                    .header("Authorization", "Bearer " + credentials.getSecret().getPlainText())
                    .header("X-Account-Id", account)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            int status = ProxyConfiguration.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.discarding())
                    .statusCode();
            return status == 200
                    ? FormValidation.ok("Connected")
                    : FormValidation.error("MaxoPerf answered HTTP " + status);
        } catch (IllegalArgumentException e) {
            // The message may quote the header value, which is the key.
            return FormValidation.error("Invalid API base, account id or API key");
        } catch (IOException e) {
            return FormValidation.error("Cannot reach " + base + ": " + e.getClass().getSimpleName());
        }
    }
}
