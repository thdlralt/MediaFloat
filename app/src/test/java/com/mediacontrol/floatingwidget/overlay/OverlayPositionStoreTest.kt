// Modified by thdlralt for MediaFloat squircle toggle button support.
package sw2.io.mediafloat.overlay

import sw2.io.mediafloat.model.SquircleState
import sw2.io.mediafloat.model.WidgetAnchor
import sw2.io.mediafloat.model.WidgetPosition
import sw2.io.mediafloat.storage.TestPreferencesStorage
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPositionStoreTest {

    @Test
    fun load_returnsSavedPosition() {
        val store = OverlayPositionStore(TestPreferencesStorage(), density = 2f)
        val expected = WidgetPosition(
            anchor = WidgetAnchor.Start,
            xOffsetDp = 12,
            yOffsetDp = 48
        )

        store.save(expected)

        assertEquals(expected, store.load())
    }

    @Test
    fun densityConversions_roundTripDpAndPx() {
        val store = OverlayPositionStore(TestPreferencesStorage(), density = 2f)

        assertEquals(24, store.dpToPx(12))
        assertEquals(12, store.pxToDp(24))
    }

    @Test
    fun loadSquircleState_returnsSavedState() {
        val store = OverlayPositionStore(TestPreferencesStorage(), density = 2f)
        val expected = SquircleState(
            anchor = WidgetAnchor.Start,
            yOffsetDp = 312,
            isBarOpen = true
        )

        store.saveSquircleState(expected)

        assertEquals(expected, store.loadSquircleState())
    }
}
