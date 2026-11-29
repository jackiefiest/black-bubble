package app.blackbubble.reader;

import app.blackbubble.reader.R;
import android.Manifest;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.*;

public final class Home extends Activity {
    private LinearLayout page;
    private void saveListing() {
        if (Reader.verifiedListing == null || Reader.saved != null) return;
        String name = "Black-Bubble-screen-" + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date()) + ".txt";
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri file = null;
        try {
            file = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (file == null) throw new IOException();
            try (OutputStream out = getContentResolver().openOutputStream(file)) {
                if (out == null) throw new IOException();
                out.write(Reader.verifiedListing.getBytes(StandardCharsets.UTF_8));
            }
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (getContentResolver().update(file, values, null, null) != 1) throw new IOException();
            Reader.saved = file;
            Reader.descriptionStatus = "Saved in Downloads as " + name;
        } catch (IOException | RuntimeException e) {
            if (file != null) {
                try { getContentResolver().delete(file, null, null); } catch (RuntimeException ignored) {}
            }
            Reader.descriptionStatus = "Could not save the text file. You can try again.";
        }
        render();
    }
    private int dp(int value){return Whisper.dp(this,value);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setRecentsScreenshotEnabled(false);
        getWindow().setNavigationBarContrastEnforced(false);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(android.view.Gravity.CENTER_HORIZONTAL);page.setBackgroundColor(Whisper.BLACK);
        page.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|
                    android.view.WindowInsets.Type.displayCutout());
            v.setPadding(bars.left+dp(18),bars.top+dp(8),bars.right+dp(18),bars.bottom+dp(12));return insets;
        });
        setContentView(page);
    }
    @Override protected void onResume(){
        super.onResume();render();
    }
    static boolean acknowledged(SharedPreferences prefs){
        return prefs.getBoolean("accessNoteUnderstood",false);
    }
    private void accessNote(){
        TextView title=Whisper.text(this,"Before your first call",24,false);
        title.setPadding(0,dp(14),0,dp(12));page.addView(title);
        ScrollView scroll=new ScrollView(this);
        TextView text=Whisper.text(this,getString(R.string.permission_text,SpeechText.get(this,R.array.speech_privacy))+"\n\n"+getString(R.string.terms_text),16,false);
        text.setGravity(android.view.Gravity.START);
        text.setPadding(dp(4),0,dp(4),dp(12));scroll.addView(text);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        page.addView(Whisper.button(this,"open Accessibility settings",false,this::openAccessibilitySettings));
        Button accept=Whisper.button(this,"I understand",false,()->{
            getSharedPreferences("controls",MODE_PRIVATE).edit().putBoolean("accessNoteUnderstood",true).apply();
            render();
        });
        accept.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff4c1d95));
        page.addView(accept);
    }
    private void openAccessibilitySettings(){
        Intent settings=new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).setPackage("com.android.settings");
        try{
            android.content.pm.ResolveInfo page=getPackageManager().resolveActivity(settings,PackageManager.MATCH_SYSTEM_ONLY);
            if(page==null || page.activityInfo==null || !settings.getPackage().equals(page.activityInfo.packageName))
                throw new ActivityNotFoundException();
            settings.setClassName(page.activityInfo.packageName,page.activityInfo.name);
            startActivity(settings);
        }catch(ActivityNotFoundException | SecurityException e){
            Toast.makeText(this,"Go to Android Settings, then Accessibility.",Toast.LENGTH_LONG).show();
        }
    }
    private void render(){
        page.removeAllViews();
        if(!acknowledged(getSharedPreferences("controls",MODE_PRIVATE))){accessNote();return;}
        LinearLayout center=new LinearLayout(this);center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(android.view.Gravity.CENTER);
        page.addView(center,new LinearLayout.LayoutParams(-1,0,1));
        BubbleView orb=new BubbleView(this);orb.setState(BubbleView.State.DOOR);
        int width=getResources().getDisplayMetrics().widthPixels;
        int height=getResources().getDisplayMetrics().heightPixels;
        center.addView(orb,new LinearLayout.LayoutParams(-1,Math.min((int)(width*.54f),height/3)));
        boolean running=Reader.current!=null && Reader.current.active();
        center.addView(Whisper.button(this,running?"end call":"start a call",true,()->{
            if(running){if(Reader.current!=null)Reader.current.end(Reader.ENDED);render();}
            else startCall();
        }),new LinearLayout.LayoutParams(-2,-2));
        TextView steps=Whisper.text(this,"tap start\nthen go to your ChatGPT",25,true);
        steps.setPadding(0,dp(16),0,0);center.addView(steps);
        if(Reader.stopLine!=null){
            TextView stopped=Whisper.text(this,Reader.stopLine,15,false);
            stopped.setPadding(0,dp(12),0,dp(4));center.addView(stopped);
            if(Reader.verifiedListing!=null){
                TextView save=Whisper.text(this,Reader.saved==null?"Save what I saw at the stop":Reader.descriptionStatus,14,false);
                save.setPadding(0,dp(8),0,dp(8));center.addView(save);
                if(Reader.saved==null)save.setOnClickListener(v->saveListing());
            }
        }
        TextView shortcut=Whisper.text(this,"settings and shortcut",14,false);
        shortcut.setTextColor(Whisper.LIGHT);shortcut.setGravity(android.view.Gravity.CENTER);
        shortcut.setMinHeight(dp(48));shortcut.setOnClickListener(v->settings());
        page.addView(shortcut);
    }
    private void settings(){
        LinearLayout options=new LinearLayout(this);options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(20),dp(12),dp(20),dp(12));
        TextView note=new TextView(this);note.setText(getString(R.string.permission_text,SpeechText.get(this,R.array.speech_privacy))+"\n\n"+getString(R.string.terms_text));
        options.addView(note);
        TextView heading=new TextView(this);heading.setText("Send after this much quiet");options.addView(heading);
        pauseControl(options);
        ScrollView scroll=new ScrollView(this);scroll.addView(options);
        new android.app.AlertDialog.Builder(this).setTitle("Access and call settings").setView(scroll)
            .setPositiveButton("done",null).show();
    }
    static int pauseSeconds(SharedPreferences prefs){
        int seconds=prefs.getInt("pauseSeconds",2);
        return seconds==3 || seconds==5?seconds:2;
    }
    private void pauseControl(LinearLayout options){
        SharedPreferences prefs=getSharedPreferences("controls",MODE_PRIVATE);
        int selected=pauseSeconds(prefs);
        RadioGroup choices=new RadioGroup(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        for(int seconds:new int[]{2,3,5}){
            RadioButton choice=new RadioButton(this);
            choice.setText(seconds+" sec");
            choices.addView(choice);
            choice.setChecked(seconds==selected);
            choice.setOnClickListener(v->prefs.edit().putInt("pauseSeconds",seconds).apply());
        }
        options.addView(choices);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request!=1 || grants.length==0)return;
        if(grants[0]==PackageManager.PERMISSION_GRANTED){startCall();return;}
        new android.app.AlertDialog.Builder(this).setMessage("Allow microphone access to start a call.")
            .setPositiveButton("done",null).show();
    }
    private void startCall(){
        if(isFinishing() || (Reader.current!=null && Reader.current.active()))return;
        if(Reader.current==null){
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Turn on Black Bubble Reader")
                .setMessage("Go to Settings → Accessibility → Installed apps → Black Bubble Reader. Turn it on, then come back and tap start.\n\n"+getString(R.string.permission_text,SpeechText.get(this,R.array.speech_privacy))+"\n\n"+getString(R.string.terms_text))
                .setNegativeButton("done",null)
                .setPositiveButton("open Accessibility settings",(d,which)->openAccessibilitySettings()).show();
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setAllCaps(false);
            return;
        }
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;
        }
        if(!Target.installed(this)){
            new android.app.AlertDialog.Builder(this).setMessage("The official ChatGPT app is unavailable.")
                .setPositiveButton("done",null).show();return;
        }
        try{
            Reader.current.arm(true);
            startForegroundService(Reader.current.microphoneIntent());
            finish();
        }catch(RuntimeException e){Reader.current.end(SpeechText.get(this,R.array.speech_call_start));render();}
    }
}
