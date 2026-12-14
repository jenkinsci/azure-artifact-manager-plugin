package com.microsoft.jenkins.artifactmanager;

import com.cloudbees.plugins.credentials.CredentialsScope;
import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import com.microsoftopentechnologies.windowsazurestorage.helper.AzureStorageAccount;
import jenkins.model.ArtifactManagerConfiguration;
import jenkins.security.csp.CspBuilder;
import jenkins.security.csp.Directive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

@WithJenkins
class AzureBlobCspContributorTest {

    private static final String CREDENTIAL_ID = "storage";

    private JenkinsRule j;

    @BeforeEach
    void beforeEach(JenkinsRule rule) {
        j = rule;
    }

    @Test
    void addsBlobEndpoint() throws Exception {
        addCredential("myaccount", "", "");
        configure(false);

        assertAllowed("https://myaccount.blob.core.windows.net");
    }

    @Test
    void addsCustomBlobEndpoint() throws Exception {
        addCredential("devstoreaccount1", "http://127.0.0.1:10000/devstoreaccount1/", "");
        configure(false);

        assertAllowed("http://127.0.0.1:10000");
    }

    @Test
    void addsCdnEndpoint() throws Exception {
        addCredential("myaccount", "", "https://myendpoint.azureedge.net");
        configure(false);

        assertAllowed("https://myendpoint.azureedge.net");
        assertNotAllowed("https://myaccount.blob.core.windows.net");
    }

    @Test
    void followsCredentialChanges() throws Exception {
        addCredential("myaccount", "", "");
        configure(false);
        assertAllowed("https://myaccount.blob.core.windows.net");

        SystemCredentialsProvider.getInstance().getCredentials().clear();
        addCredential("otheraccount", "", "");

        assertAllowed("https://otheraccount.blob.core.windows.net");
        assertNotAllowed("https://myaccount.blob.core.windows.net");
    }

    @Test
    void nothingWhenExternalUrlsDisabled() throws Exception {
        addCredential("myaccount", "", "");
        configure(true);

        assertNotAllowed("https://myaccount.blob.core.windows.net");
    }

    @Test
    void nothingWithoutFactory() throws Exception {
        addCredential("myaccount", "", "");

        assertNotAllowed("https://myaccount.blob.core.windows.net");
    }

    @Test
    void nothingWithoutCredential() throws Exception {
        configure(false);

        assertNotAllowed("blob.core.windows.net");
    }

    private static void addCredential(String accountName, String blobEndpoint, String cdnEndpoint) throws Exception {
        SystemCredentialsProvider provider = SystemCredentialsProvider.getInstance();
        provider.getCredentials().add(new AzureStorageAccount(CredentialsScope.GLOBAL, CREDENTIAL_ID, null,
                accountName, "key", blobEndpoint, cdnEndpoint));
        provider.save();
    }

    private static void configure(boolean disableExternalUrl) throws Exception {
        AzureArtifactConfig config = new AzureArtifactConfig(CREDENTIAL_ID);
        config.setContainer("artifacts");
        config.setDisableExternalUrl(disableExternalUrl);
        ArtifactManagerConfiguration.get().getArtifactManagerFactories()
                .replace(new AzureArtifactManagerFactory(config));
    }

    private static void assertAllowed(String origin) {
        Map<String, String> directives = new CspBuilder().withDefaultContributions().buildDirectives();
        assertThat(directives.get(Directive.IMG_SRC), containsString(origin));
        assertThat(directives.get(Directive.CONNECT_SRC), containsString(origin));
    }

    private static void assertNotAllowed(String origin) {
        Map<String, String> directives = new CspBuilder().withDefaultContributions().buildDirectives();
        assertThat(directives.get(Directive.IMG_SRC), anyOf(nullValue(), not(containsString(origin))));
        assertThat(directives.get(Directive.CONNECT_SRC), anyOf(nullValue(), not(containsString(origin))));
    }
}
