package com.reet.assistant

import com.reet.assistant.plugins.GitHubPlugin
import org.junit.Assert.assertEquals
import org.junit.Test

class GitHubPluginTest {
    @Test
    fun normalizeRepoSlug_acceptsOwnerRepoAndUrls() {
        assertEquals("owner/repo", GitHubPlugin.normalizeRepoSlug("owner/repo"))
        assertEquals("owner/repo", GitHubPlugin.normalizeRepoSlug("https://github.com/owner/repo"))
        assertEquals("owner/repo", GitHubPlugin.normalizeRepoSlug("https://github.com/owner/repo.git"))
        assertEquals("owner/repo", GitHubPlugin.normalizeRepoSlug("github.com/owner/repo/"))
    }

    @Test
    fun normalizeRepoSlug_rejectsInvalidOrUnsafeInput() {
        assertEquals("", GitHubPlugin.normalizeRepoSlug("https://github.com/owner/repo/issues/1"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("owner/repo?tab=readme"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("owner/repo#readme"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("owner"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("owner/repo/extra"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("https://github.com/repos/owner"))
    }

    @Test
    fun normalizeRepoSlug_usesFallbackWhenInputBlank() {
        assertEquals("foo/bar", GitHubPlugin.normalizeRepoSlug("", "foo/bar"))
        assertEquals("", GitHubPlugin.normalizeRepoSlug("", "not-a-slug"))
    }
}
