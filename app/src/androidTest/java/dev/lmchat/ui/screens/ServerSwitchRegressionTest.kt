package dev.lmchat.ui.screens

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.ServerEntity
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.ServerType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ServerSwitchRegressionTest {
    private val container get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container

    @Test fun perChatSwitchPreservesSavedMetadataAndGlobalDefault() = runBlocking {
        val settings = container.settings
        val serverRepo = container.serverRepository
        val repo = container.chatRepository
        val testHost = "127.0.0.1"
        val testPort = 18937
        val oc = ServerInfo(ServerType.OPENCODE_GO.fixedUrl!!, 443, "oc-key-test", ServerType.OPENCODE_GO)

        val oldHost = settings.host
        val oldPort = settings.port
        val oldKey = settings.apiKey
        val oldType = settings.serverType
        val oldLimit = settings.contextLimitOverride
        val localInfo = ServerInfo(testHost, testPort, null, ServerType.LM_STUDIO)
        val oldPrompt = settings.systemPromptFor(oc)
        val oldLocalPrompt = settings.systemPromptFor(localInfo)
        val beforeIds = serverRepo.observeAll().first().map { it.id }.toSet()

        settings.useServer(oc)
        settings.setSystemPromptFor(oc, "oc prompt")
        settings.setSystemPromptFor(localInfo, "local prompt")

        val existing = ServerEntity(
            id = "custom-id-preserve-test",
            name = "Living room PC",
            host = testHost,
            port = testPort,
            apiKey = "keep-this-key",
            createdAt = 42_424_242L,
            serverType = ServerType.LM_STUDIO.name,
        )
        serverRepo.save(existing)
        val conv = repo.createConversation(oc, "model-a", "oc prompt")
        val store = ViewModelStore()
        try {
            val vm = ViewModelProvider(store, ChatViewModel.factory(container, conv.id))[ChatViewModel::class.java]

            vm.selectSavedServer(existing)
            withTimeout(5_000) { repo.observeConversation(conv.id).first { it?.host == testHost } }

            // Manual connect with differently formatted full URL and no key typed in.
            vm.updateServerInfo(ServerInfo("http://127.0.0.1", testPort, null, ServerType.LM_STUDIO))
            withTimeout(5_000) { repo.observeConversation(conv.id).first { it?.systemPrompt == "local prompt" } }

            val afterRows = serverRepo.observeAll().first()
            assertEquals(beforeIds.size + 1, afterRows.count { it.id in beforeIds || it.port == testPort })
            val row = afterRows.single { it.port == testPort }
            assertEquals("custom-id-preserve-test", row.id)
            assertEquals("Living room PC", row.name)
            assertEquals("keep-this-key", row.apiKey)
            assertEquals(42_424_242L, row.createdAt)
            assertEquals(oc.baseUrl, settings.serverInfo().baseUrl)
            assertEquals(oc.host, settings.host)
        } finally {
            store.clear()
            runBlocking { repo.deleteConversation(conv.id) }
            serverRepo.observeAll().first().filter { it.id !in beforeIds }.forEach { serverRepo.delete(it.id) }
            settings.host = oldHost
            settings.port = oldPort
            settings.apiKey = oldKey
            settings.serverType = oldType
            settings.contextLimitOverride = oldLimit
            settings.setSystemPromptFor(oc, oldPrompt)
            settings.setSystemPromptFor(localInfo, oldLocalPrompt)
        }
    }

    @Test fun rapidExitAndDeleteOnlyInvokeCallbackOnce() = runBlocking {
        val repo = container.chatRepository
        val conv = repo.createConversation(null, null, null)
        val store = ViewModelStore()
        try {
            val vm = ViewModelProvider(store, ChatViewModel.factory(container, conv.id))[ChatViewModel::class.java]
            val calls = AtomicInteger(0)
            vm.deleteConversation { calls.incrementAndGet() }
            vm.exitChat { calls.incrementAndGet() }
            vm.exitChat { calls.incrementAndGet() }
            withTimeout(5_000) {
                while (calls.get() == 0) kotlinx.coroutines.delay(20)
            }
            kotlinx.coroutines.delay(250)
            assertEquals(1, calls.get())
            assertNull(repo.observeConversation(conv.id).first())
        } finally {
            store.clear()
            repo.deleteConversation(conv.id)
        }
    }
}
