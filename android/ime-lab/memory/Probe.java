package local.h4x.memory;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.*;
import android.speech.*;
import android.util.Log;
import java.io.*;
import java.util.ArrayList;

/** Dedicated laboratory host. Feeds only the bundled synthetic PCM; never opens a microphone or presents a permission prompt. */
public final class Probe extends Activity implements RecognitionListener {
    final Handler handler = new Handler(Looper.getMainLooper());
    final String tag="H4xMemoryProbe"; SpeechRecognizer recognizer; ParcelFileDescriptor source;
    int i, cap; long start; boolean awaiting, started;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b); cap=Math.max(1,Math.min(50,getIntent().getIntExtra("cycles",1)));
        android.widget.TextView banner=new android.widget.TextView(this);
        banner.setText("H4X lab: synthetic fixture only. No live microphone input."); setContentView(banner);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused && !started) { started=true; handler.postDelayed(this::next,250); }
    }
    void next(){
        if (++i>cap || isFinishing()) { Log.i(tag,"done"); finish(); return; }
        start=SystemClock.elapsedRealtime(); awaiting=true;
        try {
            File clip=new File(getCacheDir(),"synthetic.pcm");
            if(i==1 || !clip.isFile()) try(InputStream in=getAssets().open("synthetic.pcm"); OutputStream out=new FileOutputStream(clip)){ byte[] buf=new byte[8192]; int n; while((n=in.read(buf))!=-1) out.write(buf,0,n); }
            source=ParcelFileDescriptor.open(clip,ParcelFileDescriptor.MODE_READ_ONLY);
            if(recognizer==null) {
                recognizer=SpeechRecognizer.createSpeechRecognizer(this,new ComponentName("com.octaviantocan.hex","ly.anoma.hex.HexRecognitionService"));
                recognizer.setRecognitionListener(this);
            }
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE,source)
              .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT,1).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
              .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,16000).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-US")
              .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            Log.i(tag,"cycle="+i+" start"); recognizer.startListening(request);
            handler.postDelayed(timeout,20000);
        } catch(Exception e){ end("setup_error="+e.getClass().getSimpleName()); }
    }
    final Runnable timeout=()->end("timeout");
    void closeSource(){if(source!=null){try{source.close();}catch(IOException ignored){}source=null;} }
    void end(String result){if(!awaiting)return; awaiting=false;handler.removeCallbacks(timeout);Log.i(tag,"cycle="+i+",ms="+(SystemClock.elapsedRealtime()-start)+","+result);closeSource();if(result.startsWith("error=")||result.equals("timeout"))cap=i; handler.postDelayed(this::next,600);}
    public void onResults(Bundle b){ArrayList<String> v=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);String text=v==null||v.isEmpty()?"":v.get(0);end("text="+text);}
    public void onError(int code){end("error="+code);} public void onReadyForSpeech(Bundle b){} public void onBeginningOfSpeech(){} public void onEndOfSpeech(){} public void onRmsChanged(float f){} public void onBufferReceived(byte[] b){} public void onPartialResults(Bundle b){} public void onEvent(int e,Bundle b){}
    @Override public void onDestroy(){awaiting=false;handler.removeCallbacksAndMessages(null);closeSource(); if(recognizer!=null){recognizer.destroy();recognizer=null;}super.onDestroy();}
}
