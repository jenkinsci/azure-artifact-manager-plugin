package com.microsoft.jenkins.artifactmanager;

import com.cloudbees.plugins.credentials.SystemCredentialsProvider;
import com.microsoftopentechnologies.windowsazurestorage.helper.AzureStorageAccount;
import edu.umd.cs.findbugs.annotations.CheckForNull;
import hudson.Extension;
import hudson.ExtensionList;
import hudson.XmlFile;
import hudson.model.Saveable;
import hudson.model.listeners.SaveableListener;
import java.util.concurrent.atomic.AtomicLong;
import jenkins.model.ArtifactManagerConfiguration;
import jenkins.security.csp.AvatarContributor;
import jenkins.security.csp.Contributor;
import jenkins.security.csp.CspBuilder;
import jenkins.security.csp.Directive;
import org.kohsuke.accmod.Restricted;
import org.kohsuke.accmod.restrictions.NoExternalUse;

/**
 * Lets Jenkins pages load artifacts from the storage account that artifact URLs redirect to.
 *
 * <p>When external URLs are enabled, artifact downloads redirect to a SAS URL on the storage account's blob
 * endpoint (or its CDN endpoint, if one is configured). Pages that show artifacts inline, such as image
 * previews ({@code img-src}) and text previews loaded with {@code fetch} ({@code connect-src}), need that
 * origin to be allowed by the Content-Security-Policy.</p>
 *
 * <p>The origin is resolved from the Jenkins-level storage credential and cached until those credentials are
 * saved, as {@link #apply(CspBuilder)} runs for every page. Each save starts a new generation, and an origin
 * resolved in an earlier generation is never used, even when its request publishes it after the save.</p>
 */
@Extension
@Restricted(NoExternalUse.class)
public class AzureBlobCspContributor implements Contributor {

    private final AtomicLong generation = new AtomicLong();

    private volatile Resolved resolved;

    @Override
    public void apply(CspBuilder cspBuilder) {
        AzureArtifactManagerFactory factory = ArtifactManagerConfiguration.get()
                .getArtifactManagerFactories().get(AzureArtifactManagerFactory.class);
        if (factory == null) {
            return;
        }
        AzureArtifactConfig config = factory.getConfig();
        if (config.getDisableExternalUrl()) {
            return;
        }
        String origin = origin(config.getStorageCredentialId());
        if (origin != null) {
            cspBuilder.add(Directive.IMG_SRC, origin);
            cspBuilder.add(Directive.CONNECT_SRC, origin);
        }
    }

    @CheckForNull
    private String origin(@CheckForNull String credentialId) {
        if (credentialId == null || credentialId.isBlank()) {
            return null;
        }
        long now = generation.get();
        Resolved current = resolved;
        if (current == null || current.generation != now || !current.credentialId.equals(credentialId)) {
            current = new Resolved(now, credentialId, resolve(credentialId));
            resolved = current;
        }
        return current.origin;
    }

    @CheckForNull
    private static String resolve(String credentialId) {
        AzureStorageAccount.StorageAccountCredential credential =
                AzureStorageAccount.getStorageAccountCredential(null, credentialId);
        if (credential == null || credential.getStorageAccountName().isEmpty()) {
            // no such credential: getStorageAccountCredential returns an empty placeholder
            return null;
        }
        String cdnEndpoint = credential.getCdnEndpointURL();
        if (cdnEndpoint != null && !cdnEndpoint.isBlank()) {
            return AvatarContributor.extractDomainFromUrl(cdnEndpoint);
        }
        return AvatarContributor.extractDomainFromUrl(credential.getBlobEndpointURL());
    }

    private record Resolved(long generation, String credentialId, @CheckForNull String origin) {
    }

    /**
     * Drops the cached origin when the Jenkins-level credentials are saved, such as an edit of the storage credential.
     */
    @Extension
    @Restricted(NoExternalUse.class)
    public static final class Invalidator extends SaveableListener {
        @Override
        public void onChange(Saveable o, XmlFile file) {
            if (o instanceof SystemCredentialsProvider) {
                ExtensionList.lookupSingleton(AzureBlobCspContributor.class).generation.incrementAndGet();
            }
        }
    }
}
