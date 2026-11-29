package app.blackbubble.reader;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;

public final class Reader extends AccessibilityService {
    static Reader current;
    static String last="Ready to start.";
    private final Handler clock=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::tick;
    static String listing, verifiedListing, descriptionStatus;
    static android.net.Uri saved;
    static void resetDescription(String reason) {
        listing = verifiedListing = null;
        saved = null;
        descriptionStatus = reason;
    }
    private NativeCall nativeCall;
    static final String HEARING="Hearing you.", READING="ChatGPT is reading aloud";
    static final String ENDED="You pressed End call.";
    static final String NOTIFICATION="You tapped the call notification.";
    private static final String SHIELD="You touched the call shield.";
    static final String lastMode="ChatGPT voice";
    int callWindow(){return window;}
    void attachWindow(int id){window=id;awaitingChat=false;}
    int turnNumber(){return turn;}
    void nextTurn(){turn++;refresh();}
    void stage(String status){if(!status.equals(last)){last=status;refresh();}}
    AccessibilityWindowInfo frontForStop(int id){return front(id);}
    boolean stillInCall(){return active() && front(window)!=null && Target.installed(this);}
    private static final class WindowReplaced extends RuntimeException {}
    NativeScreen nativeScreen(int id) {
        AccessibilityWindowInfo w=front(id);
        if(w==null || !Target.installed(this))throw new NativeScreen.Refusal(NativeCall.LEFT);
        AccessibilityNodeInfo root=w.getRoot(0);
        if(root==null)throw new NativeScreen.StaleTree();
        if(!Target.APP.contentEquals(root.getPackageName()))throw new WindowReplaced();
        return new NativeScreen(root,id);
    }
    void openNativeSpeech(){show();speech=new DeviceSpeech(this);speech.open();}
    DeviceSpeech speech;
    MicrophoneCall microphone;
    static int microphoneRequest;
    Intent microphoneIntent(){
        return new Intent(this,MicrophoneCall.class).putExtra("request",++microphoneRequest);
    }
    private int candidate=-1,window=-1,turn;
    private FrameLayout overlay;
    private LinearLayout panel;
    private TextView label,detail;
    private boolean awaitingChat,firstReady;
    private long bubbleAt,attachedBubbleAt,readyFromBubble,readyFromAttached;
    static String stopLine;
    private BubbleView bubble;
    private final AccessibilityButtonController.AccessibilityButtonCallback shortcut =
        new AccessibilityButtonController.AccessibilityButtonCallback() {
            @Override public void onClicked(AccessibilityButtonController controller) {
                startFromChat();
            }
        };

    private void startFromChat() {
        if (active() || !unlocked()) return;
        if(!Home.acknowledged(prefs())){
            Toast.makeText(this,"Open Black Bubble and read the first-call note.",Toast.LENGTH_LONG).show();
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED || !Target.installed(this)) {
            Toast.makeText(this, "Open Reader to check microphone access and official ChatGPT.", Toast.LENGTH_SHORT).show();
            return;
        }
        // This explicit system tap starts the call. Idle code never requests a window.
        arm(false);
        try {
            AccessibilityWindowInfo focus = focusedApp();
            if (focus == null) throw new NativeScreen.Refusal(NativeCall.LEFT);
            NativeScreen screen = nativeScreen(focus.getId());
            NativeScreen.require(screen.writable() && screen.bar == null, NativeCall.BOX);
            candidate = focus.getId();
            shortcutWindow = candidate;
            startForegroundService(microphoneIntent());
        } catch (WindowReplaced e) {
            shortcutRefused(NativeCall.LEFT);
        } catch (NativeScreen.Refusal e) {
            shortcutRefused(e.getMessage());
        } catch (NativeScreen.StaleTree e) {
            shortcutRefused(NativeCall.BOX);
        } catch (RuntimeException e) {
            shortcutRefused(SpeechText.get(this,R.array.speech_call_start));
        }
    }
    private void shortcutRefused(String reason){
        end(reason);
    }
    private int shortcutWindow = -1;
    SharedPreferences prefs(){return getSharedPreferences("controls",MODE_PRIVATE);}
    boolean active(){return nativeCall!=null;}
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_LOCALE_CHANGED.equals(intent.getAction())){
                if(speech!=null)speech.languageChanged();
            }else end(NativeCall.LEFT);
        }
    };
    @Override protected void onServiceConnected(){
        current=this;
        setCacheEnabled(false);
        events(false);
        getAccessibilityButtonController().registerAccessibilityButtonCallback(shortcut);
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_LOCALE_CHANGED);
        registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
    }
    private void events(boolean on){
        AccessibilityServiceInfo info=getServiceInfo();if(info==null)return;
        if(on) info.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        else info.flags &= ~AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        info.eventTypes=on ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            | AccessibilityEvent.TYPE_VIEW_CLICKED | AccessibilityEvent.TYPE_VIEW_SCROLLED : 0;
        setServiceInfo(info);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!active() || !Target.APP.contentEquals(e.getPackageName()==null?"":e.getPackageName()))return;
        // Scroll events supply only list identity and numeric item ranges during the reply wait.
        if(window<0){
            if(e.getWindowId()<0)return;
            if(shortcutWindow>=0 && e.getWindowId()!=shortcutWindow){checkFocus(shortcutWindow);return;}
            candidate=e.getWindowId();
            if(!awaitingChat && e.getEventType()==AccessibilityEvent.TYPE_VIEW_CLICKED && front(candidate)!=null)end(TOUCHED);
            return;
        }
        if(!checkFocus(window))return;
        if(e.getEventType()==AccessibilityEvent.TYPE_VIEW_SCROLLED){
            if(e.getWindowId()==window && front(window)!=null)nativeCall.scrolled(e);
        }else if(e.getEventType()==AccessibilityEvent.TYPE_VIEW_CLICKED){
            if(nativeCall.handingBack()){
                nativeCall.manualClicked(e);
                return;
            }
            // The overlay owns physical touch-to-end. A provider click alone can be our
            // own press, even after a delay or with a missing or replaced event source.
        }
    }
    static final String TOUCHED="You touched the screen.";
    void arm(boolean home){
        if(active())return;
        resetDescription(null);
        firstReady=false;bubbleAt=attachedBubbleAt=0;readyFromBubble=readyFromAttached=-1;
        shortcutWindow=-1;
        stopLine=null;awaitingChat=home;
        nativeCall=new NativeCall(this,home);
        candidate=window=-1;focusMissingSince=0;turn=0;last="Opening ChatGPT";
        events(true);clock.post(tick);
        if(home)show();
    }
    private boolean unlocked(){
        return getSystemService(PowerManager.class).isInteractive() && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private AccessibilityWindowInfo front(int id){
        if(id<0)return null;
        AccessibilityWindowInfo match=focusedApp();
        return match!=null && match.getId()==id ? match : null;
    }
    private AccessibilityWindowInfo focusedApp(){
        if(!active() || !unlocked())return null;
        AccessibilityWindowInfo match=null;
        for(AccessibilityWindowInfo w:getWindows()){
            if(w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || w.isInPictureInPictureMode())continue;
            if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION && w.isActive() && w.isFocused()){
                if(match!=null)return null;
                match=w;
            }else if(w.isActive() || w.isFocused())return null;
        }
        return match;
    }
    private long focusMissingSince;
    private boolean checkFocus(int expected){
        if(!active())return false;
        if(!unlocked() || !Target.installed(this)){end(NativeCall.LEFT);return false;}
        if(front(expected)!=null){focusMissingSince=0;return true;}
        // Only window type, ID and focus flags are inspected for other apps.
        boolean systemInterruption=false;
        for(AccessibilityWindowInfo w:getWindows()){
            if((w.getType()==AccessibilityWindowInfo.TYPE_SYSTEM || w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD
                    || w.isInPictureInPictureMode()) && (w.isActive() || w.isFocused()))systemInterruption=true;
            if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION && w.getId()!=expected
                    && w.isFocused() && !w.isInPictureInPictureMode()){
                end(NativeCall.LEFT);return false;
            }
        }
        if(focusMissingSince==0)focusMissingSince=SystemClock.elapsedRealtime();
        if(speech!=null)speech.suspend();
        if(nativeCall.handingBack())coverManualReads();
        if(systemInterruption)focusMissingSince=0;
        else if(SystemClock.elapsedRealtime()-focusMissingSince>=2000)end(NativeCall.LEFT);
        return false;
    }
    void startBoundarySamples(){clock.post(this::sampleBoundary);}
    private void sampleBoundary(){
        if(!active() || !nativeCall.needsBoundarySample())return;
        try{nativeCall.sampleBoundary();}
        catch(RuntimeException ignored){ /* The ordinary poll rechecks the window. A failed sample supplies no link. */ }
        if(active() && nativeCall.needsBoundarySample())clock.postDelayed(this::sampleBoundary,40);
    }
    private void tick(){
        if(!active())return;
        boolean wasCollecting=nativeCall.collecting();
        try{
            int expected=window>=0?window:shortcutWindow;
            if((expected<0 || checkFocus(expected)) && (speech==null || !speech.asking()))nativeCall.tick(candidate);
        }
        catch(WindowReplaced e){end(NativeCall.LEFT);}
        catch(NativeScreen.StaleTree e){
            try{nativeCall.incomplete(nativeCall.failure());}
            catch(NativeScreen.Refusal failure){if(!nativeCall.recover(failure.getMessage()))fail(failure.getMessage());}
        }
        catch(NativeScreen.Refusal e){
            if(NativeCall.LEFT.equals(e.getMessage()) && window>=0){checkFocus(window);}
            else if(!nativeCall.recover(e.getMessage()))fail(e.getMessage());
        }
        catch(RuntimeException e){
            String reason=nativeCall.failure();
            if(!nativeCall.recover(reason))fail(reason);
        }
        if(active())clock.postDelayed(tick,nativeCall.nextPollDelay(wasCollecting));
    }
    void resumeAfterChoice(){refresh();nativeCall.resumeAfterChoice();}
    void nativeMicrophoneReady(){if(active())nativeCall.ready();}
    void micOpen(){
        if(!active() || !nativeCall.listening())return;
        if(!firstReady){
            firstReady=true;
            long now=SystemClock.elapsedRealtime();
            readyFromBubble=now-bubbleAt;readyFromAttached=now-attachedBubbleAt;
            playCue(android.media.ToneGenerator.TONE_PROP_ACK,80);
        }
        stage(HEARING);
    }
    void nativeMicRetry(long delay){if(active())nativeCall.micRetry(delay);}
    void missed(){if(active())nativeCall.missed();}
    void voiceBegan(){if(active())nativeCall.began();}
    void partial(String words){if(active())nativeCall.partial(words);}
    void micFinished(){if(active())nativeCall.voiceEnded();}
    void heard(String words){if(active())nativeCall.heard(words);}
    private android.media.ToneGenerator cue;
    private final Runnable stopCue=()->{
        if(cue!=null){cue.release();cue=null;}
    };
    void unreadCue(){playCue(android.media.ToneGenerator.TONE_PROP_BEEP2,150);}
    private void playCue(int tone,int duration){
        clock.removeCallbacks(stopCue);
        stopCue.run();
        try{
            cue=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,65);
            cue.startTone(tone,duration);
            clock.postDelayed(stopCue,duration+30);
        }catch(RuntimeException unavailable){stopCue.run();}
    }
    private int dp(int v){return Whisper.dp(this,v);}
    private LinearLayout center,controls;
    private Button sizeButton;
    private TextView notice;
    private String prompt;
    private boolean manualPrompt,manualInputReady,sizeHeld,sizeLayoutPending;
    private boolean fullSize(){return prefs().getBoolean("full",true);}
    private boolean ordinary(){return !awaitingChat && prompt==null;}

    private void buildOverlay(){
        overlay=new FrameLayout(this){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                return (speech!=null && speech.asking()) || super.dispatchTouchEvent(event);
            }
        };
        overlay.setMotionEventSplittingEnabled(false);
        panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setMotionEventSplittingEnabled(false);
        overlay.addView(panel,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));

        controls=new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(dp(12),dp(12),dp(12),dp(12));
        controls.setMotionEventSplittingEnabled(false);
        // A miss between or just outside the buttons belongs to the controls, never the shield.
        controls.setClickable(true);
        controls.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        panel.addView(controls);
        sizeButton=Whisper.button(this,"small",false,this::changeSize);
        sizeButton.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:sizeHeld=true;break;
                case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:sizeHeld=false;break;
            }
            return false; // Android Button handles release, cancellation and accessibility clicks.
        });
        controls.addView(sizeButton,new LinearLayout.LayoutParams(dp(112),-2));
        controls.addView(new Space(this));
        Button endButton=Whisper.button(this,"end call",false,()->end(ENDED));
        controls.addView(endButton,new LinearLayout.LayoutParams(dp(96),-2));

        center=new LinearLayout(this);center.setOrientation(LinearLayout.VERTICAL);center.setGravity(Gravity.CENTER);
        panel.addView(center);
        bubble=new BubbleView(this);center.addView(bubble);
        label=Whisper.text(this,"",50,true);center.addView(label);
        detail=Whisper.text(this,"go to your ChatGPT",14,false);center.addView(detail);
        notice=Whisper.text(this,"",16,false);panel.addView(notice);
        overlay.setOnTouchListener((view,e)->{
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_OUTSIDE){
                if(manualPrompt && active() && nativeCall.handingBack() && manualInputReady)nativeCall.manualDown(e.getEventTime());
                return false;
            }
            if(action==MotionEvent.ACTION_DOWN && ordinary() && active() && !sizeLayoutPending)end(SHIELD,true);
            return true;
        });
        overlay.getViewTreeObserver().addOnPreDrawListener(()->{sizeLayoutPending=false;return true;});
    }
    private void changeSize(){
        if(!active() || awaitingChat || (!ordinary() && !manualPrompt))return;
        sizeLayoutPending=true;
        prefs().edit().putBoolean("full",!fullSize()).apply();
        layoutOverlay();
    }
    private void layoutOverlay(){
        if(overlay==null)buildOverlay();
        boolean normal=ordinary(),full=normal && fullSize(),canResize=normal || manualPrompt;
        android.util.DisplayMetrics display=getResources().getDisplayMetrics();
        int rail=Math.min(display.widthPixels,dp(320));
        boolean narrow=rail<dp(282);
        controls.setOrientation(narrow?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        controls.setLayoutParams(new LinearLayout.LayoutParams(canResize?rail:-2,-2));
        controls.getChildAt(1).setLayoutParams(narrow?new LinearLayout.LayoutParams(1,dp(48)):
                new LinearLayout.LayoutParams(0,1,1));
        controls.getChildAt(1).setVisibility(canResize?View.VISIBLE:View.GONE);
        sizeButton.setVisibility(canResize?View.VISIBLE:View.GONE);
        sizeButton.setText(fullSize()?"small":"full screen");
        panel.setBackground(full || prompt!=null?new android.graphics.drawable.ColorDrawable(Whisper.BLACK):
                Whisper.shape(this,Whisper.BLACK,0x66c4b5fd));
        panel.setLayoutParams(new FrameLayout.LayoutParams(full?-1:-2,full?-1:-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        center.setLayoutParams(new LinearLayout.LayoutParams(full?-1:-2,full?0:-2,full?1:0));
        center.setVisibility(prompt==null?View.VISIBLE:View.GONE);
        bubble.setLayoutParams(new LinearLayout.LayoutParams(-1,Math.min(display.heightPixels/2,(int)(display.widthPixels*.72f))));
        bubble.setVisibility(full?View.VISIBLE:View.GONE);
        label.setTextSize(full?50:24);
        notice.setVisibility(prompt==null?View.GONE:View.VISIBLE);
        if(prompt!=null){
            notice.setText(prompt);
            notice.setTextSize(manualPrompt?26:16);
            notice.setTypeface(manualPrompt?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
            notice.setTextColor(manualPrompt?android.graphics.Color.WHITE:Whisper.INK);
            notice.setPadding(dp(10),0,dp(10),dp(manualPrompt && fullSize()?20:4));
            notice.setLayoutParams(new LinearLayout.LayoutParams(manualPrompt && !fullSize()?rail:-2,-2));
        }

        WindowManager wm=getSystemService(WindowManager.class);
        WindowManager.LayoutParams lp=(WindowManager.LayoutParams)overlay.getLayoutParams();
        boolean attach=lp==null;
        if(attach){
            lp=new WindowManager.LayoutParams();
            lp.type=WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
            lp.format=PixelFormat.TRANSLUCENT;
            lp.setTitle("Black Bubble call");
        }
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if(manualPrompt)flags|=WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        int gravity=manualPrompt && !attach?lp.gravity:Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        int width=normal?-1:-2,height=normal?-1:-2;
        boolean changed=lp.flags!=flags || lp.gravity!=gravity || lp.width!=width || lp.height!=height;
        lp.flags=flags;lp.gravity=gravity;lp.width=width;lp.height=height;
        if(attach)wm.addView(overlay,lp);
        else if(changed)wm.updateViewLayout(overlay,lp);
        refresh();
    }
    private void show(){
        prompt=null;manualPrompt=manualInputReady=false;
        layoutOverlay();
        long now=SystemClock.elapsedRealtime();
        if(bubbleAt==0)bubbleAt=now;
        if(!awaitingChat && attachedBubbleAt==0)attachedBubbleAt=now;
    }
    void showCallAgain(){show();}
    void showRecovery(String message){
        manualPrompt=manualInputReady=false;prompt=message;layoutOverlay();
    }
    void showManualPrompt(){
        manualPrompt=true;manualInputReady=false;prompt="Scroll if needed. Tap Read aloud.";
        layoutOverlay();
        playCue(android.media.ToneGenerator.TONE_PROP_BEEP2,150);
    }
    void waitForManualPlayer(){
        manualInputReady=false;
        prompt="Waiting for the audio player";notice.setText(prompt);
    }
    void coverManualReads(){manualInputReady=false;}
    void offerManualTap(NativeScreen screen,java.util.HashSet<AccessibilityNodeInfo> otherButtons){
        manualInputReady=!screen.unverifiedTree && screen.finishedGenerating() && !screen.streaming();
        if(!manualInputReady)return;
        otherButtons.clear();
        android.graphics.Rect readBounds=screen.manualControls(otherButtons);
        // Move our own pill away from a top-edge Read aloud button.
        WindowManager.LayoutParams lp=(WindowManager.LayoutParams)overlay.getLayoutParams();
        int gravity=(!readBounds.isEmpty() && readBounds.top<overlay.getHeight()+dp(28)
                ?Gravity.BOTTOM:Gravity.TOP)|Gravity.CENTER_HORIZONTAL;
        if(lp.gravity!=gravity){lp.gravity=gravity;getSystemService(WindowManager.class).updateViewLayout(overlay,lp);}
    }
    private void refresh(){
        boolean hearing=HEARING.equals(last),reading=READING.equals(last);
        if(label!=null){
            label.setVisibility(awaitingChat?View.GONE:View.VISIBLE);
            label.setText(awaitingChat?"":hearing?"listening":reading?"speaking":"thinking");
        }
        if(detail!=null){
            String text=awaitingChat?"go to your ChatGPT":speech!=null && speech.usingPhone()?SpeechText.get(this,R.array.speech_call):"";
            detail.setText(text);detail.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);
        }
        if(bubble!=null)bubble.setState(hearing?BubbleView.State.HEARING:reading?BubbleView.State.READING:BubbleView.State.WAITING);
    }
    // Android text toasts have two lines. Keep the full reason and any draft detail in Home.
    private String toastReason(String reason,boolean draftSaved){
        if(NativeCall.WAIT_OVER.equals(reason))return "Time ran out waiting for your chat.";
        if(NativeCall.BOX.equals(reason))return "No empty message box found.";
        if(NativeCall.SEND.equals(reason))return "Could not send your words.";
        if(NativeCall.REPLY.equals(reason))return "No new Read aloud button.";
        if(NativeCall.PLAYER.equals(reason))return "The audio player did not finish.";
        if(NativeCall.LEFT.equals(reason))return "ChatGPT left or the phone locked.";
        if(draftSaved)return SHIELD.equals(reason)?"Touch stopped call. Draft unsent.":"Call ended. Your draft is unsent.";
        return reason;
    }
    private boolean savingSpeechStop;
    void speechFailed(String reason){
        savingSpeechStop=true;
        try{fail(reason);}finally{savingSpeechStop=false;}
    }
    void fail(String reason){
        end(reason);
    }
    void end(String reason){end(reason,false);}
    private void end(String reason,boolean swallowedTouch){
        if(!active())return;
        final int id=awaitingChat?-1:(window>=0?window:candidate);
        NativeCall ending=nativeCall;
        boolean draftSaved=false;
        boolean explicitEnd=ENDED.equals(reason) || NOTIFICATION.equals(reason);
        boolean speechNote=savingSpeechStop || reason.equals(SpeechText.get(this,R.array.speech_call_start))
                || reason.equals(SpeechText.get(this,R.array.speech_call_stopped)) || reason.equals(SpeechText.get(this,R.array.speech_setup));
        boolean localized=speechNote && !NativeCall.LEFT.equals(reason);
        String resizeNote=SpeechText.stopPart(this,sizeHeld || sizeLayoutPending?R.array.stop_resizing:R.array.stop_no_resize,localized);
        if(explicitEnd || savingSpeechStop || swallowedTouch) {
            try {
                draftSaved=ending.leaveDraft(id);
            } catch(RuntimeException ignored){ /* An unverified box stays untouched. */ }
        }
        String draftNote=draftSaved?SpeechText.stopPart(this,R.array.stop_draft,localized):"";
        last=reason+" "+resizeNote+" · "+SpeechText.stopPart(this,R.array.stop_turn,localized)+" "+turn+(draftSaved?" · "+draftNote:"");
        clock.removeCallbacksAndMessages(null);stopCue.run();
        String speechLine=speech==null?"":speech.diagnostic(readyFromBubble,readyFromAttached)+"\n";
        DeviceSpeech old=speech;speech=null;if(old!=null)old.close();
        if(panel!=null){getSystemService(WindowManager.class).removeViewImmediate(overlay);overlay=null;panel=null;label=null;bubble=null;}
        controls=center=null;notice=null;sizeButton=null;prompt=null;
        manualPrompt=manualInputReady=sizeHeld=sizeLayoutPending=false;
        if(microphone!=null){microphone.stopSelf();microphone=null;}
        resetDescription(last);
        stopLine=reason+" "+resizeNote+(draftSaved?"\n"+draftNote:"");
        try {
            AccessibilityWindowInfo w=front(id);
            if(w!=null && Target.installed(this)){
                AccessibilityNodeInfo root=w.getRoot(0);
                if(root==null || !Target.APP.contentEquals(root.getPackageName()))
                    throw new NativeScreen.Refusal(NativeCall.LEFT);
                // Take exactly one description while the original authenticated window is still safe.
                if(explicitEnd) {
                    try{ending.endPlayback(id);}catch(RuntimeException ignored){ /* Only a verified player may be closed. */ }
                }
                listing=ScreenDescription.read(root,id,getPackageManager().getResourcesForApplication(Target.APP),
                    ()->front(id)!=null);
                descriptionStatus=last;
            }
        }catch(Exception ignored){ /* No retry and no partial tree. */ }
        if(listing==null) {
            descriptionStatus=last;
            listing="Include button names: OFF (verified names only)"
                +"\nNo screen details available. The focused ChatGPT window could not be safely described.";
        }
        int header=listing.indexOf('\n')+1;
        listing=listing.substring(0,header)+"Call stopped: "+lastMode+" · "+last+"\nFirst listen: fromFirstOverlayMs="+readyFromBubble+" fromCallBubbleMs="+readyFromAttached+"\n"+speechLine+ending.replyEvidence()+listing.substring(header);
        verifiedListing=listing;
        ending.forget();
        events(false);nativeCall=null;window=candidate=shortcutWindow=-1;
        awaitingChat=false;detail=null;
        int hint=draftSaved?R.array.speech_draft_hint:NativeCall.LEFT.equals(reason)?R.array.speech_left_hint:R.array.speech_stop_hint;
        String toast=speechNote?SpeechText.get(this,hint)
                :toastReason(reason,draftSaved)+"\nOpen Black Bubble for the stop note.";
        Toast.makeText(this,toast,Toast.LENGTH_LONG).show();
    }
    private static final String INTERRUPTED="Android interrupted the Reader accessibility service.";
    @Override public void onInterrupt(){if(active())end(INTERRUPTED);}
    @Override public boolean onUnbind(Intent i){if(active())end(INTERRUPTED);getAccessibilityButtonController().unregisterAccessibilityButtonCallback(shortcut);unregisterReceiver(screenOff);current=null;return super.onUnbind(i);}
    @Override public void onDestroy(){if(active())end(INTERRUPTED);if(current==this)current=null;super.onDestroy();}
}
