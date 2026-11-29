package app.blackbubble.reader;

import android.app.AlertDialog;
import android.content.*;
import android.view.WindowManager;
import android.widget.*;
import android.os.*;
import android.speech.*;
import java.util.*;

final class DeviceSpeech {
    final Reader call;
    private SpeechRecognizer mic;
    private int cycle, faults;
    private boolean started, ready, began, waitingFinal;
    private long lastSignal;
    private boolean phoneForCall;
    private AlertDialog choice;
    private Boolean privateAvailable;
    private int error;
    private String used="none", asked="none";
    private void signal(){lastSignal=SystemClock.elapsedRealtime();}
    void suspend(){
        if(!started)return;
        releaseMic();call.nativeMicRetry(450);
    }
    private void fault(int reason){
        releaseMic();
        if(++faults>2){fail(reason);return;}
        call.nativeMicRetry(650L*faults);
    }
    void checkSession(){
        if(!live() || !started)return;
        long quiet=SystemClock.elapsedRealtime()-lastSignal;
        if((!ready && quiet>=8000) || (waitingFinal && quiet>=12000) || (began && quiet>=60_000)){
            fault(R.array.speech_timeout);
        }else if(ready && !began && quiet>=45_000){
            releaseMic();call.nativeMicRetry(450);
        }
    }
    DeviceSpeech(Reader call){this.call=call;}
    private boolean live(){return call.speech==this && call.active();}
    void open() {
        try{privateAvailable=SpeechRecognizer.isOnDeviceRecognitionAvailable(call);}
        catch(RuntimeException unavailable){fail(R.array.speech_unknown);return;}
        if(!privateAvailable){asked=Locale.getDefault().toLanguageTag();offer();return;}
        call.nativeMicrophoneReady();
    }
    boolean usingPhone(){return phoneForCall;}
    boolean asking(){return choice!=null;}
    private void fail(int reason){call.speechFailed(SpeechText.get(call,reason,asked));}
    void languageChanged(){
        if(asking() || phoneForCall){error=0;fail(R.array.speech_changed);}
    }
    private void dismiss(){
        AlertDialog old=choice;choice=null;
        if(old!=null)old.dismiss();
    }
    private void answer(boolean yes){
        if(!live() || !asking())return;
        if(!asked.equals(Locale.getDefault().toLanguageTag())){languageChanged();return;}
        dismiss();
        if(!yes){fail(privateAvailable?R.array.speech_no_model:R.array.speech_no_private);return;}
        if(!call.stillInCall()){call.speechFailed(NativeCall.LEFT);return;}
        phoneForCall=true;
        call.resumeAfterChoice();
    }
    private void offer(){
        releaseMic();
        if(!asked.equals(Locale.getDefault().toLanguageTag())){error=0;fail(R.array.speech_changed);return;}
        try{
            if(!SpeechRecognizer.isRecognitionAvailable(call)){
                if(privateAvailable)fail(error==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                        ?R.array.speech_pack:R.array.speech_no_model);
                else fail(R.array.speech_none);
                return;
            }
            LinearLayout body=new LinearLayout(call);body.setOrientation(LinearLayout.VERTICAL);
            int pad=Whisper.dp(call,16);body.setPadding(pad,pad,pad,pad);
            body.setBackgroundColor(Whisper.BLACK);
            int cause=!privateAvailable?R.array.speech_no_private:error==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                    ?R.array.speech_pack:R.array.speech_no_model;
            body.addView(Whisper.text(call,SpeechText.choice(call,asked,cause,R.array.speech_offer),18,false));
            LinearLayout buttons=new LinearLayout(call);buttons.setOrientation(LinearLayout.VERTICAL);
            buttons.setMeasureWithLargestChildEnabled(true);buttons.setPadding(0,pad/2,0,0);body.addView(buttons);
            for(int id:new int[]{R.array.speech_use,R.array.speech_keep}){
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,-2,1);
                if(id==R.array.speech_keep)size.topMargin=Whisper.dp(call,48);
                buttons.addView(Whisper.button(call,SpeechText.choice(call,asked,id),false,()->answer(id==R.array.speech_use)),size);
            }
            ScrollView scroll=new ScrollView(call);scroll.addView(body);
            choice=new AlertDialog.Builder(call).setView(scroll).setCancelable(false).create();
            choice.getWindow().setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
            choice.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            choice.show();
        }catch(RuntimeException unavailable){fail(R.array.speech_unknown);}
    }
    void listen(){
        if(!live() || asking())return;
        if(!call.stillInCall()){call.nativeMicRetry(450);return;}
        started=true;ready=began=waitingFinal=false;signal();
        final int ticket=++cycle;
        try{
            String tag=Locale.getDefault().toLanguageTag();
            if(phoneForCall && !asked.equals(tag)){languageChanged();return;}
            asked=tag;
            used=phoneForCall?"phone":"private";error=0;
            if(mic==null)mic=phoneForCall?SpeechRecognizer.createSpeechRecognizer(call)
                                         :SpeechRecognizer.createOnDeviceSpeechRecognizer(call);
            mic.setRecognitionListener(new RecognitionListener(){
                private boolean valid(){return live() && ticket==cycle;}
                public void onReadyForSpeech(Bundle b){if(valid()){ready=true;signal();call.micOpen();}}
                public void onBeginningOfSpeech(){if(valid()){ready=began=true;signal();call.voiceBegan();}} public void onRmsChanged(float x){} public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){if(valid()){waitingFinal=true;signal();call.micFinished();}} public void onPartialResults(Bundle b){
                    if(valid()){signal();call.partial(best(b));}
                } public void onEvent(int e,Bundle b){}
                public void onError(int e){if(!valid())return;
                    error=e;
                    if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE){
                        if(!phoneForCall)offer();
                        else fail(e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                                ?R.array.speech_phone_missing:R.array.speech_phone_unsupported);
                        return;
                    }
                    if(e==SpeechRecognizer.ERROR_NO_MATCH || e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){
                        cycle++;started=false;faults=0;call.missed();return;
                    }
                    if(e==SpeechRecognizer.ERROR_AUDIO){fault(R.array.speech_audio);return;}
                    if(e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY){fault(R.array.speech_busy);return;}
                    switch(e){
                        case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:fail(R.array.speech_network_timeout);break;
                        case SpeechRecognizer.ERROR_NETWORK:fail(R.array.speech_network);break;
                        case SpeechRecognizer.ERROR_SERVER:fail(R.array.speech_server);break;
                        case SpeechRecognizer.ERROR_SERVER_DISCONNECTED:fail(R.array.speech_disconnected);break;
                        case SpeechRecognizer.ERROR_TOO_MANY_REQUESTS:fail(R.array.speech_limit);break;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:permissionFailure();break;
                        default:fail(R.array.speech_failed);
                    }
                }
                public void onResults(Bundle b){
                    if(!valid())return;
                    started=false;faults=0;String words=best(b);
                    cycle++;
                    if(words.isEmpty()){
                        call.missed();return;
                    }
                    call.heard(words);
                }
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,asked)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
            if(!phoneForCall)i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            mic.startListening(i);
        }catch(SecurityException denied){permissionFailure();}
        catch(RuntimeException transientFailure){fault(R.array.speech_failed);}
    }
    private void permissionFailure(){
        fail(call.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED
                ?R.array.speech_permission:R.array.speech_record_permission);
    }
    String diagnostic(long overlayMs,long callMs){
        String[] names={"none","ERROR_NETWORK_TIMEOUT","ERROR_NETWORK","ERROR_AUDIO","ERROR_SERVER","ERROR_CLIENT",
                "ERROR_SPEECH_TIMEOUT","ERROR_NO_MATCH","ERROR_RECOGNIZER_BUSY","ERROR_INSUFFICIENT_PERMISSIONS",
                "ERROR_TOO_MANY_REQUESTS","ERROR_SERVER_DISCONNECTED","ERROR_LANGUAGE_NOT_SUPPORTED","ERROR_LANGUAGE_UNAVAILABLE",
                "ERROR_CANNOT_CHECK_SUPPORT","ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"};
        return "Speech stop: recognizer="+used+" languageTag="+asked+" errorCode="+(error==0?"none":error)
                +" errorName="+(error>=0 && error<names.length?names[error]:"UNKNOWN")
                +" privateAvailable="+(privateAvailable==null?"unknown":privateAvailable?"1":"0")
                +" fromFirstOverlayMs="+overlayMs+" fromCallBubbleMs="+callMs;
    }
    private static String best(Bundle results){
        ArrayList<String> alternatives=results==null?null:results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return alternatives==null || alternatives.isEmpty() || alternatives.get(0)==null ? "" : alternatives.get(0).trim();
    }
    void releaseMic(){
        cycle++;started=false;
        if(mic!=null){
            SpeechRecognizer old=mic;mic=null;
            try{old.cancel();}catch(RuntimeException gone){ /* Already disconnected. */ }
            try{old.destroy();}catch(RuntimeException gone){ /* Local reference was cleared. */ }
        }
    }
    void close(){phoneForCall=false;dismiss();releaseMic();}
}
