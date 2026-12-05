package com.g2ray.client.network

import com.squareup.moshi.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okio.ByteString.Companion.encodeUtf8
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

private const val WORKFLOW = "g2ray-mobile-update.yml"
private val shaPattern = Regex("[0-9a-f]{40}")
private val ownerPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}")
private val codespacePattern = Regex("[a-zA-Z0-9][a-zA-Z0-9-]{0,127}")
private val utcTimestampPattern = Regex("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ")

@ConsistentCopyVisibility
internal data class MobileUpdateRepository private constructor(val owner: String, val name: String) {
    val fullName: String get() = "$owner/$name"
    val workflowUrl: String get() = "https://github.com/$fullName/actions/workflows/$WORKFLOW"

    fun matches(other: MobileUpdateRepository): Boolean = fullName.equals(other.fullName, ignoreCase = true)

    companion object {
        fun parse(value: String?): MobileUpdateRepository? {
            val parts = value?.split('/') ?: return null
            if (parts.size != 2 || !ownerPattern.matches(parts[0]) ||
                !parts[1].equals("G2rayXCodeLeafy", ignoreCase = true)
            ) return null
            return MobileUpdateRepository(parts[0], parts[1])
        }
    }
}

internal data class MobileRepositoryDocument(
    val full_name: String? = null,
    @param:Json(name = "private") val isPrivate: Boolean? = null
)

internal data class MobileCheckoutDocument(
    val ahead: Int? = null,
    val behind: Int? = null,
    val has_uncommitted_changes: Boolean? = null,
    val has_unpushed_changes: Boolean? = null,
    val ref: String? = null
) {
    val cleanMain: Boolean get() = ref == "main" && ahead == 0 && behind != null && behind >= 0 &&
        has_uncommitted_changes == false && has_unpushed_changes == false
}

internal data class MobileCodespaceDocument(
    val name: String? = null,
    val state: String? = null,
    val repository: MobileRepositoryDocument? = null,
    val git_status: MobileCheckoutDocument? = null
)

internal data class MobileCommitDocument(val sha: String? = null)
internal data class MobileRefDocument(val ref: String? = null, @param:Json(name = "object") val target: MobileCommitDocument? = null)
internal data class MobileWorkflowDocument(val state: String? = null)
internal data class MobileWorkflowRequest(val ref: String, val inputs: Map<String, String>)
internal data class MobileCheckoutReceipt(val body: String? = null, val commit_id: String? = null, val created_at: String? = null)

internal interface GitHubMobileUpdatesApi {
    @GET("user/codespaces/{codespace}")
    suspend fun codespace(@Path("codespace") codespace: String, @Header("Authorization") auth: String): Response<MobileCodespaceDocument>

    @GET("repos/{owner}/{repo}/git/ref/heads/main")
    suspend fun main(@Path("owner") owner: String, @Path("repo") repo: String, @Header("Authorization") auth: String): Response<MobileRefDocument>

    @GET("repos/{owner}/{repo}/actions/workflows/$WORKFLOW")
    suspend fun workflow(@Path("owner") owner: String, @Path("repo") repo: String, @Header("Authorization") auth: String): Response<MobileWorkflowDocument>

    @GET("repos/{owner}/{repo}/commits/{commit}/comments?per_page=100")
    suspend fun receipts(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("commit") commit: String,
        @Header("Authorization") auth: String
    ): Response<List<MobileCheckoutReceipt>>

    @POST("repos/{owner}/{repo}/actions/workflows/$WORKFLOW/dispatches")
    suspend fun dispatch(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Authorization") auth: String,
        @Body request: MobileWorkflowRequest
    ): Response<Unit>
}

internal data class MobileVersionStatus(
    val codespace: String,
    val codespaceState: String?,
    val repo: MobileUpdateRepository,
    val publisher: MobileUpdateRepository,
    val repositoryHead: String,
    val reviewedHead: String?,
    val checkout: MobileCheckoutDocument?,
    val privateMain: Boolean,
    val workflowReady: Boolean,
    val checkoutConfirmedAt: String? = null
) {
    val canRequestUpdate: Boolean get() = privateMain && workflowReady &&
        checkout?.cleanMain == true && reviewedHead != null && repositoryHead != reviewedHead
}

internal sealed interface MobileVersionResult {
    data class Checked(val status: MobileVersionStatus) : MobileVersionResult
    data class Unavailable(val message: String) : MobileVersionResult
}

internal sealed interface MobileUpdateResult {
    object Accepted : MobileUpdateResult
    data class Rejected(val message: String) : MobileUpdateResult
}

internal class GitHubMobileUpdates(private val api: GitHubMobileUpdatesApi, private val publisher: MobileUpdateRepository) {
    suspend fun check(codespace: String, token: String, publisherToken: String = token): MobileVersionResult = safeVersionCall {
        if (!codespacePattern.matches(codespace) || token.isBlank()) {
            return@safeVersionCall MobileVersionResult.Unavailable("Add the Codespace name and its GitHub token to this account.")
        }
        val auth = "Bearer ${token.trim()}"
        val response = api.codespace(codespace, auth)
        val host = response.validBody() ?: return@safeVersionCall MobileVersionResult.Unavailable(
            githubFailure(response.code(), "Codespace status")
        )
        val repoDocument = host.repository
        val repo = MobileUpdateRepository.parse(repoDocument?.full_name)
        if (host.name != codespace || repo == null) {
            return@safeVersionCall MobileVersionResult.Unavailable("GitHub did not identify the saved Codespace and project.")
        }
        val privateMain = repoDocument?.isPrivate == true
        coroutineScope {
            val remote = async { readMain(repo, auth) }
            val release = if (repo.matches(publisher)) remote else async {
                optionalRead { readMain(publisher, "Bearer ${publisherToken.trim()}") }
            }
            val action = async {
                privateMain && optionalRead { api.workflow(repo.owner, repo.name, auth).validBody()?.state } == "active"
            }
            val head = remote.await() ?: return@coroutineScope MobileVersionResult.Unavailable(
                "Could not verify the account repository's main commit."
            )
            val confirmation = if (privateMain) optionalRead {
                val expected = checkoutReceiptBody(codespace, head)
                api.receipts(repo.owner, repo.name, head, auth).validBody()
                    ?.asSequence()?.filter { it.commit_id == head && it.body == expected }
                    ?.mapNotNull { it.created_at?.takeIf(utcTimestampPattern::matches) }
                    ?.maxOrNull()
            } else null
            MobileVersionResult.Checked(MobileVersionStatus(
                codespace, host.state, repo, publisher, head, release.await(), host.git_status, privateMain, action.await(), confirmation
            ))
        }
    }

    suspend fun request(checked: MobileVersionStatus, token: String): MobileUpdateResult {
        if (!checked.canRequestUpdate || !checked.publisher.matches(publisher) || token.isBlank()) {
            return MobileUpdateResult.Rejected("Recheck this account's versions before requesting an update.")
        }
        return try {
            val response = api.dispatch(checked.repo.owner, checked.repo.name, "Bearer ${token.trim()}", MobileWorkflowRequest(
                "main", mapOf("expected_main" to checked.repositoryHead, "expected_release" to requireNotNull(checked.reviewedHead))
            ))
            if (response.isSuccessful) MobileUpdateResult.Accepted else {
                response.errorBody()?.close()
                val code = response.code()
                MobileUpdateResult.Rejected(if (code in 500..599) {
                    "GitHub returned HTTP $code without confirming the request. Check Actions before sending it again."
                } else githubFailure(code, "Update request"))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            MobileUpdateResult.Rejected("GitHub did not confirm the request. Check Actions before sending it again.")
        }
    }

    private suspend fun readMain(repo: MobileUpdateRepository, auth: String): String? =
        api.main(repo.owner, repo.name, auth).validBody()?.takeIf { it.ref == "refs/heads/main" }
            ?.target?.sha?.takeIf(shaPattern::matches)

    private suspend fun safeVersionCall(block: suspend () -> MobileVersionResult): MobileVersionResult = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        MobileVersionResult.Unavailable("Could not verify versions through GitHub. Try again.")
    }

    private suspend fun <T> optionalRead(block: suspend () -> T?): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    private fun <T> Response<T>.validBody(): T? {
        if (isSuccessful) return body()
        errorBody()?.close()
        return null
    }

    private fun githubFailure(code: Int, operation: String): String = when (code) {
        401 -> "$operation: GitHub token rejected."
        403 -> "$operation: GitHub denied access. Check token permissions, Actions settings, or rate limits."
        404 -> "$operation: GitHub could not find it with this account's token."
        429 -> "$operation: GitHub rate limit reached. Try again later."
        else -> "$operation could not be verified (HTTP $code)."
    }
}

internal fun checkoutReceiptBody(codespace: String, sha: String): String =
    "g2ray-checkout-v1 ${codespace.encodeUtf8().sha256().hex().take(24)} $sha"
