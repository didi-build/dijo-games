package build.didi.dijo.tv.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CheckButtonTest {
    private val upToDate = UpdateStatus.UpToDate(null)

    @Test fun `labels follow the press`() {
        assertEquals("Check for updates", checkButtonLabel(upToDate, CheckPhase.IDLE))
        assertEquals("Checking…", checkButtonLabel(upToDate, CheckPhase.CHECKING))
        assertEquals("Up to date", checkButtonLabel(upToDate, CheckPhase.UP_TO_DATE))
        assertEquals("Couldn't check, try again", checkButtonLabel(upToDate, CheckPhase.FAILED))
    }

    @Test fun `a download shows its progress, and a ready update hides the button`() {
        assertEquals("Downloading 40%", checkButtonLabel(UpdateStatus.Downloading("v8", 0.4f), CheckPhase.UP_TO_DATE))
        assertEquals("Downloading 0%", checkButtonLabel(UpdateStatus.Downloading("v8", 0f), CheckPhase.IDLE))
        assertNull(checkButtonLabel(UpdateStatus.ReadyToInstall("v8"), CheckPhase.CHECKING))
    }
}
