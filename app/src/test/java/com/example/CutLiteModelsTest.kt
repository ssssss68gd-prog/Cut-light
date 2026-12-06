package com.example

import com.example.data.model.AiProvider
import com.example.data.model.AiSettings
import com.example.data.model.AiStylePreset
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.data.model.GoogleAccountProfile
import com.example.data.model.Project
import com.example.data.model.ProjectSnapshot
import com.example.data.model.StudioTab
import com.example.data.model.TimelineClip
import com.example.ui.components.formatDurationShort
import com.example.ui.components.formatTimecode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutLiteModelsTest {

    @Test
    fun `clip effective duration respects trim and speed`() {
        val clip = TimelineClip(
            projectId = "p1",
            orderIndex = 0,
            sourceUri = "content://video/1",
            displayName = "clip1.mp4",
            sourceDurationMs = 10_000L,
            trimStartMs = 2_000L,
            trimEndMs = 8_000L,
            speed = 2.0f,
            volume = 0.8f,
            sharpness = 0.4f,
            denoise = 0.25f
        )
        assertEquals(6_000L, clip.trimmedSourceDurationMs)
        assertEquals(3_000L, clip.effectiveDurationMs)
    }

    @Test
    fun `image clip enforces minimum 500ms effective duration`() {
        val imageClip = TimelineClip(
            projectId = "p1",
            orderIndex = 0,
            sourceUri = "content://photo/1",
            displayName = "still.jpg",
            sourceDurationMs = 3_000L,
            trimStartMs = 0L,
            trimEndMs = 350L,
            speed = 2.0f,
            isImage = true
        )
        assertEquals(500L, imageClip.effectiveDurationMs)
    }

    @Test
    fun `project snapshot totals clip effective durations`() {
        val project = Project(id = "p1", title = "Edit")
        val c1 = TimelineClip(
            projectId = "p1",
            orderIndex = 0,
            sourceUri = "file://a.mp4",
            displayName = "a.mp4",
            sourceDurationMs = 4_000L,
            speed = 1.0f
        )
        val c2 = TimelineClip(
            projectId = "p1",
            orderIndex = 1,
            sourceUri = "file://b.mp4",
            displayName = "b.mp4",
            sourceDurationMs = 4_000L,
            speed = 0.5f
        )
        val snapshot = ProjectSnapshot(project = project, clips = listOf(c1, c2), overlays = emptyList())
        assertEquals(12_000L, snapshot.totalDurationMs)
    }

    @Test
    fun `studio tabs and export presets cover video photo and ai workflows`() {
        assertEquals(3, StudioTab.entries.size)
        assertEquals(ExportAspectRatio.WIDESCREEN_16_9.widthRatio, 16)
        assertEquals(ExportAspectRatio.VERTICAL_9_16.heightRatio, 16)
        assertEquals(2160, ExportResolution.P2160.heightPx)
        assertEquals(60, ExportFps.FPS_60.fps)
        assertTrue(AiStylePreset.FAST_SHORT.targetClipSeconds < AiStylePreset.CINEMATIC.targetClipSeconds)
        assertFalse(GoogleAccountProfile().isSignedIn)
        assertTrue(GoogleAccountProfile(email = "creator@gmail.com").isSignedIn)
    }

    @Test
    fun `ai settings resolve default model and configured state`() {
        val empty = AiSettings(provider = AiProvider.ANTHROPIC, apiKey = "  ")
        assertFalse(empty.isConfigured)
        assertEquals(AiProvider.ANTHROPIC.defaultModel, empty.activeModel)

        val custom = AiSettings(
            provider = AiProvider.OPENAI,
            apiKey = "sk-test-key",
            modelOverride = "gpt-4.1-mini"
        )
        assertTrue(custom.isConfigured)
        assertEquals("gpt-4.1-mini", custom.activeModel)
    }

    @Test
    fun `timecode formatting outputs mm ss cc`() {
        assertEquals("00:00.00", formatTimecode(0L))
        assertEquals("01:05.25", formatTimecode(65_250L))
        assertEquals("1m 05s", formatDurationShort(65_250L))
        assertEquals("4.5s", formatDurationShort(4_500L))
    }
}
