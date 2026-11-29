package com.perol.asdpl.pixivez.feature.settings

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.GridLayout
import android.widget.LinearLayout
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.CardStylePreset
import com.perol.asdpl.pixivez.data.WorkColorChoice
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.CardStyleAxisBinding
import com.perol.asdpl.pixivez.databinding.FragmentCardStyleBinding
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.illust.list.CardDock
import com.perol.asdpl.pixivez.feature.illust.list.CardDockTarget
import com.perol.asdpl.pixivez.feature.illust.list.CardPositionSlider
import com.perol.asdpl.pixivez.feature.illust.list.CardRect
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard
import com.perol.asdpl.pixivez.feature.illust.list.cardPositionOf
import com.perol.asdpl.pixivez.feature.illust.list.clampToImage
import com.perol.asdpl.pixivez.feature.illust.list.snapCenter
import com.perol.asdpl.pixivez.feature.illust.springForce
import com.perol.asdpl.pixivez.ui.common.dp
import java.text.NumberFormat
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

class CardStyleFragment : Fragment(R.layout.fragment_card_style) {
    private var _binding: FragmentCardStyleBinding? = null
    private val binding get() = _binding!!
    private var previewCard: WorkCard? = null
    private val editor: CardStyleEditorState by viewModels()
    private val history get() = editor.history
    private var rendering = false
    private val percent = NumberFormat.getPercentInstance()
    private val anchors = mutableListOf<MaterialButton>()
    private var renderedStyle = CardStyle()
    private var positionState: PositionControls? = null
    private lateinit var bookmarkSwatches: ThemeColorSwatches
    private lateinit var highlightSwatches: ThemeColorSwatches
    private var panelAnimation: SpringAnimation? = null
    private var selectionOutlineListener: ViewTreeObserver.OnPreDrawListener? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCardStyleBinding.bind(view)
        val config = resources.configuration
        val twoPanes = config.screenWidthDp >= 600 || config.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (twoPanes) {
            binding.root.orientation = LinearLayout.HORIZONTAL
            binding.previewPanel.updateLayoutParams<LinearLayout.LayoutParams> {
                width = 210.dp
                height = LinearLayout.LayoutParams.MATCH_PARENT
            }
            binding.editorPanel.updateLayoutParams<LinearLayout.LayoutParams> {
                width = 0
                height = LinearLayout.LayoutParams.MATCH_PARENT
            }
        }
        val cardWidth = minOf(170, (config.screenHeightDp - 180).coerceAtLeast(100))
        binding.previewCard.root.updateLayoutParams { width = cardWidth.dp }
        binding.previewStates.layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        binding.controls.isSaveFromParentEnabled = false
        binding.previewPanel.isSaveFromParentEnabled = false
        binding.customPreset.background =
            GradientDrawable().apply {
                cornerRadius = 8.dp.toFloat()
                setStroke(1.dp, MaterialColors.getColor(view, MaterialR.attr.colorOutline), 4.dp.toFloat(), 3.dp.toFloat())
            }
        Element.entries.forEach { binding.elements.addTab(binding.elements.newTab().setText(it.label)) }
        selectElement(Element.entries[savedInstanceState?.getInt(SELECTED_ELEMENT) ?: 0])
        setupPreview()
        setupControls()
        setupMenu()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.let { outState.putInt(SELECTED_ELEMENT, it.elements.selectedTabPosition) }
    }

    override fun onDestroyView() {
        panelAnimation?.cancel()
        panelAnimation = null
        selectionOutlineListener?.let(binding.previewCard.content.viewTreeObserver::removeOnPreDrawListener)
        selectionOutlineListener = null
        anchors.clear()
        positionState = null
        previewCard = null
        _binding = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        val host = requireActivity()
        if (host.isFinishing) {
            val edit = history.current
            if (edit.bookmarkColor != appSettings.workBookmarkColor || edit.highlightColor != appSettings.workHighlightColor) {
                appSettings.workBookmarkColor = edit.bookmarkColor
                appSettings.workHighlightColor = edit.highlightColor
                // Let the host finish before recreating the other activities.
                android.os.Handler(android.os.Looper.getMainLooper()).post { ThemeUtil.applyColors() }
            }
        }
        super.onDestroy()
    }

    private fun setupMenu() {
        (requireActivity() as MenuHost).addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(
                    menu: Menu,
                    menuInflater: MenuInflater,
                ) {
                    menuInflater.inflate(R.menu.card_style, menu)
                }

                override fun onPrepareMenu(menu: Menu) {
                    menu.findItem(R.id.undo_card_style).isEnabled = history.canUndo
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    if (menuItem.itemId != R.id.undo_card_style) return false
                    appSettings.setCardStyle(history.undo().style)
                    render()
                    return true
                }
            },
            viewLifecycleOwner,
        )
    }

    private val element get() = Element.entries[binding.elements.selectedTabPosition]

    private fun selectElement(element: Element) {
        binding.elements.getTabAt(element.ordinal)!!.select()
    }

    private fun setupPreview() {
        val preview = binding.previewCard
        previewCard = preview.createWorkCardPreview()
        bindDrag(preview.avatar, Element.AVATAR)
        bindDrag(preview.bookmarkSlot, Element.BOOKMARK)
        bindDrag(preview.count, Element.BADGE)
        preview.textBar.setOnClickListener { selectElement(Element.TEXT) }
        preview.textBar.isFocusable = true
        preview.textBar.contentDescription = getString(R.string.card_style_text)

        val context = preview.root.context
        val shapeStyle = TypedValue()
        check(context.theme.resolveAttribute(MaterialR.attr.shapeAppearanceCornerExtraSmall, shapeStyle, true)) {
            "Missing shapeAppearanceCornerExtraSmall in the card editor theme"
        }
        val shape = ShapeAppearanceModel.builder(context, shapeStyle.resourceId, 0).build()
        val outline =
            MaterialShapeDrawable(shape).apply {
                alpha = 0
                setPaintStyle(Paint.Style.STROKE)
                setStroke(2.dp.toFloat(), MaterialColors.getColor(preview.root, androidx.appcompat.R.attr.colorPrimary))
            }
        preview.content.overlay.add(outline)
        val origin = IntArray(2)
        val location = IntArray(2)
        val bounds = Rect()
        selectionOutlineListener =
            ViewTreeObserver
                .OnPreDrawListener {
                    val selected =
                        when (element) {
                            Element.AVATAR -> preview.avatar
                            Element.BOOKMARK -> preview.bookmarkSlot.takeIf { preview.bookmark.isVisible }
                            Element.BADGE -> preview.count
                            else -> preview.textBar
                        }
                    if (selected?.isShown == true && selected.alpha > 0f) {
                        preview.content.getLocationInWindow(origin)
                        selected.getLocationInWindow(location)
                        val left = location[0] - origin[0]
                        val top = location[1] - origin[1]
                        bounds.set(left, top, left + selected.width, top + selected.height)
                    } else {
                        bounds.setEmpty()
                    }
                    if (outline.bounds != bounds) {
                        outline.bounds = bounds
                        outline.alpha = if (bounds.isEmpty) 0 else 255
                        outline.invalidateSelf()
                    }
                    syncPosition()
                    true
                }.also(preview.content.viewTreeObserver::addOnPreDrawListener)
    }

    private fun setupControls() =
        with(binding) {
            presetDefault.setOnClickListener { applyStyle(CardStylePreset.DEFAULT.style) }
            presetMinimal.setOnClickListener { applyStyle(CardStylePreset.MINIMAL.style) }
            presetInfo.setOnClickListener { applyStyle(CardStylePreset.INFO_BAR.style) }
            elements.addOnTabSelectedListener(
                object : TabLayout.OnTabSelectedListener {
                    override fun onTabSelected(tab: TabLayout.Tab) {
                        renderControls(renderedStyle)
                        controlsScroll.scrollTo(0, 0)
                        animatePanel()
                    }

                    override fun onTabUnselected(tab: TabLayout.Tab) = Unit

                    override fun onTabReselected(tab: TabLayout.Tab) = Unit
                },
            )
            stateBookmarked.setOnCheckedChangeListener { _, checked ->
                editor.bookmarked = checked
                renderPreviewStates()
            }
            stateFollowing.setOnCheckedChangeListener { _, checked ->
                editor.followed = checked
                renderPreviewStates()
            }
            stateDownloaded.setOnCheckedChangeListener { _, checked ->
                editor.downloaded = checked
                renderPreviewStates()
            }
            setupColorControls()
            setupPositionControls()
            overlayDock.addOnButtonCheckedListener { _, id, checked ->
                if (checked) updateStyle { withDock(element, id == R.id.dock_text) }
            }
            overlayVisible.setOnCheckedChangeListener { _, checked ->
                updateStyle {
                    when (element) {
                        Element.AVATAR -> copy(avatarVisible = checked)
                        Element.BOOKMARK -> copy(bookmarkVisible = checked)
                        Element.BADGE -> copy(badgeVisible = checked)
                        else -> this
                    }
                }
            }
            overlaySize.addOnButtonCheckedListener { _, id, checked ->
                if (checked) {
                    val size =
                        when (id) {
                            R.id.size_small -> CardSize.SMALL
                            R.id.size_large -> CardSize.LARGE
                            else -> CardSize.MEDIUM
                        }
                    updateStyle {
                        when (element) {
                            Element.AVATAR -> copy(avatarSize = size)
                            Element.BOOKMARK -> copy(bookmarkSize = size)
                            Element.BADGE -> copy(badgeSize = size)
                            else -> this
                        }
                    }
                }
            }
            bindSlider(overlayOpacity, R.string.card_style_opacity) { value ->
                val opacity = value.roundToInt()
                when (element) {
                    Element.AVATAR -> copy(avatarOpacity = opacity)
                    Element.BOOKMARK -> copy(bookmarkOpacity = opacity)
                    Element.BADGE -> copy(badgeOpacity = opacity)
                    else -> this
                }
            }
            bindSlider(overlayRadius, R.string.card_style_corner_radius) { value ->
                val radius = value / 100f
                when (element) {
                    Element.AVATAR -> copy(avatarRadius = radius)
                    Element.BOOKMARK -> copy(bookmarkRadius = radius)
                    Element.BADGE -> copy(badgeRadius = radius)
                    else -> this
                }
            }
            resetPosition.setOnClickListener {
                updateStyle {
                    when (element) {
                        Element.AVATAR -> copy(avatarPosition = null, avatarDocked = false)
                        Element.BOOKMARK -> copy(bookmarkPosition = null, bookmarkDocked = false)
                        Element.BADGE -> copy(badgePosition = null)
                        else -> this
                    }
                }
            }
            authorVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(authorVisible = checked).undockWithoutText() } }
            titleVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(titleVisible = checked).undockWithoutText() } }
        }

    private fun setupColorControls() {
        val context = requireContext()
        val edit = history.current

        fun choices(resolve: (String) -> Int) =
            WorkColorChoice.choices.map {
                ThemeColorSwatches.Swatch(it, getString(ThemeUtil.workColorLabel(it)), resolve(it))
            }

        bookmarkSwatches =
            ThemeColorSwatches.create(context, choices(context::workBookmarkColor), edit.bookmarkColor) { choice ->
                editor.bookmarked = true
                commit(history.current.copy(bookmarkColor = choice))
            }
        highlightSwatches =
            ThemeColorSwatches.create(context, choices(context::workHighlightColor), edit.highlightColor) { choice ->
                editor.followed = true
                editor.downloaded = true
                commit(history.current.copy(highlightColor = choice))
            }
        binding.bookmarkColors.addView(bookmarkSwatches)
        binding.highlightColors.addView(highlightSwatches)
    }

    private fun setupPositionControls() =
        with(binding) {
            val anchorLabels = resources.getStringArray(R.array.card_style_anchor_positions)
            val cell = resources.getDimensionPixelSize(MaterialR.dimen.mtrl_min_touch_target_size)
            anchorPositions.forEachIndexed { index, position ->
                val button =
                    MaterialButton(root.context, null, MaterialR.attr.materialButtonTonalStyle).apply {
                        id = View.generateViewId()
                        isCheckable = true
                        setToggleCheckedStateOnClick(false)
                        minimumWidth = 0
                        minimumHeight = 0
                        insetTop = 4.dp
                        insetBottom = 4.dp
                        setPadding(0, 0, 0, 0)
                        text = "•"
                        contentDescription = anchorLabels[index]
                        setOnClickListener { updateStyle { withOverlay(element, position, null) } }
                    }
                this@CardStyleFragment.anchors += button
                anchors.addView(
                    button,
                    GridLayout.LayoutParams(GridLayout.spec(index / 3), GridLayout.spec(index % 3)).apply {
                        width = cell
                        height = cell
                    },
                )
            }
            positionControls.doOnLayout {
                if (it.width < 380.dp) {
                    positionControls.orientation = LinearLayout.VERTICAL
                    positionSliders.updateLayoutParams<LinearLayout.LayoutParams> { width = LinearLayout.LayoutParams.MATCH_PARENT }
                }
            }
            bindAxis(positionX, R.string.card_style_x, horizontal = true)
            bindAxis(positionY, R.string.card_style_y, horizontal = false)
        }

    private fun bindAxis(
        axis: CardStyleAxisBinding,
        label: Int,
        horizontal: Boolean,
    ) {
        axis.root.layoutDirection = View.LAYOUT_DIRECTION_LTR
        axis.direction.text = if (horizontal) "↔" else "↕"
        axis.decrement.text = "−"
        axis.increment.text = "+"
        axis.decrement.contentDescription = getString(R.string.card_style_decrease, getString(label))
        axis.increment.contentDescription = getString(R.string.card_style_increase, getString(label))

        fun change(
            style: CardStyle,
            position: Float,
        ) = style.withOverlay(
            element,
            positionState!!.position.let { if (horizontal) it.copy(x = position) else it.copy(y = position) },
            null,
        )

        fun range() = positionState!!.let { if (horizontal) it.x else it.y }
        bindSlider(axis.position, label) { value -> change(this, range().snap(value)) }
        axis.decrement.setOnClickListener {
            updateStyle { change(this, range().step(axis.position.value / 100f, -1)) }
        }
        axis.increment.setOnClickListener {
            updateStyle { change(this, range().step(axis.position.value / 100f, 1)) }
        }
    }

    private fun animatePanel() {
        panelAnimation?.cancel()
        val panel = if (element == Element.TEXT) binding.textControls else binding.overlayControls
        if (panel.context.systemAnimationsEnabled()) {
            panel.alpha = 0f
            panelAnimation =
                SpringAnimation(panel, SpringAnimation.ALPHA).apply {
                    spring = panel.context.springForce(MaterialR.attr.motionSpringFastEffects).apply { finalPosition = 1f }
                    start()
                }
        } else {
            panel.alpha = 1f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindDrag(
        overlay: View,
        target: Element,
    ) {
        overlay.contentDescription = getString(target.label)
        overlay.setOnClickListener { selectElement(target) }
        overlay.isFocusable = true
        val image = binding.previewCard.image
        val slop = ViewConfiguration.get(overlay.context).scaledTouchSlop
        val snapDistance = 8.dp
        var pointer = MotionEvent.INVALID_POINTER_ID
        var startX = 0f
        var startY = 0f
        var grabX = 0f
        var grabY = 0f
        var anchor: CardPosition? = null
        var dock: CardDock? = null
        var position: CardPosition? = null
        overlay.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!view.isClickable) return@setOnTouchListener false
                    pointer = event.getPointerId(0)
                    val screenPosition = IntArray(2)
                    view.getLocationOnScreen(screenPosition)
                    startX = screenPosition[0] + event.x
                    startY = screenPosition[1] + event.y
                    grabX = event.x - view.width / 2f
                    grabY = event.y - view.height / 2f
                    anchor = null
                    dock = null
                    position = null
                    view.parent.requestDisallowInterceptTouchEvent(true)
                }

                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer)
                    if (index < 0) return@setOnTouchListener true
                    val screenPosition = IntArray(2)
                    view.getLocationOnScreen(screenPosition)
                    val x = screenPosition[0] + event.getX(index)
                    val y = screenPosition[1] + event.getY(index)
                    val dx = x - startX
                    val dy = y - startY
                    if (position != null || dx * dx + dy * dy > slop * slop) {
                        if (position == null) selectElement(target)
                        val imagePosition = IntArray(2)
                        image.getLocationOnScreen(imagePosition)
                        val requested =
                            cardPositionOf(
                                x - grabX - imagePosition[0],
                                y - grabY - imagePosition[1],
                                image.width,
                                image.height,
                                view.width,
                                view.height,
                            )
                        val current = history.current.style
                        val snap =
                            requested.snapCenter(
                                image.width,
                                image.height,
                                view.width,
                                view.height,
                                snapDistance,
                                dockTarget(target),
                            )
                        if ((snap.anchor != null && snap.anchor != anchor) || (snap.dock != null && snap.dock != dock)) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        anchor = snap.anchor
                        dock = snap.dock
                        position = snap.position
                        val draft = current.withOverlay(target, snap.position, snap.dock)
                        renderPreview(draft)
                        renderControls(draft)
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    if (event.getPointerId(event.actionIndex) == pointer) {
                        val next = position
                        if (next == null) view.performClick() else updateStyle { withOverlay(target, next, dock) }
                        pointer = MotionEvent.INVALID_POINTER_ID
                        view.parent.requestDisallowInterceptTouchEvent(false)
                    }

                MotionEvent.ACTION_CANCEL -> {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    render()
                    view.parent.requestDisallowInterceptTouchEvent(false)
                }
            }
            true
        }
    }

    private fun dockTarget(target: Element): CardDockTarget? {
        val dock =
            when (target) {
                Element.AVATAR -> CardDock.AVATAR_START
                Element.BOOKMARK -> CardDock.BOOKMARK_END
                Element.BADGE, Element.TEXT -> return null
            }
        val bar = binding.previewCard.textBar
        val image = binding.previewCard.image
        val area =
            if (bar.isVisible && bar.height > 0) {
                CardRect(bar.left - image.left, bar.top - image.top, bar.width, bar.height)
            } else {
                CardRect(0, image.height, image.width, 48.dp)
            }
        return CardDockTarget(dock, area)
    }

    private fun CardStyle.withOverlay(
        overlay: Element,
        position: CardPosition,
        dock: CardDock?,
    ): CardStyle {
        if (dock != null) return withDock(overlay, true)
        val rtl = binding.previewCard.content.layoutDirection == View.LAYOUT_DIRECTION_RTL
        return when (overlay) {
            Element.AVATAR ->
                copy(
                    avatarPosition = position.takeUnless { it == CardPosition(if (rtl) 1f else 0f, 0f) },
                    avatarDocked = false,
                )
            Element.BOOKMARK ->
                copy(
                    bookmarkPosition = position.takeUnless { it == CardPosition(if (rtl) 0f else 1f, 1f) },
                    bookmarkDocked = false,
                )
            Element.BADGE -> copy(badgePosition = position)
            Element.TEXT -> this
        }
    }

    private fun CardStyle.withDock(
        element: Element,
        docked: Boolean,
    ): CardStyle {
        val style =
            when (element) {
                Element.AVATAR -> copy(avatarDocked = docked)
                Element.BOOKMARK -> copy(bookmarkDocked = docked)
                else -> this
            }
        return if (docked && !style.authorVisible && !style.titleVisible) style.copy(authorVisible = true) else style
    }

    private fun CardStyle.undockWithoutText(): CardStyle =
        if (authorVisible || titleVisible) this else copy(avatarDocked = false, bookmarkDocked = false)

    private enum class Element(
        val label: Int,
    ) {
        AVATAR(R.string.card_style_avatar),
        BOOKMARK(R.string.card_style_bookmark),
        BADGE(R.string.card_style_badge),
        TEXT(R.string.card_style_text),
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindSlider(
        slider: Slider,
        label: Int,
        update: CardStyle.(Float) -> CardStyle,
    ) {
        var tracking = false
        var cancelled = false
        slider.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_CANCEL) cancelled = true
            false
        }
        slider.contentDescription = getString(label)
        slider.setLabelFormatter { percent.format(it / 100.0) }
        slider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            if (tracking) {
                renderPreview(history.current.style.update(value))
            } else {
                updateStyle { update(value) }
            }
        }
        slider.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {
                    tracking = true
                    cancelled = false
                }

                override fun onStopTrackingTouch(slider: Slider) {
                    tracking = false
                    if (cancelled) render() else updateStyle { update(slider.value) }
                }
            },
        )
    }

    private fun updateStyle(update: CardStyle.() -> CardStyle) {
        if (!rendering) applyStyle(history.current.style.update())
    }

    private fun applyStyle(style: CardStyle) = commit(history.current.copy(style = style))

    private fun commit(edit: CardStyleEdit) {
        if (edit.style != history.current.style) appSettings.setCardStyle(edit.style)
        history.commit(edit)
        render()
    }

    private fun render() {
        val edit = history.current
        renderPreview(edit.style)
        renderControls(edit.style)
        renderPreviewStates()
        bookmarkSwatches.select(edit.bookmarkColor)
        highlightSwatches.select(edit.highlightColor)
        (requireActivity() as MenuHost).invalidateMenu()
    }

    private fun renderPreviewStates() =
        with(binding) {
            stateBookmarked.isChecked = editor.bookmarked
            stateFollowing.isChecked = editor.followed
            stateDownloaded.isChecked = editor.downloaded
            val context = root.context
            val edit = history.current
            requireNotNull(this@CardStyleFragment.previewCard).apply {
                bindActions(editor.bookmarked, editor.followed)
                bindDownload(if (editor.downloaded) WorkDownloadState.Done else null)
                refreshColors(context.workHighlightColor(edit.highlightColor), context.workBookmarkColor(edit.bookmarkColor))
            }
        }

    private fun renderPreview(style: CardStyle) =
        with(binding) {
            renderedStyle = style
            when (element) {
                Element.AVATAR -> renderPercentLabels(style.avatarOpacity, style.avatarRadius)
                Element.BOOKMARK -> renderPercentLabels(style.bookmarkOpacity, style.bookmarkRadius)
                Element.BADGE -> renderPercentLabels(style.badgeOpacity, style.badgeRadius)
                Element.TEXT -> Unit
            }
            requireNotNull(this@CardStyleFragment.previewCard).applyStyle(style)
            syncPosition()
            // The download ring can still be visible when the bookmark button is hidden.
            previewCard.bookmarkSlot.isClickable = style.bookmarkVisible
            previewCard.bookmarkSlot.isFocusable = style.bookmarkVisible
            val preset = CardStylePreset.matching(style)
            customPreset.isVisible = preset == null
            when (preset) {
                CardStylePreset.DEFAULT -> presets.check(R.id.preset_default)
                CardStylePreset.MINIMAL -> presets.check(R.id.preset_minimal)
                CardStylePreset.INFO_BAR -> presets.check(R.id.preset_info)
                null -> presets.clearCheck()
            }
        }

    private fun renderControls(style: CardStyle) =
        with(binding) {
            rendering = true
            textControls.isVisible = element == Element.TEXT
            overlayControls.isVisible = !textControls.isVisible
            when (element) {
                Element.AVATAR -> renderOverlayControls(style.avatarVisible, style.avatarSize, style.avatarOpacity, style.avatarRadius)
                Element.BOOKMARK ->
                    renderOverlayControls(style.bookmarkVisible, style.bookmarkSize, style.bookmarkOpacity, style.bookmarkRadius)
                Element.BADGE -> renderOverlayControls(style.badgeVisible, style.badgeSize, style.badgeOpacity, style.badgeRadius)
                Element.TEXT -> {
                    authorVisible.isChecked = style.authorVisible
                    titleVisible.isChecked = style.titleVisible
                }
            }
            val docked = style.isDocked(element)
            overlayDock.isVisible = element == Element.AVATAR || element == Element.BOOKMARK
            overlayDock.check(if (docked) R.id.dock_text else R.id.dock_image)
            binding.positionControls.isVisible = !docked
            rendering = false
        }

    private fun renderOverlayControls(
        visible: Boolean,
        size: CardSize,
        opacity: Int,
        radius: Float,
    ) = with(binding) {
        overlayVisible.isChecked = visible
        overlayAdjustments.isVisible = visible
        overlaySize.check(
            when (size) {
                CardSize.SMALL -> R.id.size_small
                CardSize.MEDIUM -> R.id.size_medium
                CardSize.LARGE -> R.id.size_large
            },
        )
        renderPercentLabels(opacity, radius)
        overlayOpacity.value = opacity.toFloat()
        overlayRadius.value = (radius * 100).roundToInt().toFloat()
    }

    private fun renderPercentLabels(
        opacity: Int,
        radius: Float,
    ) {
        binding.opacityPercent.text = percent.format(opacity / 100.0)
        binding.radiusPercent.text = percent.format(radius.toDouble())
    }

    private fun CardStyle.isDocked(element: Element): Boolean =
        when (element) {
            Element.AVATAR -> avatarDocked
            Element.BOOKMARK -> bookmarkDocked
            else -> false
        }

    private data class PositionControls(
        val position: CardPosition,
        val x: CardPositionSlider,
        val y: CardPositionSlider,
    )

    private fun syncPosition() {
        val style = renderedStyle
        val selected = element
        if (selected == Element.TEXT || style.isDocked(selected)) return
        val preview = binding.previewCard
        val overlay =
            when (selected) {
                Element.AVATAR -> preview.avatar
                Element.BOOKMARK -> preview.bookmarkSlot
                Element.BADGE -> preview.count
                Element.TEXT -> return
            }
        val image = preview.image
        if (image.width == 0 || overlay.width == 0 || !overlay.isShown) return
        val stored =
            when (selected) {
                Element.AVATAR -> style.avatarPosition
                Element.BOOKMARK -> style.bookmarkPosition
                Element.BADGE -> style.badgePosition
                Element.TEXT -> null
            }
        val drawn =
            stored ?: cardPositionOf(
                overlay.left + overlay.translationX + overlay.width / 2f - image.left,
                overlay.top + overlay.translationY + overlay.height / 2f - image.top,
                image.width,
                image.height,
                overlay.width,
                overlay.height,
            )
        val position = drawn.clampToImage(image.width, image.height, overlay.width, overlay.height)
        val x = CardPositionSlider(image.width, overlay.width)
        val y = CardPositionSlider(image.height, overlay.height)
        val next = PositionControls(position, x, y)
        if (positionState == next &&
            binding.positionX.position.value == x.toPercent(position.x) &&
            binding.positionY.position.value == y.toPercent(position.y)
        ) {
            return
        }
        positionState = next
        syncAxis(binding.positionX, x, position.x)
        syncAxis(binding.positionY, y, position.y)
        anchors.forEachIndexed { index, button -> button.isChecked = position == anchorPositions[index] }
    }

    private fun syncAxis(
        axis: CardStyleAxisBinding,
        range: CardPositionSlider,
        position: Float,
    ) {
        if (axis.position.valueFrom != range.minimum) axis.position.valueFrom = range.minimum
        if (axis.position.valueTo != range.maximum) axis.position.valueTo = range.maximum
        val value = range.toPercent(position).coerceIn(range.minimum, range.maximum)
        if (axis.position.value != value) axis.position.value = value
        axis.percent.text = percent.format(position.toDouble())
        axis.decrement.isEnabled = axis.position.value > range.minimum
        axis.increment.isEnabled = axis.position.value < range.maximum
    }

    private companion object {
        const val SELECTED_ELEMENT = "card_style_tab"
        val anchorPositions = (0..2).flatMap { y -> (0..2).map { x -> CardPosition(x / 2f, y / 2f) } }
    }
}

internal fun ViewIllustCardBinding.createWorkCardPreview(): WorkCard {
    image.setImageResource(R.drawable.ai)
    avatar.setImageResource(R.drawable.ultranity)
    avatar.isClickable = false
    bookmark.isClickable = false
    bookmark.isFocusable = false
    return WorkCard(this).apply {
        bindText(root.context.getString(R.string.card_preview_title), root.context.getString(R.string.card_preview_author))
        bindActions(bookmarked = true, followed = true)
        bindBadge("4")
        bindDownload(WorkDownloadState.Done)
    }
}
