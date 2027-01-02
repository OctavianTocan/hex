package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle

@Composable internal fun AnnotationShareSettings(){
    val context=LocalContext.current
    var automatic by remember{mutableStateOf(AnnotateShare.auto(context))}
    var expiry by remember{mutableIntStateOf(AnnotateShare.expiry(context))}
    var expanded by remember{mutableStateOf(false)}
    Card{
        if(!AnnotateShare.available){
            Entry(stringResource(R.string.annotate_temporary_link),stringResource(R.string.annotate_link_unavailable),value="")
        }else{
            Toggle(stringResource(R.string.annotate_auto_upload),stringResource(R.string.annotate_auto_upload_note),automatic,default=true){
                automatic=it;AnnotateShare.setAuto(context,it)
            }
            Rule()
            val options=listOf(3600 to R.string.annotate_expiry_hour,21600 to R.string.annotate_expiry_six_hours,
                86400 to R.string.annotate_expiry_day,259200 to R.string.annotate_expiry_three_days,604800 to R.string.annotate_expiry_week)
            val chosen=options.firstOrNull{it.first==expiry}?.second?:R.string.annotate_expiry_day
            Entry(stringResource(R.string.annotate_link_expiry),stringResource(R.string.annotate_link_expiry_note),
                value=stringResource(chosen),action={expanded=!expanded},dropdown=true,expanded=expanded)
            if(expanded)options.forEach{(seconds,title)->
                Rule()
                ChoiceRow(stringResource(title),selected=expiry==seconds,factory=seconds==86400){
                    expiry=seconds;AnnotateShare.setExpiry(context,seconds);expanded=false
                }
            }
        }
    }
}
