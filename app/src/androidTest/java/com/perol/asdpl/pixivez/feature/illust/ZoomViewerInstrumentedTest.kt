package com.perol.asdpl.pixivez.feature.illust

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bumptech.glide.Glide
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.load.model.UnitModelLoader
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
import com.perol.asdpl.pixivez.data.storage.EXTERNAL_STORAGE_AUTHORITY
import com.perol.asdpl.pixivez.data.storage.FileBackend
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ViewPagerZoomBinding
import com.perol.asdpl.pixivez.feature.download.Works
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** Exercise the device decoders and file backend without changing the account, storage root or history. */
@RunWith(AndroidJUnit4::class)
class ZoomViewerInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule
    val temp = TemporaryFolder(context.cacheDir)

    private fun original(
        name: String,
        width: Int,
        color: Int,
    ): File {
        val file = temp.newFile(name)
        val bitmap = Bitmap.createBitmap(width, 320, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        return file
    }

    @Test
    fun localCopyKeepsConflictingBytesAndRecoversOnlyTheSameOriginal() {
        val source = original("original.png", 240, Color.BLUE)
        assertTrue(Works.isCompatibleImageFile(source, "1.png"))
        assertFalse(Works.isCompatibleImageFile(source, "1.jpg"))
        val volume = temp.newFolder("volume")
        val dir = File(volume, "pictures").apply { check(mkdir()) }
        val backend = FileBackend(mapOf("primary" to volume))
        val tree = DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:pictures")
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, "primary:pictures")
        val name = "图 1.png"

        fun commit(file: File) =
            file.inputStream().use { input ->
                Storage.run { backend.writeLocked(listOf(name), root, Storage.ExistingFile.Verify, input) }
            }

        val created = commit(source)
        assertNotNull(created)
        assertNull(commit(original("different.png", 128, Color.GREEN)))
        assertEquals(created, commit(source))
        assertArrayEquals(source.readBytes(), File(dir, name).readBytes())
    }

    @Test
    fun zoomDecodesOriginalsRetriesCorruptImagesAndReleasesPages() {
        val files = listOf(original("画 1.png", 240, Color.BLUE), original("画 2.png", 160, Color.GREEN))
        val urls = files.map { file -> file.toURI().toString().let { ImageUrlsX(it, it, it, it) } }
        Glide.get(context).registry.prepend(String::class.java, File::class.java, LocalPictures(files))
        val viewer = ContextThemeWrapper(context, R.style.AppTheme)
        val work =
            IllustX(
                id = -1,
                title = "Viewer test",
                type = "illust",
                caption = "",
                restrict = 0,
                user = UserX(-1, "Test", "", ProfileImageUrls("")),
                tags = emptyList(),
                tools = emptyList(),
                create_date = "2026-01-01",
                page_count = 2,
                width = 240,
                height = 320,
                sanity_level = 0,
                x_restrict = 0,
                series = null,
                meta = urls,
                total_view = 0,
                total_bookmarks = 0,
                visible = true,
                is_muted = false,
                illust_ai_type = 0,
                illust_book_style = 0,
            )
        var toggles = 0
        val adapter = ZoomPagerAdapter(viewer, work, onToggleHud = { toggles++ })
        val screen = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen)
        try {
            for ((page, file) in files.withIndex()) {
                val intact = file.readBytes()
                if (page == 1) file.writeBytes(intact.copyOf(4))
                lateinit var parent: FrameLayout
                lateinit var binding: ViewPagerZoomBinding
                instrumentation.runOnMainSync {
                    parent = FrameLayout(viewer)
                    binding = ViewPagerZoomBinding.bind(adapter.instantiateItem(parent, page) as View)
                }

                fun awaitFrame(
                    message: String,
                    condition: () -> Boolean,
                ) {
                    val deadline = SystemClock.elapsedRealtime() + 8000
                    var ready = false
                    while (!ready && SystemClock.elapsedRealtime() < deadline) {
                        instrumentation.runOnMainSync {
                            parent.measure(
                                View.MeasureSpec.makeMeasureSpec(screen.width, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(screen.height, View.MeasureSpec.EXACTLY),
                            )
                            parent.layout(0, 0, screen.width, screen.height)
                            parent.draw(canvas)
                            ready = condition()
                        }
                        if (!ready) SystemClock.sleep(20)
                    }
                    assertTrue(message, ready)
                }
                if (page == 1) {
                    awaitFrame("Corrupt original must offer a retry") { binding.zoomErrorView.visibility == View.VISIBLE }
                    assertNull(adapter.currentFile(page))
                    file.writeBytes(intact)
                    instrumentation.runOnMainSync {
                        binding.zoomRetryButton.performClick()
                    }
                }
                awaitFrame("Image on page $page failed to decode") { binding.photoviewZoom.isImageLoaded }
                assertEquals(if (page == 0) 240 else 160, binding.photoviewZoom.sWidth)
                assertEquals(if (page == 0) Color.BLUE else Color.GREEN, screen.getPixel(240, 320))
                assertArrayEquals(intact, requireNotNull(adapter.currentFile(page)).readBytes())
                instrumentation.runOnMainSync {
                    val now = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(now, now, action, 240f, 320f, 0)
                        binding.photoviewZoom.dispatchTouchEvent(event)
                        event.recycle()
                    }
                }
                awaitFrame("Single tap must toggle the controls once") { toggles == page * 2 + 1 }
                instrumentation.runOnMainSync {
                    binding.photoviewZoom.performClick()
                    adapter.resetZoom(page)
                    adapter.destroyItem(parent, page, binding.root)
                }
                assertEquals("Accessibility click", (page + 1) * 2, toggles)
                assertNull(adapter.currentFile(page))
            }
        } finally {
            instrumentation.runOnMainSync { adapter.releaseAll() }
            screen.recycle()
        }
    }

    /** Only serve these test files. Real URLs continue to use the app's own loaders. */
    private class LocalPictures(
        files: List<File>,
    ) : ModelLoaderFactory<String, File> {
        private val originals = files.associateBy { it.toURI().toString() }

        override fun build(multiFactory: MultiModelLoaderFactory) =
            object : ModelLoader<String, File> {
                override fun handles(model: String) = model in originals

                override fun buildLoadData(
                    model: String,
                    width: Int,
                    height: Int,
                    options: Options,
                ) = UnitModelLoader.getInstance<File>().buildLoadData(originals.getValue(model), width, height, options)
            }

        override fun teardown() = Unit
    }
}
