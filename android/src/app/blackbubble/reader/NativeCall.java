package app.blackbubble.reader;

import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.HashSet;

/** The main looper owns the call and every action transition. */
final class NativeCall {
    static final String BOX="I could not find an empty, editable message box.",
        SEND="I could not press Send on your dictated message.",
        REPLY="No new reply with Read aloud showed up.",
        PLAYER="The voice never finished or I could not close its player.",
        LEFT="ChatGPT left the foreground or the phone locked.";
    static final String MANUAL="Tap Read aloud on the reply you want.",
        UNREAD="Three replies went unread in a row. The call ended.",
        WAIT_OVER="The call timed out. Tap start and open your chat with an empty message box.";
    static final long ARRIVAL_LIMIT=90_000L;
    private static final int SCROLL_LIMIT=6;
    private static final long FIRST_STEP_WAIT=2500, SETTLE=900, IDLE_HANDOFF=16_000, HANDOFF_LIMIT=15_000;
    private int scrolls,rowsBefore;
    private AccessibilityNodeInfo listBefore,searchList;
    private boolean sentPreviously,observedSameList,observedLast,observedReply;
    private AccessibilityNodeInfo messageList;
    private AccessibilityNodeInfo outgoing,replyRow;
    private String searchGate="notStarted", diagnosticStage="Waiting for generation";
    private long searchAfter,idleSince,idleDeadline;
    private int unreadRun;
    private boolean freshBaselineRequired;
    private long cueUntil;
    private String playbackEvent="none", lastEarlyExit="none";
    private int playbackTurn, earlyTurn, earlyPosition=-1, playbackPosition=-1;
    private int disappearanceCount, lowCloseCount, lowCloseTurn, lowClosePosition=-1;
    private long lowCloseElapsed;
    private long playerSince, playbackElapsed, earlyElapsed;
    private boolean sawGeneration, scrollRejected;
    private AccessibilityNodeInfo boundary,previousTail,previousList,rangeList;
    private int previousCount=-1,rangeStart,rangeEnd,rangeCount;
    private long sentAt,lastRangeTime;
    private int observedRows,observedIndex,observedRangeStart,observedRangeEnd,observedRangeCount;
    private boolean checkedReply,observedToolbar,observedEnd,atEndBefore;
    private boolean tailOutgoingSeen,earlyOverlap,earlyOnly,chainConflict,replyGrew,idleSameGrown;
    private AccessibilityNodeInfo chainReply,firstAdjacentReply;
    private String conflictReason="none";
    private AccessibilityNodeInfo sampledList,sampledRow,grownList,grownRow;
    private int sampledHeight,sampledWidth,rowProof,candidateProof,readProof;
    private static final int NO_PROOF=0, INDEX=1, RANGE=2, WHOLE=3, CHAIN=4, STREAM_CHAIN=5, MOUNTED_TURN=7, END_PAIR=8;
    String replyEvidence(){
        String playback="Playback: last="+playbackEvent+" turn="+playbackTurn+" positionThousandthsPercent="+playbackPosition+
                " elapsedMs="+playbackElapsed+" lastUnconfirmedExit="+lastEarlyExit+" exitTurn="+earlyTurn+
                " exitPositionThousandthsPercent="+earlyPosition+" exitElapsedMs="+earlyElapsed+" disappearances="+disappearanceCount+" sub100Closes="+lowCloseCount+" lastSub100CloseTurn="+lowCloseTurn+
                " lastSub100ClosePosition="+lowClosePosition+" lastSub100CloseMs="+lowCloseElapsed+" unreadRun="+unreadRun+"\n";
        if(!sentPreviously)return playback;
        String ownership=playback+"Turn ownership: tailOutgoingSeen="+tailOutgoingSeen+" earlyOverlap="+earlyOverlap+
                " replyGrew="+replyGrew+" idleSameGrown="+idleSameGrown+
                " chainConflict="+chainConflict+" conflictReason="+conflictReason+" candidateProof="+candidateProof+" readProof="+readProof+"\n"+
                (lastEndPairTurn>0?"Ruling 4: read with end-pair proof 8 on turn "+lastEndPairTurn+".\n":"");
        if((step!=Step.REPLY && step!=Step.HANDOFF) || !checkedReply)return ownership;
        return "Last idle reply check: rowsBefore="+rowsBefore+" atEndBefore="+atEndBefore+" rowsNow="+observedRows+" diagnosticStage="+diagnosticStage+
                " generationSeen="+sawGeneration+" steps="+scrolls+" atEnd="+observedEnd+
                " unseenToolbar="+observedToolbar+" candidateRowIndex="+observedIndex+
                " previousTailPresent="+(boundary!=null)+" rangeStart="+observedRangeStart+
                " rangeEnd="+observedRangeEnd+" rangeCount="+observedRangeCount+" sameListAtSend="+observedSameList+
                " searchGate="+searchGate+" forwardRefused="+scrollRejected+" candidateLast="+observedLast+
                " candidateReply="+observedReply+"\n"+ownership;
    }
    void scrolled(android.view.accessibility.AccessibilityEvent event){
        if(step!=Step.REPLY || event.getEventTime()<sentAt || event.getEventTime()<lastRangeTime)return;
        AccessibilityNodeInfo source=event.getSource();
        if(source==null || source.getWindowId()!=reader.callWindow() || !NativeScreen.safe(source))return;
        // Only ranges from the actual outer collection can be used by newToolbar.
        if(source.getCollectionInfo()==null)return;
        rangeList=source;lastRangeTime=event.getEventTime();
        rangeStart=event.getFromIndex();rangeEnd=event.getToIndex();rangeCount=event.getItemCount();
    }
    private final boolean fromHome;
    private static final long REPLY_LIMIT=120_000L, PLAYER_LIMIT=15*60_000L;
    enum Step {OPEN, SETUP, LISTEN, RETRY, DRAFT, REPLY, HANDOFF, RESUME, BOX_WAIT, PLAYER, CLOSE}
    private final Reader reader;
    private Step step=Step.OPEN;
    private final int pauseSeconds;
    private final StringBuilder confirmed=new StringBuilder();
    private String provisional="";
    private boolean speechPrepared,awaitingResult;
    private long lastEnd,sendAfter,retryAt,until,stableSince,lastMove,unverifiedSince;
    private final HashSet<AccessibilityNodeInfo> prior=new HashSet<>();
    private final HashSet<AccessibilityNodeInfo> mountedBefore=new HashSet<>();
    private AccessibilityNodeInfo candidate,candidateRow;
    private int settlingProof;
    private boolean baselineComplete;
    private int lastEndPairTurn;
    private NativeScreen.PlayerLocation location;
    private boolean sawPause;
    private int position;
    private byte[] dictated;
    NativeCall(Reader reader,boolean fromHome){
        this.reader=reader;this.fromHome=fromHome;
        pauseSeconds=Home.pauseSeconds(reader.prefs());until=now()+(fromHome?ARRIVAL_LIMIT:12_000);
    }
    private long now(){return SystemClock.elapsedRealtime();}
    String failure(){
        switch(step){
            case OPEN:return fromHome?WAIT_OVER:BOX;
            case SETUP:return SpeechText.get(reader,R.array.speech_setup);
            case DRAFT:return SEND;
            case REPLY:return REPLY;
            case HANDOFF:return MANUAL;
            case PLAYER:case CLOSE:return PLAYER;
            default:return BOX;
        }
    }
    private void enter(Step next,long limit,String status){step=next;until=now()+limit;reader.stage(status);}
    private void listen(NativeScreen s){
        NativeScreen.require(s.writable(),BOX);
        NativeScreen.Node tail=s.visibleReplyTail();
        if(tail!=null){
            previousTail=tail.info;previousList=s.list.info;previousCount=s.rows();
        }
        mountedBefore.clear();
        s.rememberMountedRows(mountedBefore);
        prior.clear();s.newest(prior,true);
        candidate=null;location=null;position=-1;
        clearWords();
        step=Step.LISTEN;reader.stage("Opening microphone");
        reader.speech.listen();
    }
    boolean collecting(){return step==Step.LISTEN || step==Step.RETRY;}
    boolean listening(){return step==Step.LISTEN;}
    void ready(){speechPrepared=true;}
    void resumeAfterChoice(){
        if(step==Step.SETUP){until=now()+15_000;ready();}
        else micRetry(0);
    }
    long nextPollDelay(boolean wasCollecting){
        if(wasCollecting && step==Step.DRAFT)return 0;
        long remaining=sendAfter-now();
        if(collecting() && confirmed.length()>0 && !awaitingResult && remaining>0)return Math.min(250,remaining);
        return 250;
    }
    private void clearWords(){
        for(int i=0;i<confirmed.length();i++)confirmed.setCharAt(i,(char)0);
        confirmed.setLength(0);provisional="";lastEnd=sendAfter=0;awaitingResult=false;
    }
    void began(){if(listening()){awaitingResult=true;lastEnd=0;}}
    void partial(String words){if(listening() && !words.isEmpty()){awaitingResult=true;provisional=words;}}
    void voiceEnded(){if(listening()){awaitingResult=true;lastEnd=now();}}
    void missed(){
        if(!listening())return;
        provisional="";
        if(confirmed.length()>0 && awaitingResult)sendAfter=(lastEnd==0?now():lastEnd)+pauseSeconds*1000L;
        awaitingResult=false;lastEnd=0;step=Step.RETRY;retryAt=now()+450;
    }
    void heard(String words){
        if(!listening())return;
        if(confirmed.length()>0)confirmed.append(' ');
        confirmed.append(words);provisional="";
        sendAfter=(lastEnd==0?now():lastEnd)+pauseSeconds*1000L;
        awaitingResult=false;lastEnd=0;
        step=Step.RETRY;retryAt=now();
    }
    void micRetry(long delay){
        if(!listening())return;
        missed();retryAt=now()+delay;
    }
    boolean leaveDraft(int id){
        if(!collecting() || !reader.stillInCall() || (confirmed.length()==0 && provisional.isEmpty()))return false;
        NativeScreen s=reader.nativeScreen(id);
        String words=confirmed.toString();
        if(!provisional.isEmpty())words=words.isEmpty()?provisional:words+" "+provisional;
        return s.writable() && reader.stillInCall() && s.put(words);
    }
    void forget(){clearWords();prior.clear();dictated=null;candidate=null;location=null;}
    private void press(NativeScreen.Node n,String failure){
        NativeScreen.require(reader.stillInCall(),LEFT);
        NativeScreen.require(n!=null && n.info.refresh() && NativeScreen.safe(n.info) && n.actionable(),failure);
        NativeScreen.require(n.info.performAction(AccessibilityNodeInfo.ACTION_CLICK),failure);
    }
    private void collect(NativeScreen s){
        if(listening())reader.speech.checkSession();
        if(!reader.active())return;
        NativeScreen.require(s.writable(),BOX);
        if(confirmed.length()>0 && !awaitingResult && now()>=sendAfter){
            reader.speech.releaseMic();
            String words=confirmed.toString();clearWords();
            enter(Step.DRAFT,6000,"Waiting for Send");
            NativeScreen.require(reader.stillInCall(),LEFT);
            NativeScreen.require(s.put(words),BOX);
            dictated=NativeScreen.fingerprint(words);
        }else if(step==Step.RETRY && now()>=retryAt){
            step=Step.LISTEN;reader.speech.listen();
        }
    }
    private void send(NativeScreen s){
        if(s.send==null || !s.send.actionable() || !s.matches(dictated))return;
        NativeScreen fresh=reader.nativeScreen(reader.callWindow());
        if(fresh.send==null || !fresh.send.info.equals(s.send.info) || !fresh.matches(dictated))return;
        fresh.newest(prior,true);
        fresh.rememberMountedRows(mountedBefore);
        baselineComplete=!fresh.unverifiedTree;
        rowsBefore=fresh.rows();atEndBefore=fresh.atEnd();
        NativeScreen.Node tail=fresh.knownTail();
        if(tail==null)tail=fresh.visibleReplyTail();
        boundary=tail!=null?tail.info:null;
        if(boundary==null && fresh.list!=null && fresh.list.info.equals(previousList) &&
                previousCount==rowsBefore && fresh.containsRow(previousTail))boundary=previousTail;
        // An empty first chat may replace a populated one-row suggestions collection.
        boolean allowReplacement=!sentPreviously && rowsBefore==1 && prior.isEmpty();
        messageList=fresh.list!=null && (fresh.hasMessagePair() || fresh.visibleRead ||
                (previousCount==rowsBefore && fresh.list.info.equals(previousList)))?fresh.list.info:null;
        outgoing=replyRow=null;
        tailOutgoingSeen=earlyOverlap=earlyOnly=chainConflict=replyGrew=idleSameGrown=false;
        chainReply=firstAdjacentReply=null;conflictReason="none";
        sampledList=sampledRow=grownList=grownRow=null;
        rowProof=candidateProof=readProof=NO_PROOF;
        previousTail=previousList=null;
        rangeList=null;sentAt=SystemClock.uptimeMillis();lastRangeTime=sentAt;
        listBefore=fresh.list==null?null:fresh.list.info;
        if(fresh.list==null)rowsBefore=freshBaselineRequired?-1:0;
        searchList=listBefore!=null && !allowReplacement && (sentPreviously || fresh.list.body || !prior.isEmpty() || boundary!=null)
                ?listBefore:null;
        searchGate="sent";
        idleSince=0;checkedReply=false;scrolls=0;searchAfter=0;sawGeneration=false;scrollRejected=false;dictated=null;
        enter(Step.REPLY,REPLY_LIMIT,"Waiting for the finished reply");
        press(fresh.send,SEND);sentPreviously=true;reader.nextTurn();
        if(needsBoundarySample())reader.startBoundarySamples();
    }
    boolean needsBoundarySample(){
        return step==Step.REPLY && !tailOutgoingSeen && boundary!=null && listBefore!=null &&
                atEndBefore && SystemClock.uptimeMillis()-sentAt<1500;
    }
    // A short observation-only clock. The ordinary reply clock still owns all waits and actions.
    void sampleBoundary(){
        if(!reader.stillInCall())return;
        AccessibilityNodeInfo next=NativeScreen.outgoingBeside(listBefore,boundary,rowsBefore,reader.callWindow());
        if(next!=null){
            outgoing=next;searchList=listBefore;tailOutgoingSeen=earlyOverlap=earlyOnly=true;
        }
    }
    // Compare structure only. Growth can also come from an older row reflowing.
    private void observeSize(NativeScreen s){
        NativeScreen.Node row=s.lastRow();
        if(!s.streaming() || s.unverifiedTree || !s.isReply(row) || !row.info.isVisibleToUser()){
            sampledList=sampledRow=null;return;
        }
        android.graphics.Rect bounds=new android.graphics.Rect();
        row.info.getBoundsInScreen(bounds);
        if(bounds.isEmpty()){sampledList=sampledRow=null;return;}
        if(s.list.info.equals(sampledList) && row.info.equals(sampledRow) &&
                bounds.width()==sampledWidth && bounds.height()>sampledHeight){
            grownList=s.list.info;grownRow=row.info;replyGrew=true;
        }
        sampledRow=row.info;sampledList=s.list.info;sampledHeight=bounds.height();sampledWidth=bounds.width();
    }
    private boolean replyIdle(NativeScreen s){
        observeSize(s);
        observeRows(s);
        if(s.streaming()){     diagnosticStage="Generation detected";     sawGeneration=true;
            sawGeneration=true;
            until=now()+REPLY_LIMIT;
            candidate=null;searchAfter=idleSince=0;
            return false;
        }
        if(!s.finishedGenerating()){candidate=null;searchAfter=idleSince=0;return false;}
        diagnosticStage="Generation finished";
        if(idleSince==0){idleSince=now();idleDeadline=idleSince+IDLE_HANDOFF;}
        return true;
    }
    // Carry evidence across overlapping viewports. Either edge can be witnessed
    // alone; the previous reply, outgoing message and new reply need never co-mount.
    private void observeRows(NativeScreen s){
        if(s.list==null || s.unverifiedTree || s.rows()<=rowsBefore || rowsBefore<0 ||
                (searchList!=null && !searchList.equals(s.list.info))){
            return;
        }
        if(s.hasMessagePair())messageList=s.list.info;
        if(listBefore!=null && !s.list.info.equals(listBefore))boundary=null;
        if(boundary!=null){
            NativeScreen.Node after=s.rowAfter(boundary);
            if(s.isOutgoing(after) && (outgoing==null || outgoing.equals(after.info))){outgoing=after.info;tailOutgoingSeen=true;earlyOnly=false;}
            if(!s.containsRow(boundary))boundary=null;
        }
        NativeScreen.Node next=s.rowAfter(outgoing);
        // Sibling order can survive a rebind to an older body. A chain may never switch replies.
        boolean adjacentReply=s.isReply(next);
        if(adjacentReply){
            if(firstAdjacentReply==null)firstAdjacentReply=next.info;
            else if(!firstAdjacentReply.equals(next.info)){
                chainConflict=true;conflictReason="differentReplyAfterOutgoing";
            }
        }
        if(adjacentReply && s.rows()-rowsBefore==2){
            if(!chainConflict && (!earlyOnly || s.streaming() || chainReply!=null)){
                chainReply=replyRow=next.info;
                rowProof=earlyOnly?STREAM_CHAIN:CHAIN;
            }
        }
        if(chainConflict && (rowProof==CHAIN || rowProof==STREAM_CHAIN))replyRow=null;
        // Virtualization can unmount either link. Compare identities when they return.
        if(rowProof==WHOLE && !s.containsRow(replyRow))replyRow=null;
        if(s.entireExchangeVisible()){replyRow=s.lastRow().info;rowProof=WHOLE;}
        if(replyRow!=null || outgoing!=null)searchList=s.list.info;
    }
    private NativeScreen.Node newToolbar(NativeScreen s){
        NativeScreen.Node read=s.newest(prior,false);
        checkedReply=true;observedRows=s.rows();observedEnd=s.atEnd();
        observedToolbar=read!=null;observedIndex=read==null?-1:s.rowOf(read);
        observedSameList=s.list!=null && s.list.info.equals(listBefore);
        NativeScreen.Node row=read==null?null:s.outerRow(read);
        observedLast=row!=null && row==s.lastRow();
        observedReply=s.isReply(row);
        idleSameGrown=row!=null && observedReply && s.list.info.equals(grownList) && row.info.equals(grownRow);
        candidateProof=NO_PROOF;
        boolean ranged=s.list!=null && s.list.info.equals(rangeList);
        observedRangeStart=ranged?rangeStart:-1;observedRangeEnd=ranged?rangeEnd:-1;
        observedRangeCount=ranged?rangeCount:-1;
        if(read==null || s.unverifiedTree || s.list==null || rowsBefore<0 || observedRows<=rowsBefore)return null;
        if(searchList!=null && !s.list.info.equals(searchList))return null;
        if(freshBaselineRequired && (listBefore==null || !observedSameList))return null;
        if(listBefore!=null && !observedSameList && !sawGeneration)return null;
        if(observedIndex>=0){
            if(observedIndex<rowsBefore || observedIndex>=observedRows)return null;
            candidateProof=INDEX;return read;
        }
        if(observedSameList && s.mountedTurnTail(row,rowsBefore)){
            candidateProof=MOUNTED_TURN;return read;
        }
        if(!observedEnd || !observedLast || !observedReply || !row.info.isVisibleToUser())return null;
        if(s.rangeEndsOn(row,observedRangeStart,observedRangeEnd,observedRangeCount))candidateProof=RANGE;
        else if(row.info.equals(replyRow))candidateProof=rowProof;
        else if(baselineComplete && atEndBefore && observedSameList && sawGeneration && observedRows-rowsBefore==2
                && !mountedBefore.contains(row.info) && s.outgoingBeforeTail())candidateProof=END_PAIR;
        return candidateProof==NO_PROOF?null:read;
    }
    private void seek(NativeScreen s){
        if(!sawGeneration){searchGate="noGeneration";return;}
        if(s.unidentifiedRead){searchGate="partialToolbar";return;}
        if(scrollRejected){searchGate="forwardRefused";return;}
        if(s.list==null || s.rows()<0){searchGate="noUniqueList";return;}
        if(searchList!=null && !searchList.equals(s.list.info)){searchGate="listChanged";return;}
        if(s.atEnd() || !s.list.info.isScrollable()){
            searchGate=s.visibleRead?"waitingForOwnedToolbar":"noForward";
            return;
        }
        if(searchAfter==0)searchAfter=now()+(scrolls==0?FIRST_STEP_WAIT:SETTLE);
        if(now()<searchAfter){searchGate=scrolls==0?"firstWait":"settle";return;}
        NativeScreen fresh=reader.nativeScreen(reader.callWindow());
        if(!replyIdle(fresh)){searchGate="composerBusy";return;}
        if(newToolbar(fresh)!=null || fresh.unidentifiedRead){searchGate="toolbarChanged";return;}
        if(fresh.list==null || !fresh.list.info.equals(s.list.info) ||
                (searchList!=null && !fresh.list.info.equals(searchList))){searchGate="listChanged";return;}
        if(fresh.atEnd()){searchGate="noForward";return;}
        if(rowsBefore<0 || fresh.rows()<=rowsBefore){searchGate="noGrowth";return;}
        if(!fresh.list.info.equals(messageList) && !fresh.visibleRead){searchGate="messageListUnproved";return;}
        if(scrolls>=SCROLL_LIMIT){searchGate="stepLimit";return;}
        searchGate="scrollTarget";
        if(fresh.scrollables>1){searchGate="severalScrollAreas";handoff(fresh);return;}
        NativeScreen.Node list=fresh.scrollTarget();
        if(list==null)return;
        if(!reader.stillInCall() || !list.info.refresh() || !NativeScreen.safe(list.info)
                || !list.info.isVisibleToUser() || !list.info.isEnabled() || !list.info.isScrollable()
                || !list.info.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)){
            searchGate="forwardRecheck";return;
        }
        rangeList=null;lastRangeTime=SystemClock.uptimeMillis();
        if(list.info.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)){
            scrolls++;searchList=list.info;searchAfter=now()+SETTLE;searchGate="stepped";
            idleDeadline=Math.max(idleDeadline,now()+3500+(SCROLL_LIMIT-scrolls)*1500L);
        }else{scrollRejected=true;searchGate="forwardRefused";}
    }
    private void read(NativeScreen s){
        boolean idle=replyIdle(s);
        if(!idle && now()>=until){searchGate="replyTimeout";handoff(s);return;}
        if(!idle){searchGate="composerBusy";return;}
        NativeScreen.Node newest=newToolbar(s);
        if(newest==null){
            candidate=null;
            seek(s);
            if(step==Step.REPLY && idleSince!=0 && now()>=idleDeadline && !"toolbarChanged".equals(searchGate)
                    && !"firstWait".equals(searchGate) && !"settle".equals(searchGate))
                handoff(s);
            return;
        }
        searchGate="stabilizingToolbar";
        AccessibilityNodeInfo rowId=s.outerRow(newest).info;
        if(!newest.info.equals(candidate) || !rowId.equals(candidateRow) || candidateProof!=settlingProof){
            candidate=newest.info;candidateRow=rowId;settlingProof=candidateProof;stableSince=now();return;
        }
        if(now()-stableSince<SETTLE)return;
        NativeScreen fresh=reader.nativeScreen(reader.callWindow());
        NativeScreen.Node target=replyIdle(fresh)?newToolbar(fresh):null;
        if(target==null || !target.info.equals(candidate) || !candidateRow.equals(fresh.outerRow(target).info)
                || candidateProof!=settlingProof){
            candidate=null;
            return;
        }
        enter(Step.PLAYER,15_000,"Waiting for ChatGPT’s audio player");
        NativeScreen.Node row=fresh.outerRow(target);
        int index=fresh.rowOf(target);
        if(row!=null && (index<0 || index==fresh.rows()-1)){
            previousList=fresh.list.info;previousTail=row.info;previousCount=fresh.rows();
        }
        press(target,REPLY);readProof=candidateProof;
        if(readProof==END_PAIR)lastEndPairTurn=reader.turnNumber();
        playbackTurn=reader.turnNumber();playbackEvent="readPressed";playbackPosition=-1;playbackElapsed=0;
    }
    private final HashSet<AccessibilityNodeInfo> otherButtons=new HashSet<>();
    private boolean manualDown,manualSelected;
    private long manualDownAt;
    boolean handingBack(){return step==Step.HANDOFF;}
    private void handoff(NativeScreen screen){
        enter(Step.HANDOFF,HANDOFF_LIMIT,MANUAL);
        manualDown=manualSelected=false;
        reader.showManualPrompt();
        if(screen!=null)reader.offerManualTap(screen,otherButtons);
    }
    void manualDown(long time){
        if(manualSelected || now()>=until || !reader.stillInCall())return;
        manualDown=true;manualDownAt=time;
    }
    void manualClicked(android.view.accessibility.AccessibilityEvent event){
        if(!manualDown || manualSelected || now()>=until || event.getEventTime()<manualDownAt ||
                event.getEventTime()-manualDownAt>2000 || event.getWindowId()!=reader.callWindow()
                || !reader.stillInCall())return;
        if(otherButtons.contains(event.getSource())){manualDown=false;return;}
        manualSelected=true;until=now()+HANDOFF_LIMIT;
        reader.waitForManualPlayer();
    }
    private void clearTail(){
        previousList=previousTail=boundary=null;previousCount=-1;freshBaselineRequired=true;
    }
    private void unread(){
        clearTail();otherButtons.clear();
        if(++unreadRun>=3)throw new NativeScreen.Refusal(UNREAD);
        step=Step.RESUME;reader.showRecovery("One reply went unread. Listening again when the box is ready.");
        reader.unreadCue();cueUntil=now()+220;
    }
    private void boxWait(String message){
        if(reader.speech!=null)reader.speech.releaseMic();
        clearWords();dictated=null;clearTail();
        step=Step.BOX_WAIT;reader.showRecovery(message);
    }
    boolean recovering(){return step==Step.RESUME || step==Step.BOX_WAIT;}
    boolean recover(String reason){
        if(handingBack() && MANUAL.equals(reason)){reader.coverManualReads();return true;}
        if(REPLY.equals(reason) && (step==Step.REPLY || (step==Step.PLAYER && location==null))){
            handoff(null);return true;
        }
        if(PLAYER.equals(reason) && (step==Step.PLAYER || step==Step.CLOSE)){
            if(location==null){handoff(null);return true;}
            playbackEvent="playerTimedOut";boxWait("Finish or close the player to keep talking.");return true;
        }
        if((BOX.equals(reason) || SEND.equals(reason)) && step!=Step.OPEN && (step!=Step.SETUP || speechPrepared)){
            if(step==Step.REPLY){handoff(null);return true;}
            if(!recovering())boxWait("Check your draft and leave the message box empty to keep talking.");
            return true;
        }
        return false;
    }
    private void player(NativeScreen s){
        if(s.incompletePlayer || s.bar==null){
            if(location!=null){
                if(!s.incompletePlayer && !location.stillHasClose(s)){
                    playbackElapsed=now()-playerSince;playbackEvent="playerDisappeared";
                    disappearanceCount++;
                    if(position!=100_000){
                        lastEarlyExit="disappearedWithoutConfirmedEnd";earlyTurn=playbackTurn;
                        earlyPosition=position;earlyElapsed=playbackElapsed;
                    }
                    listen(s);
                }
                else reader.stage("Waiting for the player to close");
            }
            return;
        }
        if(location==null){
            sawPause=false;lastMove=playerSince=now();playbackTurn=reader.turnNumber();
            playbackEvent="playerSeen";playbackPosition=-1;playbackElapsed=0;
            unreadRun=0;freshBaselineRequired=false;
            enter(Step.PLAYER,PLAYER_LIMIT,Reader.READING);
        }else reader.stage(Reader.READING);
        location=new NativeScreen.PlayerLocation(s);
        if(position!=s.percent){position=s.percent;lastMove=now();until=now()+PLAYER_LIMIT;}
        playbackPosition=position;playbackElapsed=now()-playerSince;
        if(s.pausedControl)sawPause=true;
        boolean ended=sawPause && s.playControl && position>=0 && now()-lastMove>=1800;
        if(position!=100_000 && !ended)return;
        NativeScreen fresh=reader.nativeScreen(reader.callWindow());
        if(fresh.incompletePlayer || fresh.close==null || !s.close.info.equals(fresh.close.info) ||
                fresh.percent!=position || (position!=100_000 && !fresh.playControl))return;
        enter(Step.CLOSE,6000,"Closing the finished player");
        press(fresh.close,PLAYER);
        playbackEvent=position==100_000?"closedAt100":"closedAfterPauseToPlay";
        if(position!=100_000){
            lowCloseCount++;lowCloseTurn=playbackTurn;lowClosePosition=position;lowCloseElapsed=playbackElapsed;
            lastEarlyExit=playbackEvent;earlyTurn=playbackTurn;earlyPosition=position;earlyElapsed=playbackElapsed;
        }
    }
    void tick(int window){
        if(handingBack() && now()>=until)unread();
        if(!collecting() && !recovering() && !handingBack() && step!=Step.REPLY && now()>=until)throw new NativeScreen.Refusal(failure());
        if(step==Step.OPEN && (window<0 || reader.microphone==null || reader.frontForStop(window)==null))return;
        NativeScreen s;
        try{s=reader.nativeScreen(step==Step.OPEN?window:reader.callWindow());}
        catch(NativeScreen.StaleTree e){if(step!=Step.OPEN || !fromHome)incomplete(step==Step.SETUP && speechPrepared?BOX:failure());return;}
        catch(NativeScreen.Refusal e){
            if(step==Step.OPEN && fromHome)return;
            if(!BOX.equals(e.getMessage()))throw e;
            incomplete(BOX);return;
        }
        switch(step){
            case OPEN:
                if(!s.writable() || s.bar!=null)return;
                reader.attachWindow(window);enter(Step.SETUP,15_000,"Checking on-device speech");
                reader.openNativeSpeech();break;
            case SETUP:if(speechPrepared)listen(s);break;
            case LISTEN:case RETRY:collect(s);break;
            case BOX_WAIT:case RESUME:
                if(now()>=cueUntil && !s.unverifiedTree && s.finishedGenerating() && !s.streaming() && s.writable()
                        && (location==null || !location.stillHasClose(s))){
                    reader.showCallAgain();listen(s);
                }
                break;
            case DRAFT:send(s);break;
            case REPLY:read(s);break;
            case HANDOFF:
                if(manualDown && manualSelected && !s.unverifiedTree && s.bar!=null && !s.incompletePlayer){
                    clearTail();reader.showCallAgain();otherButtons.clear();player(s);
                }else if(!manualSelected){
                    if(s.bar!=null){reader.coverManualReads();break;}
                    reader.offerManualTap(s,otherButtons);
                }
                break;
            case PLAYER:player(s);break;
            case CLOSE:if(s.bar==null && !location.stillHasClose(s))listen(s);break;
        }
        unverifiedSince=0;
    }
    void incomplete(String reason){
        if(step==Step.REPLY)candidate=null;
        if(recovering())return;
        if(handingBack()){
            reader.coverManualReads();
            if(!manualDown)otherButtons.clear();
            return;
        }
        if(unverifiedSince==0)unverifiedSince=now();
        if(now()-unverifiedSince>=2000)throw new NativeScreen.Refusal(reason);
    }
    void endPlayback(int id){
        if(step!=Step.PLAYER || id<0)return;
        NativeScreen s=reader.nativeScreen(id);
        if(!s.incompletePlayer && s.close!=null && s.close.actionable() && reader.frontForStop(id)!=null)
            s.close.info.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
