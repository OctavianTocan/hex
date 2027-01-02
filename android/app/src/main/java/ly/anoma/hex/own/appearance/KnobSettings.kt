package ly.anoma.hex.own

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** The real shared keyboard picture is immediately above this chooser. */
@Composable internal fun KnobSettings(look:KeyLook,selected:KnobPalette){
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Label(stringResource(R.string.knob_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
        Choice(KnobPalette.entries.map{it.title},selected.ordinal){look.knobPalette=KnobPalette.entries[it]}
        selected.colors?.let{colors->
            val painter=remember{KnobPainter()}
            Canvas(Modifier.fillMaxWidth().height(64.dp)){
                val q=minOf(size.height,(size.width-8.dp.toPx())/3f)
                val left=(size.width-3*q)*.5f
                drawIntoCanvas{canvas->
                    listOf(colors.cap,colors.modifier,colors.accent).forEachIndexed{i,fill->
                        painter.cap(canvas.nativeCanvas,KnobGeometry.frame(KnobBox(left+i*q,0f,left+(i+1)*q,size.height)),fill,colors,false)
                    }
                }
            }
        }
        Label(stringResource(R.string.knob_saved_finish),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
    }
}
