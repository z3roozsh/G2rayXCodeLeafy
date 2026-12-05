package com.g2ray.client.network

import com.g2ray.client.ui.apkRevisionLabel
import com.g2ray.client.ui.checkoutLabel
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class GitHubMobileUpdatesTest {
    private val name = "fixture-codespace"
    private val publisher = requireNotNull(MobileUpdateRepository.parse("publisher/G2rayXCodeLeafy"))
    private val before = "1".repeat(40)
    private val latest = "2".repeat(40)
    private val clean = MobileCheckoutDocument(0, 0, false, false, "main")

    @Test
    fun checksTheBoundRepositoryAndDispatchesOnlyTheConfirmedRevisions() = runTest {
        val api = Fixture()
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
        assertEquals("account/G2rayXCodeLeafy", status.repo.fullName)
        assertEquals(before, status.repositoryHead)
        assertEquals(latest, status.reviewedHead)
        assertTrue(status.canRequestUpdate)
        assertEquals(MobileUpdateResult.Accepted, updater.request(status, "fixture"))
        assertEquals(listOf("account" to MobileWorkflowRequest(
            "main", mapOf("expected_main" to before, "expected_release" to latest)
        )), api.dispatched)
    }

    @Test
    fun aSeparateSourceCredentialIsUsedOnlyForReadingThePublisher() = runTest {
        val api = Fixture()
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "destination-fixture", "publisher-fixture") as MobileVersionResult.Checked).status
        assertEquals(MobileUpdateResult.Accepted, updater.request(status, "destination-fixture"))
        assertEquals("Bearer publisher-fixture", api.refCredentials.getValue("publisher"))
        assertEquals("Bearer destination-fixture", api.refCredentials.getValue("account"))
        assertEquals(listOf("Bearer destination-fixture"), api.dispatchCredentials)
    }

    @Test
    fun identicalPublisherAndAccountDoNotOfferAPushOrRedundantRead() = runTest {
        val api = Fixture().apply {
            host = host.copy(repository = MobileRepositoryDocument(publisher.fullName, true))
        }
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
        assertEquals(listOf("publisher"), api.refs)
        assertFalse(status.canRequestUpdate)
        assertTrue(updater.request(status, "fixture") is MobileUpdateResult.Rejected)
        assertTrue(api.dispatched.isEmpty())
    }

    @Test
    fun mismatchedIdentityAndUnexpectedProjectCannotCauseRepoCalls() = runTest {
        for (invalid in listOf(
            Fixture().host.copy(name = "another-codespace"),
            Fixture().host.copy(repository = MobileRepositoryDocument("account/unrelated", true)),
            Fixture().host.copy(repository = MobileRepositoryDocument("account/G2rayXCodeLeafy/extra", true))
        )) {
            val api = Fixture().apply { host = invalid }
            assertTrue(GitHubMobileUpdates(api, publisher).check(name, "fixture") is MobileVersionResult.Unavailable)
            assertTrue(api.refs.isEmpty())
            assertTrue(api.dispatched.isEmpty())
        }
    }

    @Test
    fun inaccessibleSourcePublicProjectOrDirtyCheckoutCannotDispatch() = runTest {
        val cases = listOf(
            Fixture().apply { sourceReadable = false },
            Fixture().apply { host = host.copy(repository = MobileRepositoryDocument("account/G2rayXCodeLeafy", false)) },
            Fixture().apply { host = host.copy(git_status = clean.copy(has_uncommitted_changes = true)) },
            Fixture().apply { host = host.copy(git_status = clean.copy(ahead = 1)) },
            Fixture().apply { host = host.copy(git_status = clean.copy(ref = "next")) },
            Fixture().apply { host = host.copy(git_status = null) },
            Fixture().apply { actionReady = false }
        )
        for (api in cases) {
            val updater = GitHubMobileUpdates(api, publisher)
            val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
            assertFalse(status.canRequestUpdate)
            assertTrue(updater.request(status, "fixture") is MobileUpdateResult.Rejected)
            assertTrue(api.dispatched.isEmpty())
        }
    }

    @Test
    fun requestedUpdateDoesNotClaimCompletionAndIsNotRetriedAfterAmbiguousError() = runTest {
        val api = Fixture().apply { dispatchStatus = 503 }
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
        assertTrue(updater.request(status, "fixture") is MobileUpdateResult.Rejected)
        assertEquals(1, api.dispatched.size)
    }

    @Test
    fun checkoutAndApkLabelsDoNotConflateRepositoryWithRuntime() = runTest {
        val api = Fixture()
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
        assertTrue(checkoutLabel(status).contains("not confirmed"))
        assertTrue(checkoutLabel(status.copy(codespaceState = "Shutdown")).contains("not verified"))
        assertTrue(checkoutLabel(status.copy(checkout = clean.copy(behind = 2))).contains("2 commit"))
        assertTrue(apkRevisionLabel(before, latest).contains("different commit"))
        assertTrue(apkRevisionLabel("$before-local", before).contains("local source changes"))
    }

    @Test
    fun onlyAnExactReceiptForThisCodespaceAndCommitConfirmsTheCheckout() = runTest {
        val api = Fixture().apply {
            receipts = listOf(
                MobileCheckoutReceipt(checkoutReceiptBody("someone-else", before), before, "2030-01-01T00:00:00Z"),
                MobileCheckoutReceipt(checkoutReceiptBody(name, before), latest, "2030-01-01T00:00:00Z"),
                MobileCheckoutReceipt(checkoutReceiptBody(name, before), before, "2030-01-01T00:00:00Z")
            )
        }
        val updater = GitHubMobileUpdates(api, publisher)
        val status = (updater.check(name, "fixture") as MobileVersionResult.Checked).status
        assertEquals("2030-01-01T00:00:00Z", status.checkoutConfirmedAt)
        assertTrue(checkoutLabel(status).startsWith("Codespace confirmed"))
        assertTrue(checkoutLabel(status.copy(checkout = clean.copy(behind = 1))).startsWith("Codespace confirmed"))
        api.receipts = api.receipts.dropLast(1)
        assertNull((updater.check(name, "fixture") as MobileVersionResult.Checked).status.checkoutConfirmedAt)
    }

    private inner class Fixture : GitHubMobileUpdatesApi {
        var host = MobileCodespaceDocument(name, "Available", MobileRepositoryDocument("account/G2rayXCodeLeafy", true), clean)
        var sourceReadable = true
        var actionReady = true
        var dispatchStatus = 204
        var receipts = emptyList<MobileCheckoutReceipt>()
        val dispatched = mutableListOf<Pair<String, MobileWorkflowRequest>>()
        val dispatchCredentials = mutableListOf<String>()
        val refs = mutableListOf<String>()
        val refCredentials = mutableMapOf<String, String>()

        override suspend fun codespace(codespace: String, auth: String): Response<MobileCodespaceDocument> =
            Response.success(host)

        override suspend fun main(owner: String, repo: String, auth: String): Response<MobileRefDocument> {
            refs += owner
            refCredentials[owner] = auth
            if (owner == "publisher" && !sourceReadable) return Response.error(404, "".toResponseBody())
            val sha = if (owner == "publisher") latest else before
            return Response.success(MobileRefDocument("refs/heads/main", MobileCommitDocument(sha)))
        }

        override suspend fun workflow(owner: String, repo: String, auth: String): Response<MobileWorkflowDocument> =
            Response.success(MobileWorkflowDocument(if (actionReady) "active" else "disabled_manually"))

        override suspend fun receipts(owner: String, repo: String, commit: String, auth: String): Response<List<MobileCheckoutReceipt>> =
            Response.success(receipts)

        override suspend fun dispatch(owner: String, repo: String, auth: String, request: MobileWorkflowRequest): Response<Unit> {
            dispatched += owner to request
            dispatchCredentials += auth
            return if (dispatchStatus == 204) Response.success(204, Unit)
            else Response.error(dispatchStatus, "".toResponseBody())
        }
    }
}
