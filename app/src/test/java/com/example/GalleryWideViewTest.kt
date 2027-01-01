package com.example

import android.net.Uri
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.FileSource
import com.example.model.SortOption
import com.example.ui.screens.GalleryDensityLevel
import com.example.ui.screens.GalleryGridEntry
import com.example.ui.screens.buildGalleryGridEntries
import com.example.ui.screens.findFirstVisibleMediaKey
import com.example.ui.screens.findGridEntryIndexByKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class GalleryWideViewTest {

    private fun fakePhoto(id: String, modifiedMillis: Long): FileItem {
        return FileItem(
            id = id,
            name = "$id.jpg",
            uri = Uri.parse("content://media/external/images/media/${id.hashCode()}"),
            path = "/storage/emulated/0/DCIM/$id.jpg",
            sizeBytes = 1024L * 512L,
            lastModifiedMillis = modifiedMillis,
            mimeType = "image/jpeg",
            extension = "jpg",
            category = FileCategory.IMAGE,
            source = FileSource.MEDIA_STORE_IMAGE,
            bucketName = "Camera"
        )
    }

    @Test
    fun `density levels cover all 5 modes with responsive portrait and landscape layouts`() {
        assertEquals(5, GalleryDensityLevel.entries.size)
        assertTrue(GalleryDensityLevel.WIDE.photoAspectRatio > GalleryDensityLevel.STANDARD.photoAspectRatio)
        assertTrue(GalleryDensityLevel.COMPACT.portraitPhotoCols > GalleryDensityLevel.STANDARD.portraitPhotoCols)
        assertTrue(GalleryDensityLevel.STANDARD.portraitPhotoCols > GalleryDensityLevel.WIDE.portraitPhotoCols)
        assertTrue(GalleryDensityLevel.WIDE.portraitPhotoCols > GalleryDensityLevel.FOCUS.portraitPhotoCols)
        assertTrue(GalleryDensityLevel.WIDE.landscapePhotoCols > GalleryDensityLevel.WIDE.portraitPhotoCols)
        assertTrue(GalleryDensityLevel.FOCUS.thumbSizePx > GalleryDensityLevel.COMPACT.thumbSizePx)

        // Pinch outward/inward stepping & clamping
        assertEquals(GalleryDensityLevel.COMPACT, GalleryDensityLevel.COMPACT.zoomOut())
        assertEquals(GalleryDensityLevel.STANDARD, GalleryDensityLevel.COMPACT.zoomIn())
        assertEquals(GalleryDensityLevel.WIDE, GalleryDensityLevel.LARGE.zoomIn())
        assertEquals(GalleryDensityLevel.FOCUS, GalleryDensityLevel.WIDE.zoomIn())
        assertEquals(GalleryDensityLevel.FOCUS, GalleryDensityLevel.FOCUS.zoomIn())
    }

    @Test
    fun `buildGalleryGridEntries deduplicates items and groups by date for date sorts`() {
        val now = 1_800_000_000_000L
        val oneDay = 24L * 60L * 60L * 1000L
        val p1 = fakePhoto("today_a", now - 10_000L)
        val p1Dup = fakePhoto("today_a", now - 10_000L)
        val p2 = fakePhoto("yesterday_a", now - oneDay - 10_000L)
        val p3 = fakePhoto("older_a", now - 40L * oneDay)

        val grouped = buildGalleryGridEntries(
            items = listOf(p1, p1Dup, p2, p3),
            sortOption = SortOption.DATE_DESC,
            nowMillis = now
        )
        val mediaItems = grouped.filterIsInstance<GalleryGridEntry.MediaItem>()
        val headers = grouped.filterIsInstance<GalleryGridEntry.SectionHeader>()

        assertEquals("Duplicates must be removed", 3, mediaItems.size)
        assertTrue("Date headers must be created", headers.size >= 2)
        assertEquals("Today", headers.first().title)
        assertEquals(grouped.size, grouped.map { it.entryKey }.distinct().size)

        // Non-date sort keeps a clean flat grid without date headers
        val flat = buildGalleryGridEntries(
            items = listOf(p1, p2, p3),
            sortOption = SortOption.NAME_ASC,
            nowMillis = now
        )
        assertTrue(flat.none { it is GalleryGridEntry.SectionHeader })
        assertEquals(3, flat.size)
    }

    @Test
    fun `scroll anchoring skips headers and resolves exact media index across density changes`() {
        val now = 1_800_000_000_000L
        val p1 = fakePhoto("img_1", now - 1_000L)
        val p2 = fakePhoto("img_2", now - 2_000L)
        val entries = buildGalleryGridEntries(listOf(p1, p2), SortOption.DATE_DESC, now)

        assertTrue(entries.first() is GalleryGridEntry.SectionHeader)
        assertEquals(p1.stableKey, findFirstVisibleMediaKey(entries, listOf(0, 1, 2)))
        assertEquals(2, findGridEntryIndexByKey(entries, p2.stableKey))
    }
}
