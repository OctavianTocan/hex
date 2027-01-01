package ly.anoma.hex.own

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import ly.anoma.hex.R
import ly.anoma.hex.speech.OfflineScreen
import ly.anoma.hex.useInter

/** A deliberate unmute needs a currently visible Activity on modern Android
 * (while-in-use microphone permission). Never restart projection, grant mic
 * implicitly, or leave this action armed for a different annotation. */
class AnnotateMicActivity:ComponentActivity(),OfflineScreen {
    private var id:String?=null
    private var requesting=false
    private var finished=false
    private val request=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        requesting=false
        if(!granted)fail()else advance()
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        id=intent.getStringExtra(AnnotateService.ID)
        if(savedInstanceState!=null||intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY!=0||!current()){
            finish();return
        }
        setContentView(TextView(this).apply{
            useInter(550);textSize=16f;gravity=Gravity.CENTER;setPadding(24,24,24,24)
            setTextColor(hexColor(R.color.ink));setBackgroundColor(hexColor(R.color.sheet));setText(R.string.annotate_unmute)
        })
    }
    override fun onPostResume(){super.onPostResume();advance()}
    private fun current()=AnnotateLink.live?.let{it.id==id&&!it.writing&&it.micMuted}==true
    private fun advance(){
        if(finished||requesting||isFinishing)return
        window.decorView.post {
            if(finished||requesting||isFinishing||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return@post
            if(!current()){finish();return@post}
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                requesting=true;runCatching{request.launch(Manifest.permission.RECORD_AUDIO)}.onFailure{requesting=false;fail()};return@post
            }
            // Same process, synchronous service promotion while visibly resumed.
            finished=true
            if(AnnotateLink.unmuteFromVisible(id!!))finish()else fail()
        }
    }
    private fun fail(){finished=true;Toast.makeText(this,R.string.annotate_mic_unavailable,Toast.LENGTH_LONG).show();finish()}
    companion object {
        fun intent(context:Context,id:String)=Intent(context,AnnotateMicActivity::class.java)
            .putExtra(AnnotateService.ID,id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
