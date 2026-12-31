package ly.anoma.hex.own

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ly.anoma.hex.R

/** Quick Settings: starts an annotation from any app, also where no keyboard is open, and stops it. Both happen in [AnnotateActivity]. */
class AnnotateTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val live = AnnotateLink.live
        qsTile?.run {
            state = if (live != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.annotate)
            subtitle = live?.let { getString(if (it.writing) R.string.annotate_writing else R.string.annotate_recording) }
            updateTile()
        }
    }
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::open) else open()
    }
    private fun open() {
        val live = AnnotateLink.live
        val intent = Intent(this, AnnotateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setAction(if (live == null) AnnotateActivity.START else if (live.writing) null else AnnotateActivity.STOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startActivityAndCollapse(PendingIntent.getActivity(this, 4, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
