package ly.anoma.hex.own

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ly.anoma.hex.R

/** Quick Settings: starts an annotation from any app, also where no keyboard is open, and stops it. Uses the direct recorder launch when native consent is required. */
class AnnotateTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val live = AnnotateLink.live
        qsTile?.run {
            state = if (live != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.annotate)
            subtitle = live?.let { getString(if (it.writing) R.string.annotate_writing else R.string.annotate_recording) }
            icon=Icon.createWithResource(this@AnnotateTile,R.drawable.ic_tile_annotate)
            updateTile()
        }
    }
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::open) else open()
    }
    private fun open() {
        val live=AnnotateLink.live
        if(live!=null){if(!live.writing)runCatching{startService(Intent(this,AnnotateService::class.java).setAction(AnnotateService.STOP))};return}
        val intent=RecorderLauncher.intent(this,RecorderLauncher.Kind.Annotate)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startActivityAndCollapse(PendingIntent.getActivity(this, 4, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
