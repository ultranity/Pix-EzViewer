package com.perol.asdpl.pixivez.feature.illust

import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager.widget.ViewPager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
import com.perol.asdpl.pixivez.data.storage.EXTERNAL_STORAGE_AUTHORITY
import com.perol.asdpl.pixivez.data.storage.FileBackend
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ViewPagerZoomBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.illust.list.squareThumbnail
import com.perol.asdpl.pixivez.feature.illust.list.workThumbnail
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Exercise the real pager, decoders and file backend with temporary images and synthetic work IDs. */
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

    private fun work(
        id: Int,
        files: List<File>,
    ): IllustX {
        val urls = files.map { file -> file.toURI().toString().let { ImageUrlsX(it, it, it, it) } }
        return IllustX(
            id = id,
            title = "Viewer test",
            type = "illust",
            caption = "",
            restrict = 0,
            user = UserX(-1, "Test", "", ProfileImageUrls("https://source.pixiv.net/common/images/no_profile.png")),
            tags = emptyList(),
            tools = emptyList(),
            create_date = "2026-01-01T00:00:00+00:00",
            page_count = urls.size,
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
    }

    private fun awaitUi(
        message: String,
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 8000
        var ready = false
        while (!ready && SystemClock.elapsedRealtime() < deadline) {
            instrumentation.runOnMainSync { ready = condition() }
            if (!ready) SystemClock.sleep(20)
        }
        assertTrue(message, ready)
    }

    private val history get() = HistoryDatabase.getInstance(context).viewHistoryDao()

    private fun withDetail(
        works: List<IllustX>,
        position: Int = 0,
        thumbWidth: Int = 0,
        square: Boolean = false,
        check: (PictureActivity) -> Unit,
    ) {
        runBlocking {
            BlockViewModel.loadBlockTags()
            BlockViewModel.loadBlockUsers()
        }
        val previous = appSettings.relatedAutoLoad
        try {
            appSettings.relatedAutoLoad = RelatedAutoLoad.Off
            val ids = works.map { IllustCacheRepo.update(it.id, it).id }.toIntArray()
            val intent =
                PictureActivity
                    .intentFor(context, ids, position, squareThumbHint = square)
                    .putExtra(PictureActivity.ARG_THUMB_WIDTH, thumbWidth)
            ActivityScenario.launch<PictureActivity>(intent).use { scenario ->
                lateinit var activity: PictureActivity
                scenario.onActivity { activity = it }
                check(activity)
            }
        } finally {
            appSettings.relatedAutoLoad = previous
            works.forEach { IllustCacheRepo.remove(it.id) }
            runBlocking { works.forEach { history.delete(it.id, isUser = false) } }
        }
    }

    private fun awaitVisit(work: IllustX) {
        runBlocking {
            withTimeout(8000) { while (history.getEntity(work.id) == null) delay(20) }
        }
    }

    private fun PictureActivity.pages(work: IllustX): RecyclerView? =
        supportFragmentManager.fragments
            .filterIsInstance<PictureXFragment>()
            .mapNotNull { it.view?.findViewById<RecyclerView>(R.id.recyclerview) }
            .firstOrNull { (it.adapter as? PicturePageAdapter)?.data?.id == work.id }

    @Test
    fun neighborsShowListBitmapsBeforeSelectionAndOnlyRecordActualVisits() {
        val files =
            listOf(original("left.png", 240, Color.RED), original("current.png", 240, Color.GREEN), original("right.png", 240, Color.BLUE))
        val left = work(-9001, files.take(2))
        val current = work(-9002, listOf(files[1]))
        val right = work(-9003, listOf(files[2])).copy(type = "ugoira")
        val restricted = work(-9005, files.take(1)).copy(sanity_level = 99)
        Glide.get(context).registry.prepend(String::class.java, InputStream::class.java, LocalPictures(files, InputStream::class.java))
        val glide = Glide.with(context)
        val cellWidth = 160
        val thumbnails = listOf(left, right).associateWith { glide.workThumbnail(it.meta.first().medium, cellWidth).submit() }
        try {
            val cached = thumbnails.mapValues { (_, target) -> (target.get(8, TimeUnit.SECONDS) as BitmapDrawable).bitmap }
            withDetail(listOf(left, current, right, restricted), position = 1, thumbWidth = cellWidth) { activity ->
                fun select(position: Int) {
                    instrumentation.runOnMainSync {
                        val pager = activity.findViewById<ViewPager>(R.id.viewpage_picture)
                        pager.setCurrentItem(position, false)
                    }
                }

                awaitUi("Both neighbors should already show their exact grid thumbnails") {
                    cached.all { (work, bitmap) ->
                        val list = activity.pages(work) ?: return@all false
                        val image = list.findViewById<ImageView>(if (work.isUgoira) R.id.preview else R.id.imageview_pic)
                        list.adapter?.itemCount == 1 && (image?.drawable as? BitmapDrawable)?.bitmap === bitmap
                    }
                }
                awaitVisit(current)
                runBlocking {
                    assertNull(history.getEntity(left.id))
                    assertNull(history.getEntity(right.id))
                }
                select(0)
                awaitUi("The selected work must expose all pages and enable the viewer") {
                    val list = activity.pages(left)
                    list?.adapter?.itemCount == 2 && list.findViewById<ImageView>(R.id.imageview_pic)?.isClickable == true
                }
                awaitVisit(left)
                select(2)
                awaitVisit(right)
                instrumentation.runOnMainSync {
                    assertNull(activity.pages(left))
                    assertNull("Never show a restricted neighbor even when its thumbnail is cached", activity.pages(restricted))
                }
                select(1)
                awaitUi("A previously visited neighbor must return in preview mode") { activity.pages(left)?.adapter?.itemCount == 1 }
                runBlocking { assertEquals(1, history.getEntity(left.id)?.count) }
            }
        } finally {
            thumbnails.values.forEach { glide.clear(it) }
        }
    }

    @Test
    fun squareGridReusesItsOwnCropAndShowsProgressForUncachedNeighbors() {
        val files =
            listOf(original("crop.png", 320, Color.RED), original("center.png", 240, Color.GREEN), original("unseen.png", 320, Color.BLUE))
        val left = work(-9011, files.take(1))
        val current = work(-9012, listOf(files[1]))
        val right = work(-9013, files.takeLast(1)).copy(type = "ugoira")
        Glide.get(context).registry.prepend(String::class.java, InputStream::class.java, LocalPictures(files, InputStream::class.java))
        val glide = Glide.with(context)
        val crop = glide.squareThumbnail(left.meta.first().square_medium).submit()
        try {
            val bitmap = (crop.get(8, TimeUnit.SECONDS) as BitmapDrawable).bitmap
            withDetail(listOf(left, current, right), position = 1, square = true) { activity ->
                awaitVisit(current)
                awaitUi("Only the cached square should render during a swipe") {
                    val image = activity.pages(left)?.findViewById<ImageView>(R.id.imageview_pic)
                    val next = activity.pages(right) ?: return@awaitUi false
                    val progress = (next.parent as View).findViewById<View>(R.id.progress_view)
                    (image?.drawable as? BitmapDrawable)?.bitmap === bitmap &&
                        progress.visibility == View.VISIBLE &&
                        next.findViewById<ImageView>(R.id.preview)?.drawable == null
                }
                instrumentation.runOnMainSync { activity.findViewById<ViewPager>(R.id.viewpage_picture).setCurrentItem(2, false) }
                awaitVisit(right)
                awaitUi("Selecting the uncached work should load it and clear the indicator") {
                    val next = activity.pages(right) ?: return@awaitUi false
                    val progress = (next.parent as View).findViewById<View>(R.id.progress_view)
                    val cover = next.findViewById<ImageView>(R.id.preview) ?: return@awaitUi false
                    // A fresh decode can still be wrapped in Glide's cross-fade.
                    progress.visibility != View.VISIBLE && cover.isShown && (cover.drawable?.intrinsicWidth ?: 0) > 0
                }
            }
        } finally {
            glide.clear(crop)
        }
    }

    @Test
    fun rotationKeepsTheSelectedPageAndRestoresTheDetailWindowOnExit() {
        assumeTrue(context.resources.configuration.smallestScreenWidthDp < 600)
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_LANDSCAPE))
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT))
        val files = listOf(original("first.png", 240, Color.BLUE), original("second.png", 240, Color.GREEN))
        Glide.get(context).registry.apply {
            prepend(String::class.java, File::class.java, LocalPictures(files, File::class.java))
            prepend(String::class.java, InputStream::class.java, LocalPictures(files, InputStream::class.java))
        }
        val work = work(-9004, files)
        withDetail(listOf(work)) { detail ->
            awaitVisit(work)
            awaitUi("The first image should open the viewer") {
                detail.hasWindowFocus() && detail.findViewById<ImageView>(R.id.imageview_pic)?.isClickable == true
            }
            var detailHeight = 0
            instrumentation.runOnMainSync {
                detailHeight = detail.findViewById<View>(R.id.viewpage_picture).height
                detail.findViewById<ImageView>(R.id.imageview_pic).performClick()
            }

            fun viewer() = PxEZApp.instance.resumedActivity as? FragmentActivity

            // Use Android's input dispatch so a tap cannot skip the system's rotation transition.
            fun tapButton(id: Int) {
                val point = IntArray(2)
                instrumentation.runOnMainSync {
                    val button = requireNotNull(viewer()).findViewById<View>(id)
                    button.getLocationOnScreen(point)
                    point[0] += button.width / 2
                    point[1] += button.height / 2
                }
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point[0].toFloat(), point[1].toFloat(), 0)
                    instrumentation.sendPointerSync(event)
                    event.recycle()
                }
            }

            awaitUi("The viewer did not finish opening") {
                detail.lifecycle.currentState == Lifecycle.State.CREATED &&
                    viewer()?.findViewById<ViewPager>(R.id.viewpage_zoom)?.hasWindowFocus() == true
            }
            instrumentation.runOnMainSync { requireNotNull(viewer()).findViewById<ViewPager>(R.id.viewpage_zoom).setCurrentItem(1, false) }
            // Toggle both ways, then exit directly in the orientation opposite to the list.
            repeat(3) {
                var target = Configuration.ORIENTATION_UNDEFINED
                instrumentation.runOnMainSync {
                    val activity = requireNotNull(viewer())
                    val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    target = if (landscape) Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE
                    val button = activity.findViewById<View>(R.id.zoom_rotate)
                    val label = if (landscape) R.string.zoom_to_portrait else R.string.zoom_to_landscape
                    assertEquals(activity.getString(label), button.contentDescription)
                }
                tapButton(R.id.zoom_rotate)
                awaitUi("The viewer must rotate with page 2 still selected") {
                    val activity = viewer() ?: return@awaitUi false
                    activity.hasWindowFocus() &&
                        activity.resources.configuration.orientation == target &&
                        activity.findViewById<ViewPager>(R.id.viewpage_zoom)?.currentItem == 1
                }
            }
            tapButton(R.id.zoom_back)
            awaitUi("Exiting the rotated viewer should restore the original detail viewport ($detailHeight px)") {
                val activity = PxEZApp.instance.resumedActivity as? PictureActivity ?: return@awaitUi false
                activity.hasWindowFocus() && activity.findViewById<View>(R.id.viewpage_picture).height == detailHeight
            }
        }
    }

    @Test
    fun zoomDecodesOriginalsRetriesCorruptImagesAndReleasesPages() {
        val files = listOf(original("画 1.png", 240, Color.BLUE), original("画 2.png", 160, Color.GREEN))
        Glide.get(context).registry.prepend(String::class.java, File::class.java, LocalPictures(files, File::class.java))
        val viewer = ContextThemeWrapper(context, R.style.AppTheme)
        val work = work(-1, files)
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
                    awaitUi(message) {
                        parent.measure(
                            View.MeasureSpec.makeMeasureSpec(screen.width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(screen.height, View.MeasureSpec.EXACTLY),
                        )
                        parent.layout(0, 0, screen.width, screen.height)
                        parent.draw(canvas)
                        condition()
                    }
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
    private class LocalPictures<T : Any>(
        files: List<File>,
        private val type: Class<T>,
    ) : ModelLoaderFactory<String, T> {
        private val originals = files.associateBy { it.toURI().toString() }

        override fun build(multiFactory: MultiModelLoaderFactory) =
            object : ModelLoader<String, T> {
                private val loader = multiFactory.build(File::class.java, type)

                override fun handles(model: String) = model in originals

                override fun buildLoadData(
                    model: String,
                    width: Int,
                    height: Int,
                    options: Options,
                ) = loader.buildLoadData(originals.getValue(model), width, height, options)
            }

        override fun teardown() = Unit
    }
}
