package ly.anoma.hex.own

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle

@Composable internal fun AnnotationShareSettings(){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var automatic by remember{mutableStateOf(AnnotateShare.auto(context))}
    var enrolled by remember{mutableStateOf<Boolean?>(null)}
    var invite by remember{mutableStateOf("")}
    var enrolling by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var showInvite by remember{mutableStateOf(false)}
    LaunchedEffect(context){enrolled=withContext(Dispatchers.IO){AnnotationCredential.enrolled(context)}}
    Card{
        if(!AnnotateShare.available){
            Entry(stringResource(R.string.annotate_temporary_link),stringResource(R.string.annotate_link_unavailable),value="")
        }else{
            Entry(stringResource(R.string.annotate_upload_credential),stringResource(when{
                enrolled==null->R.string.annotate_enrollment_checking
                enrolled==true->R.string.annotate_enrollment_ready
                else->R.string.annotate_enrollment_needed
            }),value="",noteLines=Int.MAX_VALUE)
            if(enrolled==false||showInvite){
                OutlinedTextField(value=invite,onValueChange={invite=it.trim();failed=false},
                    label={Label(stringResource(R.string.annotate_invitation))},singleLine=true,
                    visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false),enabled=!enrolling,
                    modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp))
                if(enrolling)Entry(stringResource(R.string.annotate_enrolling),value="")
                else if(invite.matches(Regex("[A-Za-z0-9_-]{43}")))Action(stringResource(R.string.annotate_enroll)){
                    scope.launch{
                        enrolling=true
                        val code=invite
                        val ok=withContext(Dispatchers.IO){runCatching{AnnotationCredential.enroll(context,code)}.getOrDefault(false)}
                        enrolled=withContext(Dispatchers.IO){AnnotationCredential.enrolled(context)}
                        enrolling=false;failed=!ok
                        if(ok){invite="";showInvite=false}
                    }
                }
                if(failed)Entry(stringResource(R.string.annotate_enrollment_failed),value="",noteLines=Int.MAX_VALUE)
            }else if(enrolled==true)Action(stringResource(R.string.annotate_enrollment_again)){showInvite=true}
            Rule()
            Toggle(stringResource(R.string.annotate_auto_upload),stringResource(R.string.annotate_auto_upload_note),automatic,default=true){
                automatic=it;AnnotateShare.setAuto(context,it)
            }
            Rule()
            Entry(stringResource(R.string.annotate_link_expiry),stringResource(R.string.annotate_link_expiry_note),
                value=stringResource(R.string.annotate_expiry_day))
        }
    }
}
