package com.example.chessanalysis.ai

import android.content.Context
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CustomModelModeTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefsField = AiCoachManager::class.java.getDeclaredField("_prefs").apply { isAccessible = true }
    private var previous: Any? = null
    @Before fun before() {
        previous = prefsField.get(AiCoachManager)
        val prefs = context.getSharedPreferences("custom-model-mode-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        prefsField.set(AiCoachManager, prefs)
    }
    @After fun after() { prefsField.set(AiCoachManager, previous) }

    @Test fun pickedModelDoesNotRequireTheBuiltinDownload() {
        AiCoachManager.setActiveMode(context, AiCoachMode.GEMMA_1B)
        AiCoachManager.setCustomModelUri(context, "content://models/chosen.gguf", "chosen.gguf")
        assertEquals(AiCoachMode.GEMMA_1B, AiCoachManager.getActiveMode(context))
        assertFalse(AiCoachManager.isFallbackActive(context))
    }

    @Test fun absentCustomAndBuiltinModelsKeepTheFallback() {
        AiCoachManager.setActiveMode(context, AiCoachMode.GEMMA_1B)
        assertEquals(AiCoachMode.LICHESS, AiCoachManager.getActiveMode(context))
        assertTrue(AiCoachManager.isFallbackActive(context))
    }
}
