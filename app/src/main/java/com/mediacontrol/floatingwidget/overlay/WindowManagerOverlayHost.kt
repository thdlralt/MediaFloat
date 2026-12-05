// Modified by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import sw2.io.mediafloat.R
import sw2.io.mediafloat.debug.DebugLogWriter
import sw2.io.mediafloat.debug.NoOpDebugLogWriter
import sw2.io.mediafloat.model.MediaCommand
import sw2.io.mediafloat.model.MediaArtwork
import sw2.io.mediafloat.model.MediaSessionState
import sw2.io.mediafloat.model.PlaybackStatus
import sw2.io.mediafloat.model.SquircleState
import sw2.io.mediafloat.model.WidgetAnchor
import sw2.io.mediafloat.model.WidgetButton
import sw2.io.mediafloat.model.WidgetWidthStyle
import sw2.io.mediafloat.model.DragHandlePlacement
import sw2.io.mediafloat.model.WidgetOverlayAppearance
import sw2.io.mediafloat.model.WidgetPosition
import sw2.io.mediafloat.model.overlayAppearance
import sw2.io.mediafloat.model.supports
import kotlin.math.abs

class WindowManagerOverlayHost(
    context: Context,
    private val positionStore: OverlayPositionStore,
    private val onMediaCommand: (MediaCommand) -> Unit,
    private val onPositionChanged: (WidgetPosition) -> Unit,
    private val onSquircleStateChanged: (SquircleState) -> Unit = {},
    private val debugLogWriter: DebugLogWriter = NoOpDebugLogWriter
) : OverlayHost {

    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private val bitmapLoader = OverlayBitmapLoader(appContext.contentResolver)
    private val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
    private val tripleTapDetector = TripleTapDetector()
    private val previousButton by lazy { createCommandButton(MediaCommand.Previous) }
    private val playPauseButton by lazy { createCommandButton(MediaCommand.TogglePlayPause) }
    private val nextButton by lazy { createCommandButton(MediaCommand.Next) }
    private val dragHandle by lazy { createDragHandle() }
    private val thumbnailView by lazy { createThumbnailView() }
    private val titleStrip by lazy { createTitleStrip() }
    private val mediaRow by lazy { createMediaRow() }
    private val controlsRow by lazy { createControlsRow() }
    private val rootView by lazy { createRootView() }
    private val squircleButtonView by lazy { createSquircleButton() }
    private val layoutParams by lazy { createOverlayLayoutParams() }
    private val squircleLayoutParams by lazy { createOverlayLayoutParams() }
    private var attached = false
    private var attachedSquircle = false
    private var currentViewState: OverlayViewState? = null
    private var isDragging = false
    private var isDraggingSquircle = false
    private var appliedDragHandlePlacement: DragHandlePlacement = DragHandlePlacement.Right
    private var appliedThumbnailSignature: String? = null
    private var onStopWidget: (() -> Unit)? = null

    override fun setOnStopWidget(onStop: () -> Unit) {
        onStopWidget = onStop
    }

    override fun attach(viewState: OverlayViewState) {
        currentViewState = viewState
        if (!canDrawOverlays()) {
            debugLogWriter.warn(TAG, "Overlay attach blocked because SYSTEM_ALERT_WINDOW is missing")
            detach()
            return
        }
        update(viewState)
    }

    override fun update(viewState: OverlayViewState) {
        currentViewState = viewState
        if (!canDrawOverlays()) {
            debugLogWriter.warn(TAG, "Overlay update blocked because SYSTEM_ALERT_WINDOW is missing")
            detach()
            return
        }

        val appearance = viewState.config.overlayAppearance()
        val squircleEnabled = viewState.config.squircleButtonEnabled
        val shouldShowBar = !squircleEnabled || viewState.squircleState.isBarOpen

        if (squircleEnabled) {
            syncSquircleWindow(viewState, appearance)
        } else {
            detachSquircle()
        }

        if (shouldShowBar) {
            syncBarWindow(viewState, appearance, squircleEnabled)
        } else {
            detachBar()
        }
    }

    override fun detach() {
        detachBar()
        detachSquircle()
    }

    private fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(appContext)

    private fun createOverlayLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
    }

    private fun syncSquircleWindow(
        viewState: OverlayViewState,
        appearance: WidgetOverlayAppearance
    ) {
        val squircleSizePx = dp(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP)
        squircleButtonView.applyAppearance(
            colors = appearance.colors,
            opacity = viewState.config.opacity,
            barOpen = viewState.squircleState.isBarOpen
        )
        squircleButtonView.contentDescription = appContext.getString(R.string.squircle_button_accessibility)
        squircleLayoutParams.width = squircleSizePx
        squircleLayoutParams.height = squircleSizePx
        if (!isDraggingSquircle) {
            val snapped = SquircleOverlayLayoutCalculator.squirclePositionPx(
                anchor = viewState.squircleState.anchor,
                yOffsetPx = dp(viewState.squircleState.yOffsetDp),
                squircleSizePx = squircleSizePx,
                screenWidthPx = screenWidthPx(),
                screenHeightPx = screenHeightPx()
            )
            squircleLayoutParams.x = snapped.x
            squircleLayoutParams.y = snapped.y
        }
        if (!attachedSquircle) {
            windowManager.addView(squircleButtonView, squircleLayoutParams)
            attachedSquircle = true
            Log.d(TAG, "Attached squircle at x=${squircleLayoutParams.x}, y=${squircleLayoutParams.y}")
            debugLogWriter.info(TAG, "Attached squircle window", "x=${squircleLayoutParams.x} y=${squircleLayoutParams.y}")
        } else {
            windowManager.updateViewLayout(squircleButtonView, squircleLayoutParams)
        }
    }

    private fun syncBarWindow(
        viewState: OverlayViewState,
        appearance: WidgetOverlayAppearance,
        squircleEnabled: Boolean
    ) {
        previousButton.visibility = buttonVisibility(WidgetButton.Previous, viewState)
        playPauseButton.visibility = buttonVisibility(WidgetButton.PlayPause, viewState)
        nextButton.visibility = buttonVisibility(WidgetButton.Next, viewState)

        val spec = OverlayPresentationSpecFactory.create(
            appearance = appearance,
            mediaState = viewState.mediaState,
            thumbnailEnabled = viewState.config.allowLowQualityThumbnailFallback,
            dragHandlePlacement = viewState.layout.dragHandlePlacement
        )
        updateOverlayAppearance(viewState, spec)
        bindButton(previousButton, MediaCommand.Previous, viewState.mediaState, appearance, viewState.config.widthStyle)
        bindButton(playPauseButton, MediaCommand.TogglePlayPause, viewState.mediaState, appearance, viewState.config.widthStyle)
        bindButton(nextButton, MediaCommand.Next, viewState.mediaState, appearance, viewState.config.widthStyle)

        val playPauseIcon = if ((viewState.mediaState as? MediaSessionState.Active)?.playbackStatus == PlaybackStatus.Playing) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        playPauseButton.setImageResource(playPauseIcon)
        bindTitleStrip(spec)
        bindThumbnail(viewState, appearance, spec)
        rootView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val barWidthPx = dp(spec.metrics.totalWidthDp)
        val barHeightPx = dp(spec.metrics.totalHeightDp)
        layoutParams.width = barWidthPx
        layoutParams.height = barHeightPx

        if (!isDragging) {
            if (squircleEnabled) {
                val placement = SquircleOverlayLayoutCalculator.computeBarPlacement(
                    squircleX = squircleLayoutParams.x,
                    squircleY = squircleLayoutParams.y,
                    squircleSizePx = dp(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP),
                    barWidthPx = barWidthPx,
                    barHeightPx = barHeightPx,
                    gapPx = dp(SquircleOverlayLayoutCalculator.BAR_GAP_DP),
                    screenWidthPx = screenWidthPx(),
                    screenHeightPx = screenHeightPx()
                )
                layoutParams.x = placement.x
                layoutParams.y = placement.y
            } else {
                applyPosition(viewState.position, spec.metrics.totalWidthDp)
            }
        }

        if (!attached) {
            windowManager.addView(rootView, layoutParams)
            attached = true
            Log.d(TAG, "Attached overlay at x=${layoutParams.x}, y=${layoutParams.y}")
            debugLogWriter.info(TAG, "Attached overlay window", "x=${layoutParams.x} y=${layoutParams.y}")
        } else {
            windowManager.updateViewLayout(rootView, layoutParams)
        }
    }

    private fun detachBar() {
        if (!attached) {
            return
        }
        windowManager.removeView(rootView)
        attached = false
        Log.d(TAG, "Detached overlay")
        debugLogWriter.info(TAG, "Detached overlay window")
    }

    private fun detachSquircle() {
        if (!attachedSquircle) {
            return
        }
        windowManager.removeView(squircleButtonView)
        attachedSquircle = false
        Log.d(TAG, "Detached squircle")
        debugLogWriter.info(TAG, "Detached squircle window")
    }

    private fun createSquircleButton(): SquircleButtonView {
        return SquircleButtonView(appContext, ::dp).apply {
            setOnTouchListener(SquircleTouchListener())
        }
    }

    private fun createRootView(): LinearLayout {
        return LinearLayout(appContext).also { container ->
            container.orientation = LinearLayout.HORIZONTAL
            container.gravity = Gravity.CENTER_VERTICAL
            container.addView(thumbnailView)
            container.addView(mediaRow)
        }
    }

    private fun createMediaRow(): LinearLayout {
        return LinearLayout(appContext).also { container ->
            container.orientation = LinearLayout.VERTICAL
            container.gravity = Gravity.CENTER_HORIZONTAL
            container.addView(titleStrip)
            container.addView(controlsRow)
        }
    }

    private fun createControlsRow(): LinearLayout {
        return LinearLayout(appContext).also { container ->
            container.orientation = LinearLayout.HORIZONTAL
            container.gravity = Gravity.CENTER
            syncChildOrder(container, DragHandlePlacement.Right)
        }
    }

    private fun createTitleStrip(): TextView {
        return TextView(appContext).apply {
            gravity = Gravity.CENTER_VERTICAL
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            setHorizontallyScrolling(true)
            isHorizontalFadingEdgeEnabled = true
        }
    }

    private fun createThumbnailView(): ImageView {
        return ImageView(appContext).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            contentDescription = null
        }
    }

    private fun createCommandButton(command: MediaCommand): ImageButton {
        val iconRes = when (command) {
            MediaCommand.Previous -> android.R.drawable.ic_media_previous
            MediaCommand.TogglePlayPause -> android.R.drawable.ic_media_play
            MediaCommand.Next -> android.R.drawable.ic_media_next
        }
        val labelRes = when (command) {
            MediaCommand.Previous -> R.string.overlay_button_previous
            MediaCommand.TogglePlayPause -> R.string.overlay_button_play_pause
            MediaCommand.Next -> R.string.overlay_button_next
        }

        return ImageButton(appContext).apply {
            setImageResource(iconRes)
            contentDescription = appContext.getString(labelRes)
            scaleType = ImageView.ScaleType.CENTER
            setOnClickListener { onMediaCommand(command) }
        }
    }

    private fun createDragHandle(): TextView {
        return TextView(appContext).apply {
            text = "|||"
            contentDescription = appContext.getString(R.string.overlay_drag_handle)
            gravity = Gravity.CENTER
            isClickable = true
            setOnTouchListener(DragTouchListener())
        }
    }

    private fun buttonVisibility(button: WidgetButton, viewState: OverlayViewState): Int {
        return if (button in viewState.layout.visibleButtons) View.VISIBLE else View.GONE
    }

    private fun bindButton(
        button: ImageButton,
        command: MediaCommand,
        mediaState: MediaSessionState,
        appearance: WidgetOverlayAppearance,
        widthStyle: WidgetWidthStyle
    ) {
        val enabled = mediaState.supports(command)
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else 0.4f
        button.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = if (widthStyle == WidgetWidthStyle.Wide) {
                dp(appearance.sizing.buttonHeightDp).toFloat() * 0.34f
            } else {
                dp(appearance.sizing.buttonHeightDp / 2).toFloat()
            }
            setColor(if (enabled) appearance.colors.buttonEnabledColor else appearance.colors.buttonDisabledColor)
        }
        button.setColorFilter(if (enabled) appearance.colors.iconEnabledColor else appearance.colors.iconDisabledColor)
    }

    private fun updateOverlayAppearance(viewState: OverlayViewState, spec: OverlayPresentationSpec) {
        val appearance = viewState.config.overlayAppearance()
        val sizing = appearance.sizing
        val colors = appearance.colors

        rootView.alpha = viewState.config.opacity
        rootView.gravity = spec.rootGravity
        mediaRow.orientation = spec.mediaRowOrientation
        mediaRow.gravity = spec.mediaRowGravity
        if (!isDragging && (appliedDragHandlePlacement != viewState.layout.dragHandlePlacement || controlsRow.childCount == 0)) {
            syncChildOrder(controlsRow, viewState.layout.dragHandlePlacement)
        }

        controlsRow.setPadding(
            dp(sizing.containerStartPaddingDp),
            dp(sizing.containerVerticalPaddingDp),
            dp(sizing.containerEndPaddingDp),
            dp(sizing.containerVerticalPaddingDp)
        )
        controlsRow.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(sizing.containerCornerRadiusDp).toFloat()
            setColor(colors.surfaceColor)
            setStroke(dp(1), colors.surfaceStrokeColor)
        }
        controlsRow.layoutParams = LinearLayout.LayoutParams(
            dp(spec.controlsRowWidthDp),
            dp(spec.controlsRowHeightDp)
        )

        thumbnailView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(sizing.thumbnailCornerRadiusDp).toFloat()
            setColor(colors.titleBackgroundColor)
            setStroke(dp(1), colors.surfaceStrokeColor)
        }

        titleStrip.textSize = sizing.titleTextSizeSp
        titleStrip.setTextColor(colors.titleTextColor)
        titleStrip.setPadding(
            dp(sizing.titleStripHorizontalPaddingDp),
            0,
            dp(sizing.titleStripHorizontalPaddingDp),
            0
        )
        titleStrip.minHeight = dp(sizing.titleStripMinHeightDp)
        titleStrip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(sizing.titleStripCornerRadiusDp).toFloat()
            setColor(colors.titleBackgroundColor)
            setStroke(dp(1), colors.surfaceStrokeColor)
        }
        titleStrip.layoutParams = LinearLayout.LayoutParams(
            dp(spec.titleWidthDp),
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginEnd = dp(spec.titleMarginEndDp)
            bottomMargin = dp(spec.titleBottomMarginDp)
        }

        updateButtonLayout(previousButton, sizing)
        updateButtonLayout(playPauseButton, sizing)
        updateButtonLayout(nextButton, sizing)

        dragHandle.textSize = sizing.handleTextSizeSp
        dragHandle.setTextColor(colors.handleTextColor)
        dragHandle.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(sizing.handleCornerRadiusDp).toFloat()
            setColor(colors.handleColor)
        }
        dragHandle.layoutParams = LinearLayout.LayoutParams(
            dp(sizing.handleWidthDp),
            dp(sizing.handleHeightDp)
        ).apply {
            marginEnd = dp(spec.dragHandleMarginEndDp)
        }
    }

    private fun syncChildOrder(container: LinearLayout, placement: DragHandlePlacement) {
        container.removeAllViews()
        if (placement == DragHandlePlacement.Left) {
            container.addView(dragHandle)
        }
        container.addView(previousButton)
        container.addView(playPauseButton)
        container.addView(nextButton)
        if (placement == DragHandlePlacement.Right) {
            container.addView(dragHandle)
        }
        appliedDragHandlePlacement = placement
    }

    private fun bindTitleStrip(spec: OverlayPresentationSpec) {
        titleStrip.visibility = if (spec.titleVisible) View.VISIBLE else View.GONE
        titleStrip.text = spec.titleText
        titleStrip.isSelected = spec.titleText.isNotEmpty()
    }

    private fun bindThumbnail(viewState: OverlayViewState, appearance: WidgetOverlayAppearance, spec: OverlayPresentationSpec) {
        val presentation = resolveOverlayThumbnailPresentation(
            mediaState = viewState.mediaState,
            sizing = appearance.sizing,
            allowLowQualityFallback = viewState.config.allowLowQualityThumbnailFallback
        )

        if (presentation == null) {
            if (viewState.config.allowLowQualityThumbnailFallback) {
                thumbnailView.visibility = View.VISIBLE
                thumbnailView.layoutParams = LinearLayout.LayoutParams(
                    dp(spec.thumbnailWidthDp),
                    dp(spec.thumbnailHeightDp)
                ).apply {
                    marginEnd = dp(spec.thumbnailMarginEndDp)
                }
                thumbnailView.setImageDrawable(null)
                appliedThumbnailSignature = "fallback"
            } else {
                thumbnailView.visibility = View.GONE
                thumbnailView.setImageDrawable(null)
                appliedThumbnailSignature = null
            }
            return
        }

        thumbnailView.visibility = View.VISIBLE
        thumbnailView.layoutParams = LinearLayout.LayoutParams(
            dp(spec.thumbnailWidthDp),
            dp(spec.thumbnailHeightDp)
        ).apply {
            marginEnd = dp(spec.thumbnailMarginEndDp)
        }

        val thumbnailSignature = presentation.signature()
        if (appliedThumbnailSignature == thumbnailSignature) {
            return
        }

        val thumbnailBitmap = bitmapLoader.load(
            artwork = presentation.artwork,
            targetSizePx = dp(presentation.sizeDp)
        )

        if (thumbnailBitmap == null) {
            thumbnailView.visibility = View.VISIBLE
            thumbnailView.setImageDrawable(null)
            appliedThumbnailSignature = "fallback"
            return
        }

        thumbnailView.setImageBitmap(thumbnailBitmap)
        appliedThumbnailSignature = thumbnailSignature
    }

    private fun OverlayThumbnailPresentation.signature(): String {
        val artworkKey = when (val resolvedArtwork = artwork) {
            is MediaArtwork.UriSource -> resolvedArtwork.uri
            is MediaArtwork.BitmapSource -> System.identityHashCode(resolvedArtwork.bitmap).toString()
        }

        return "${artwork.source.name}|$artworkKey|${artwork.widthPx}x${artwork.heightPx}|$sizeDp"
    }

    private fun updateButtonLayout(button: ImageButton, sizing: sw2.io.mediafloat.model.WidgetOverlaySizing) {
        button.layoutParams = LinearLayout.LayoutParams(
            dp(sizing.buttonWidthDp),
            dp(sizing.buttonHeightDp)
        ).apply {
            marginEnd = dp(sizing.itemSpacingDp)
        }
        val buttonPadding = dp(sizing.buttonIconPaddingDp)
        button.setPadding(buttonPadding, buttonPadding, buttonPadding, buttonPadding)
    }

    private fun applyPosition(position: WidgetPosition, overlayWidth: Int) {
        val screenWidth = appContext.resources.displayMetrics.widthPixels
        layoutParams.x = when (position.anchor) {
            WidgetAnchor.Start -> positionStore.dpToPx(position.xOffsetDp)
            WidgetAnchor.End -> (screenWidth - overlayWidth - positionStore.dpToPx(position.xOffsetDp)).coerceAtLeast(0)
        }
        layoutParams.y = positionStore.dpToPx(position.yOffsetDp).coerceAtLeast(0)
    }

    private fun persistCurrentPosition() {
        val state = currentViewState
        if (state?.config?.squircleButtonEnabled == true) {
            val squircleSizePx = dp(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP)
            val overlayWidth = rootView.width.takeIf { it > 0 } ?: rootView.measuredWidth
            val anchor = SquircleOverlayLayoutCalculator.snapAnchor(
                squircleX = layoutParams.x,
                squircleSizePx = overlayWidth,
                screenWidthPx = screenWidthPx()
            )
            val snapped = SquircleOverlayLayoutCalculator.squirclePositionPx(
                anchor = anchor,
                yOffsetPx = layoutParams.y,
                squircleSizePx = squircleSizePx,
                screenWidthPx = screenWidthPx(),
                screenHeightPx = screenHeightPx()
            )
            squircleLayoutParams.x = snapped.x
            squircleLayoutParams.y = snapped.y
            if (attachedSquircle) {
                windowManager.updateViewLayout(squircleButtonView, squircleLayoutParams)
            }
            updateBarLayoutBesideSquircle()
            persistSquircleState(
                state.squircleState.copy(
                    anchor = anchor,
                    yOffsetDp = positionStore.pxToDp(snapped.y)
                )
            )
            return
        }

        val overlayWidth = rootView.width.takeIf { it > 0 } ?: rootView.measuredWidth
        val screenWidth = screenWidthPx()
        val anchor = if (layoutParams.x + overlayWidth / 2 <= screenWidth / 2) {
            WidgetAnchor.Start
        } else {
            WidgetAnchor.End
        }
        val xOffsetPx = when (anchor) {
            WidgetAnchor.Start -> layoutParams.x.coerceAtLeast(0)
            WidgetAnchor.End -> (screenWidth - overlayWidth - layoutParams.x).coerceAtLeast(0)
        }
        val position = WidgetPosition(
            anchor = anchor,
            xOffsetDp = positionStore.pxToDp(xOffsetPx),
            yOffsetDp = positionStore.pxToDp(layoutParams.y.coerceAtLeast(0))
        )

        positionStore.save(position)
        onPositionChanged(position)
        Log.d(TAG, "Saved overlay position $position")
        debugLogWriter.debug(
            TAG,
            "Persisted overlay position after drag",
            "anchor=${position.anchor.name} xOffsetDp=${position.xOffsetDp} yOffsetDp=${position.yOffsetDp}"
        )
    }

    private fun updateBarLayoutBesideSquircle() {
        if (!attached) {
            return
        }
        val barWidthPx = layoutParams.width.takeIf { it > 0 } ?: rootView.measuredWidth
        val barHeightPx = layoutParams.height.takeIf { it > 0 } ?: rootView.measuredHeight
        val placement = SquircleOverlayLayoutCalculator.computeBarPlacement(
            squircleX = squircleLayoutParams.x,
            squircleY = squircleLayoutParams.y,
            squircleSizePx = dp(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP),
            barWidthPx = barWidthPx,
            barHeightPx = barHeightPx,
            gapPx = dp(SquircleOverlayLayoutCalculator.BAR_GAP_DP),
            screenWidthPx = screenWidthPx(),
            screenHeightPx = screenHeightPx()
        )
        layoutParams.x = placement.x
        layoutParams.y = placement.y
        windowManager.updateViewLayout(rootView, layoutParams)
    }

    private fun persistSquircleState(nextState: SquircleState) {
        currentViewState = currentViewState?.copy(squircleState = nextState)
        positionStore.saveSquircleState(nextState)
        onSquircleStateChanged(nextState)
        debugLogWriter.debug(
            TAG,
            "Persisted squircle state",
            "anchor=${nextState.anchor.name} yOffsetDp=${nextState.yOffsetDp} isBarOpen=${nextState.isBarOpen}"
        )
    }

    private fun screenWidthPx(): Int = appContext.resources.displayMetrics.widthPixels

    private fun screenHeightPx(): Int = appContext.resources.displayMetrics.heightPixels

    private fun dp(value: Int): Int = positionStore.dpToPx(value)

    private inner class SquircleTouchListener : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var hasMovedPastTapSlop = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val squircleSizePx = dp(SquircleOverlayLayoutCalculator.SQUIRCLE_SIZE_DP)
            val maxX = (screenWidthPx() - squircleSizePx).coerceAtLeast(0)
            val maxY = (screenHeightPx() - squircleSizePx).coerceAtLeast(0)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDraggingSquircle = true
                    hasMovedPastTapSlop = false
                    initialX = squircleLayoutParams.x
                    initialY = squircleLayoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY
                    if (!hasMovedPastTapSlop && (abs(deltaX) > touchSlop || abs(deltaY) > touchSlop)) {
                        hasMovedPastTapSlop = true
                    }
                    if (hasMovedPastTapSlop) {
                        squircleLayoutParams.x = (initialX + deltaX.toInt()).coerceIn(0, maxX)
                        squircleLayoutParams.y = (initialY + deltaY.toInt()).coerceIn(0, maxY)
                        if (attachedSquircle) {
                            windowManager.updateViewLayout(squircleButtonView, squircleLayoutParams)
                        }
                        updateBarLayoutBesideSquircle()
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    try {
                        if (hasMovedPastTapSlop) {
                            val anchor = SquircleOverlayLayoutCalculator.snapAnchor(
                                squircleX = squircleLayoutParams.x,
                                squircleSizePx = squircleSizePx,
                                screenWidthPx = screenWidthPx()
                            )
                            val snapped = SquircleOverlayLayoutCalculator.squirclePositionPx(
                                anchor = anchor,
                                yOffsetPx = squircleLayoutParams.y,
                                squircleSizePx = squircleSizePx,
                                screenWidthPx = screenWidthPx(),
                                screenHeightPx = screenHeightPx()
                            )
                            squircleLayoutParams.x = snapped.x
                            squircleLayoutParams.y = snapped.y
                            if (attachedSquircle) {
                                windowManager.updateViewLayout(squircleButtonView, squircleLayoutParams)
                            }
                            updateBarLayoutBesideSquircle()
                            val current = currentViewState?.squircleState ?: SquircleState()
                            persistSquircleState(
                                current.copy(
                                    anchor = anchor,
                                    yOffsetDp = positionStore.pxToDp(snapped.y)
                                )
                            )
                        } else {
                            view.performClick()
                            val current = currentViewState?.squircleState ?: SquircleState()
                            val nextState = current.copy(isBarOpen = !current.isBarOpen)
                            persistSquircleState(nextState)
                            currentViewState?.let { update(it) }
                        }
                    } finally {
                        isDraggingSquircle = false
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    isDraggingSquircle = false
                    currentViewState?.let { update(it) }
                    return true
                }
            }
            return false
        }
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var hasMovedPastTapSlop = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = true
                    hasMovedPastTapSlop = false
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    debugLogWriter.debug(TAG, "Overlay drag started", "x=${layoutParams.x} y=${layoutParams.y}")
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY
                    if (!hasMovedPastTapSlop && (abs(deltaX) > touchSlop || abs(deltaY) > touchSlop)) {
                        hasMovedPastTapSlop = true
                    }
                    if (hasMovedPastTapSlop) {
                        layoutParams.x = (initialX + deltaX.toInt()).coerceAtLeast(0)
                        layoutParams.y = (initialY + deltaY.toInt()).coerceAtLeast(0)
                        if (attached) {
                            windowManager.updateViewLayout(rootView, layoutParams)
                        }
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    try {
                        if (hasMovedPastTapSlop) {
                            tripleTapDetector.reset()
                            persistCurrentPosition()
                        } else {
                            view.performClick()
                            if (tripleTapDetector.recordTap()) {
                                debugLogWriter.info(TAG, "Overlay drag handle triple-tapped")
                                onStopWidget?.invoke()
                            }
                        }
                    } finally {
                        isDragging = false
                        debugLogWriter.debug(TAG, "Overlay drag finished", "x=${layoutParams.x} y=${layoutParams.y}")
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    tripleTapDetector.reset()
                    isDragging = false
                    debugLogWriter.debug(TAG, "Overlay drag cancelled", "x=${layoutParams.x} y=${layoutParams.y}")
                    return true
                }
            }
            return false
        }
    }

    private companion object {
        const val TAG = "OverlayHost"
    }
}
