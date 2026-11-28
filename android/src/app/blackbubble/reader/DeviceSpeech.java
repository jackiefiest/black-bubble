package app.blackbubble.reader;

import android.content.*;
import android.os.*;
import android.speech.*;
import java.util.*;

final class DeviceSpeech {
    final Reader call;
    private SpeechRecognizer mic;
    private int cycle, faults;
    private boolean started, ready, began, waitingFinal;
    private long lastSignal;
    private void signal(){lastSignal=SystemClock.elapsedRealtime();}
    void suspend(){
        if(!started)return;
        releaseMic();call.nativeMicRetry(450);
    }
    private void fault(){
        releaseMic();
        if(++faults>2){call.speechFailed(NativeCall.MIC);return;}
        call.nativeMicRetry(650L*faults);
    }
    void checkSession(){
        if(!live() || !started)return;
        long quiet=SystemClock.elapsedRealtime()-lastSignal;
        if((!ready && quiet>=8000) || (waitingFinal && quiet>=12000) || (began && quiet>=60_000)){
            fault();
        }else if(ready && !began && quiet>=45_000){
            releaseMic();call.nativeMicRetry(450);
        }
    }
    DeviceSpeech(Reader call){this.call=call;}
    private boolean live(){return call.speech==this && call.active();}
    void open() {
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(call)){call.fail(NativeCall.MIC);return;}
        call.nativeMicrophoneReady();
    }
    void listen(){
        if(!live())return;
        if(!call.stillInCall()){call.nativeMicRetry(450);return;}
        started=true;ready=began=waitingFinal=false;signal();
        final int ticket=++cycle;
        try{
            if(mic==null)mic=SpeechRecognizer.createOnDeviceSpeechRecognizer(call);
            mic.setRecognitionListener(new RecognitionListener(){
                private boolean valid(){return live() && ticket==cycle;}
                public void onReadyForSpeech(Bundle b){if(valid()){ready=true;signal();call.micOpen();}}
                public void onBeginningOfSpeech(){if(valid()){ready=began=true;signal();call.voiceBegan();}} public void onRmsChanged(float x){} public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){if(valid()){waitingFinal=true;signal();call.micFinished();}} public void onPartialResults(Bundle b){
                    if(valid()){signal();call.partial(best(b));}
                } public void onEvent(int e,Bundle b){}
                public void onError(int e){if(!valid())return;
                    if(e==SpeechRecognizer.ERROR_NO_MATCH || e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){
                        cycle++;started=false;faults=0;call.missed();return;
                    }
                    if(e==SpeechRecognizer.ERROR_AUDIO || e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY){fault();return;}
                    call.speechFailed(NativeCall.MIC);}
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
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
            mic.startListening(i);
        }catch(SecurityException denied){call.speechFailed(NativeCall.MIC);}
        catch(RuntimeException transientFailure){fault();}
    }
    private static String best(Bundle results){
        ArrayList<String> alternatives=results==null?null:results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return alternatives==null || alternatives.isEmpty() || alternatives.get(0)==null ? "" : alternatives.get(0).trim();
    }
    void releaseMic(){
        cycle++;started=false;
        if(mic!=null){SpeechRecognizer old=mic;mic=null;old.cancel();old.destroy();}
    }
    void close(){releaseMic();}
}
