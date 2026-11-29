package app.blackbubble.reader;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

public final class MicrophoneCall extends Service {
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        Reader r=Reader.current;
        boolean end=intent!=null && "end".equals(intent.getAction());
        boolean requested=!end && r!=null && r.active() && intent!=null
            && intent.getIntExtra("request",0)==Reader.microphoneRequest;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("call","Active call",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,MicrophoneCall.class).setAction("end"),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"call").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Black Bubble call").setContentText("Tap to end the call").setContentIntent(stop).setOngoing(true).build();
        try { startForeground(1,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); }
        catch(RuntimeException e){
            if(requested)r.end(SpeechText.get(this,R.array.speech_call_start));
            else if(end && r!=null && r.active())r.end(Reader.NOTIFICATION);
            stopSelfResult(id);
            return START_NOT_STICKY;
        }
        if(requested)r.microphone=this;
        else{
            if(end && r!=null && r.active())r.end(Reader.NOTIFICATION);
            stopSelfResult(id);
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() {
        if(Reader.current!=null && Reader.current.microphone==this) Reader.current.end(SpeechText.get(this,R.array.speech_call_stopped));
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
