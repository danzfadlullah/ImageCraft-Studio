package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ai.LocalLlmRunner
import com.example.model.FilterPreset
import com.example.model.StudioAiAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalLlmIntentRoutingTest {

    private fun runner(): LocalLlmRunner {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return LocalLlmRunner(context)
    }

    @Test
    fun `short Indonesian object prompts offline without SD server do not adjust colors`() = runBlocking {
        val runner = runner()

        val catPicturePlan = runner.planInSessionPrompt(
            prompt = "gambar kucing",
            activeModel = null,
            hasLocalDiffusionServer = false
        )
        assertTrue(catPicturePlan.actions.none { it is StudioAiAction.AdjustTone || it is StudioAiAction.ApplyFilter })
        assertEquals(listOf(StudioAiAction.RequiresOnlineOrDiffusion("gambar kucing")), catPicturePlan.actions)

        val cuteCatPlan = runner.planInSessionPrompt(
            prompt = "kucing lucu",
            activeModel = null,
            hasLocalDiffusionServer = false
        )
        assertTrue(cuteCatPlan.actions.none { it is StudioAiAction.AdjustTone || it is StudioAiAction.ApplyFilter })
        assertEquals(listOf(StudioAiAction.RequiresOnlineOrDiffusion("kucing lucu")), cuteCatPlan.actions)

        val blackCatPlan = runner.planInSessionPrompt(
            prompt = "kucing hitam",
            activeModel = null,
            hasLocalDiffusionServer = false
        )
        assertTrue(blackCatPlan.actions.none { it is StudioAiAction.AdjustTone || it is StudioAiAction.ApplyFilter })
        assertEquals(listOf(StudioAiAction.RequiresOnlineOrDiffusion("kucing hitam")), blackCatPlan.actions)
    }

    @Test
    fun `object prompt with active local SD server routes to inpainting on photo`() = runBlocking {
        val runner = runner()

        val plan = runner.planInSessionPrompt(
            prompt = "gambar kucing",
            activeModel = null,
            hasLocalDiffusionServer = true
        )
        assertEquals(listOf(StudioAiAction.InpaintWithLocalServer("gambar kucing")), plan.actions)
    }

    @Test
    fun `explicit color grading prompt still triggers tone and filter actions`() = runBlocking {
        val runner = runner()

        val plan = runner.planInSessionPrompt(
            prompt = "buat warna hangat senja dengan kurva sinematik",
            activeModel = null,
            hasLocalDiffusionServer = false
        )
        assertTrue(plan.actions.any { it is StudioAiAction.AdjustTone })
        assertTrue(plan.actions.any { it is StudioAiAction.ApplyFilter && it.filterPreset == FilterPreset.KODAK_WARM })
        assertTrue(plan.actions.any { it is StudioAiAction.AdjustCurves })
        assertFalse(plan.actions.any { it is StudioAiAction.RequiresOnlineOrDiffusion })
    }

    @Test
    fun `added object prompt with only embedded server does not fall back to tone changes`() = runBlocking {
        val runner = runner()

        val addCatPlan = runner.planInSessionPrompt(
            prompt = "Tambahkan kucing yang sedang berlari menghindari hujan",
            activeModel = null,
            hasLocalDiffusionServer = true,
            hasNeuralDiffusionServer = false
        )
        assertTrue(addCatPlan.actions.none { it is StudioAiAction.AdjustTone || it is StudioAiAction.ApplyFilter })
        assertEquals(
            listOf(StudioAiAction.RequiresOnlineOrDiffusion("Tambahkan kucing yang sedang berlari menghindari hujan")),
            addCatPlan.actions
        )

        val scenePlan = runner.planInSessionPrompt(
            prompt = "buat gambar pemandangan gunung senja",
            activeModel = null,
            hasLocalDiffusionServer = true,
            hasNeuralDiffusionServer = false
        )
        assertEquals(
            listOf(StudioAiAction.GenerateWithLocalServer("buat gambar pemandangan gunung senja")),
            scenePlan.actions
        )
    }
}
