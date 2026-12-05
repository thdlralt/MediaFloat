// Modified by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import android.content.Context
import sw2.io.mediafloat.model.SquircleState
import sw2.io.mediafloat.model.WidgetAnchor
import sw2.io.mediafloat.model.WidgetPosition
import sw2.io.mediafloat.storage.PreferencesStorage
import sw2.io.mediafloat.storage.SharedPreferencesStorage
import kotlin.math.roundToInt

class OverlayPositionStore(
    private val preferences: PreferencesStorage,
    private val density: Float
) {

    constructor(context: Context) : this(
        preferences = SharedPreferencesStorage(
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        ),
        density = context.resources.displayMetrics.density
    )

    fun load(): WidgetPosition {
        val anchorName = preferences.getString(KEY_ANCHOR, WidgetPosition().anchor.name)
        val anchor = WidgetAnchor.entries.firstOrNull { it.name == anchorName } ?: WidgetPosition().anchor

        return WidgetPosition(
            anchor = anchor,
            xOffsetDp = preferences.getInt(KEY_X_OFFSET_DP, WidgetPosition().xOffsetDp),
            yOffsetDp = preferences.getInt(KEY_Y_OFFSET_DP, WidgetPosition().yOffsetDp)
        )
    }

    fun save(position: WidgetPosition) {
        preferences.edit {
            putString(KEY_ANCHOR, position.anchor.name)
            putInt(KEY_X_OFFSET_DP, position.xOffsetDp)
            putInt(KEY_Y_OFFSET_DP, position.yOffsetDp)
        }
    }

    fun loadSquircleState(): SquircleState {
        val defaults = SquircleState()
        val anchorName = preferences.getString(KEY_SQUIRCLE_ANCHOR, defaults.anchor.name)
        val anchor = WidgetAnchor.entries.firstOrNull { it.name == anchorName } ?: defaults.anchor

        return SquircleState(
            anchor = anchor,
            yOffsetDp = preferences.getInt(KEY_SQUIRCLE_Y_OFFSET_DP, defaults.yOffsetDp),
            isBarOpen = preferences.getBoolean(KEY_SQUIRCLE_BAR_OPEN, defaults.isBarOpen)
        )
    }

    fun saveSquircleState(state: SquircleState) {
        preferences.edit {
            putString(KEY_SQUIRCLE_ANCHOR, state.anchor.name)
            putInt(KEY_SQUIRCLE_Y_OFFSET_DP, state.yOffsetDp)
            putBoolean(KEY_SQUIRCLE_BAR_OPEN, state.isBarOpen)
        }
    }

    fun dpToPx(dp: Int): Int = (dp * density).roundToInt()

    fun pxToDp(px: Int): Int = (px / density).roundToInt()

    fun density(): Float = density

    private companion object {
        const val PREFERENCES_NAME = "overlay_position"
        const val KEY_ANCHOR = "anchor"
        const val KEY_X_OFFSET_DP = "x_offset_dp"
        const val KEY_Y_OFFSET_DP = "y_offset_dp"
        const val KEY_SQUIRCLE_ANCHOR = "squircle_anchor"
        const val KEY_SQUIRCLE_Y_OFFSET_DP = "squircle_y_offset_dp"
        const val KEY_SQUIRCLE_BAR_OPEN = "squircle_bar_open"
    }
}
