package dev.lmchat.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.domain.ServerInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScopedServerSettingsTest {
    @Test fun preferredModelAndPromptAreScopedPerServerAndMigrateLegacyOnce() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences(SettingsStore.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val a = ServerInfo("scoped-test-a.invalid", 1234)
        val b = ServerInfo("scoped-test-b.invalid", 1234)
        val defaults = ServerInfo("scoped-test-default.invalid", 1234)
        val oldHost = prefs.getString("host", null)
        val oldPort = prefs.getInt("port", 1234)
        val hadOldPort = prefs.contains("port")
        val oldModel = prefs.getString("preferred_model", null)
        val oldPrompt = prefs.getString("system_prompt", null)
        fun cleanup() {
            prefs.edit()
                .remove("preferred_model_${a.baseUrl}")
                .remove("system_prompt_${a.baseUrl}")
                .remove("preferred_model_${b.baseUrl}")
                .remove("system_prompt_${b.baseUrl}")
                .remove("preferred_model_${defaults.baseUrl}")
                .remove("system_prompt_${defaults.baseUrl}")
                .apply {
                    if (oldHost != null) putString("host", oldHost) else remove("host")
                    if (hadOldPort) putInt("port", oldPort) else remove("port")
                    if (oldModel != null) putString("preferred_model", oldModel) else remove("preferred_model")
                    if (oldPrompt != null) putString("system_prompt", oldPrompt) else remove("system_prompt")
                }
                .apply()
        }
        try {
            cleanup()
            val settings = SettingsStore(context)
            settings.setPreferredModelFor(a, "model-a")
            settings.setPreferredModelFor(b, "model-b")
            settings.setSystemPromptFor(a, "prompt-a")
            settings.setSystemPromptFor(b, "prompt-b")
            assertEquals("model-a", SettingsStore(context).preferredModelFor(a))
            assertEquals("model-b", settings.preferredModelFor(b))
            assertEquals("prompt-a", settings.systemPromptFor(a))
            assertEquals("prompt-b", settings.systemPromptFor(b))

            // Legacy global values migrate onto the current default server only.
            prefs.edit()
                .putString("host", defaults.host)
                .putInt("port", defaults.port)
                .putString("preferred_model", "legacy-model")
                .putString("system_prompt", "legacy-prompt")
                .apply()
            val migrated = SettingsStore(context)
            assertEquals("legacy-model", migrated.preferredModelFor(defaults))
            assertEquals("legacy-prompt", migrated.systemPromptFor(defaults))
            assertEquals("model-b", migrated.preferredModelFor(b))
            assertNull(prefs.getString("preferred_model", null))
        } finally {
            cleanup()
        }
    }
}
