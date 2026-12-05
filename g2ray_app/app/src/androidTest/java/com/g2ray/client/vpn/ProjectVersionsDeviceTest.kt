package com.g2ray.client.vpn

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.g2ray.client.BuildConfig
import com.g2ray.client.G2RayApplication
import com.g2ray.client.network.MobileVersionResult
import com.g2ray.client.ui.G2RayViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectVersionsDeviceTest {
    @Test
    fun selectedAccountReadsThePublishedProjectWithoutChangingSelection() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Use -e liveProjectVersions true to query GitHub with the saved account",
            args.getString("liveProjectVersions") == "true")
        val expectedRepo = requireNotNull(args.getString("expectedProjectRepo"))
        val expectedRevision = requireNotNull(args.getString("expectedProjectRevision"))
        val expectedCodespace = requireNotNull(args.getString("expectedCodespace"))
        val context = ApplicationProvider.getApplicationContext<G2RayApplication>()
        val repository = context.accountRepository
        val selection = repository.activeSelection.value
        val accountId = requireNotNull(selection.accountId)
        assertTrue("Select the intended saved account before running this check",
            repository.accounts.value.any { it.id == accountId && it.codespaceName == expectedCodespace })
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
        try {
            val vm = withContext(Dispatchers.Main) {
                ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(context))[G2RayViewModel::class.java]
            }
            val checked = withTimeout(35_000L) { vm.checkProjectVersions(accountId) }
            assertTrue((checked as? MobileVersionResult.Unavailable)?.message ?: "GitHub version lookup", checked is MobileVersionResult.Checked)
            val status = (checked as MobileVersionResult.Checked).status
            assertEquals(expectedCodespace, status.codespace)
            assertEquals(expectedRepo, status.repo.fullName)
            assertEquals(expectedRevision, status.repositoryHead)
            assertEquals(expectedRevision, status.reviewedHead)
            assertTrue("Expected the private main repository", status.privateMain)
            assertFalse("A repository already at the published commit must not request a push", status.canRequestUpdate)
            if (args.getString("expectCheckoutReceipt") == "true") {
                assertTrue("The Codespace did not confirm the published checkout", status.checkoutConfirmedAt != null)
            }
            assertEquals(expectedRevision, BuildConfig.PROJECT_SOURCE_REVISION)
            assertEquals("Version check changed the active account/config", selection, repository.activeSelection.value)
            val report = android.os.Bundle().apply {
                putString("stream", "\nPROJECT_VERSIONS matched=true apk_commit_verified=true " +
                    "workflow_readable=${status.workflowReady} checkout_confirmed=${status.checkoutConfirmedAt != null} " +
                    "selection_unchanged=true\n")
            }
            instrumentation.sendStatus(2, report)
        } finally {
            withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
        }
    }
}
