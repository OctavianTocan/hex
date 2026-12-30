package ly.anoma.hex.own

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ly.anoma.hex.R

/** Quick Settings: starts a meeting, and stops the one that records. Both happen in [MeetingActivity], in sight. */
class MeetingTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val live = MeetingLink.live
        qsTile?.run {
            state = if (live != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.meeting)
            subtitle = live?.let { getString(when { it.stopping -> R.string.meeting_writing; it.held -> R.string.meeting_paused; else -> R.string.meeting_recording }) }
            updateTile()
        }
    }
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::open) else open()
    }
    private fun open() {
        val live = MeetingLink.live
        val action = if (live == null) MeetingActivity.RECORD else if (live.stopping) null else MeetingActivity.STOP
        val intent = Intent(this, MeetingActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startActivityAndCollapse(PendingIntent.getActivity(this, 3, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
