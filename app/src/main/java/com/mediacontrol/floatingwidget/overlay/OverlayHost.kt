// Modified by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import sw2.io.mediafloat.model.MediaSessionState
import sw2.io.mediafloat.model.SquircleState
import sw2.io.mediafloat.model.WidgetConfig
import sw2.io.mediafloat.model.WidgetLayout
import sw2.io.mediafloat.model.WidgetPosition

data class OverlayViewState(
    val config: WidgetConfig,
    val position: WidgetPosition,
    val mediaState: MediaSessionState,
    val squircleState: SquircleState = SquircleState()
) {
    val layout: WidgetLayout
        get() = config.layout
}

interface OverlayHost {
    fun attach(viewState: OverlayViewState)

    fun update(viewState: OverlayViewState)

    fun detach()

    fun setOnStopWidget(onStop: () -> Unit)
}
