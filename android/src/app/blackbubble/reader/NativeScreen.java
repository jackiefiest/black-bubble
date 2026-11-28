package app.blackbubble.reader;

import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.security.MessageDigest;

/** One foreground snapshot. The editor is the only node whose text the call reads. */
final class NativeScreen {
    static final String SEND="Send Message", VOICE="Start a voice conversation", READ="Read aloud";
    static final String SCROLL_TO_BOTTOM="Scroll to the bottom";
    static final class StaleTree extends RuntimeException {}
    static final class Refusal extends RuntimeException {
        Refusal(String reason){super(reason);}
    }
    static void require(boolean ok,String reason){if(!ok)throw new Refusal(reason);}
    static byte[] fingerprint(CharSequence value){
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(int i=0;i<value.length();i++){char c=value.charAt(i);d.update((byte)(c>>>8));d.update((byte)c);}
            return d.digest();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static boolean safe(AccessibilityNodeInfo n){
        return n!=null && Target.APP.contentEquals(n.getPackageName()) && !n.isPassword()
                && !(Build.VERSION.SDK_INT>=34 && n.isAccessibilityDataSensitive());
    }
    static final class Node {
        final AccessibilityNodeInfo info;
        final Node parent;
        final ArrayList<Node> children=new ArrayList<>();
        boolean button,body,collection,restricted;
        String name;
        Node(AccessibilityNodeInfo info,Node parent){
            this.info=info;this.parent=parent;
            if(parent!=null)parent.children.add(this);
        }
        boolean type(String name){return name.contentEquals(String.valueOf(info.getClassName()));}
        boolean inside(Node group){
            for(Node n=this;n!=null;n=n.parent)if(n==group)return true;
            return false;
        }
        boolean actionable(){return info.isVisibleToUser() && info.isEnabled() && info.isClickable();}
        boolean role(){return button && !body && !restricted && info.isClickable() && !info.isEditable();}
        // Compose labels may sit several levels below a clickable button. Nested buttons
        // and text-bearing branches cannot supply its name. Conflicting labels fail closed.
        String name(){
            if(name==null){name="";if(role())collectName(this,0);}
            return name;
        }
        void collectName(Node n,int depth){
            if(depth>8 || !n.info.isVisibleToUser() || n.info.isEditable() || n.info.getCollectionInfo()!=null
                    || (n!=this && n.info.isClickable()))return;
            CharSequence value=n.info.getContentDescription();
            if(value!=null && value.length()>0){
                String token="";
                for(String known:NAMES)if(known.contentEquals(value)){token=known;break;}
                if(token.isEmpty())token=android.util.Base64.encodeToString(fingerprint(value),android.util.Base64.NO_WRAP);
                name=name.isEmpty() || name.equals(token)?token:"?";
            }
            for(Node child:n.children)collectName(child,depth+1);
        }
    }
    private static final String[] NAMES={SEND,VOICE,READ,"Stop","Stop generating","Stop streaming","Stop response","Copy","Share","More actions","Attachment","Dictation","Close","Pause","Pause audio","Pause playback","Pause reading aloud","Play","Play audio","Resume","Resume audio","Resume playback","Resume reading aloud"};
    private static final String[] TOOLBAR={"Copy",READ,"Share","More actions"};
    final ArrayList<Node> nodes=new ArrayList<>(),controls=new ArrayList<>();
    final int window;
    private final long expires=SystemClock.elapsedRealtime()+4000;
    Node list,box,composer,send,voice,bar,close,playbackButton;
    boolean incompletePlayer,pausedControl,playControl,generating;
    int percent=-1;
    NativeScreen(AccessibilityNodeInfo root,int window){
        this.window=window;
        visit(root,null,null,0,false);
        findComposer();
        findPlayer();
    }
    // Read only structure from the new sibling. Its enclosing list was verified at Send.
    private NativeScreen(AccessibilityNodeInfo row){
        window=row.getWindowId();visit(row,null,null,0,true);
    }
    static AccessibilityNodeInfo outgoingBeside(AccessibilityNodeInfo sentList,AccessibilityNodeInfo tail,int before,int window){
        AccessibilityNodeInfo list=new AccessibilityNodeInfo(sentList);
        if(!list.refresh() || list.getWindowId()!=window || !safe(list) || !list.isVisibleToUser())return null;
        AccessibilityNodeInfo.CollectionInfo count=list.getCollectionInfo();
        if(count==null || count.getColumnCount()!=1 || count.getRowCount()<=before)return null;
        AccessibilityNodeInfo group=list;
        if("android.widget.ScrollView".contentEquals(list.getClassName()) && list.getChildCount()==1){
            AccessibilityNodeInfo child=list.getChild(0,0);
            if(!safe(child) || child.getWindowId()!=window)return null;
            if("android.widget.LinearLayout".contentEquals(child.getClassName()))group=child;
        }
        if(group.getChildCount()>16)return null;
        // Both child references come from this one refreshed parent's ordered child IDs.
        for(int i=1;i<group.getChildCount();i++){
            AccessibilityNodeInfo previous=group.getChild(i-1,0);
            if(!tail.equals(previous))continue;
            if(!safe(previous) || previous.getWindowId()!=window)return null;
            AccessibilityNodeInfo next=group.getChild(i,0);
            if(!safe(next) || next.getWindowId()!=window)return null;
            NativeScreen structure=new NativeScreen(next);
            return !structure.unverifiedTree && structure.isOutgoing(structure.nodes.get(0))?next:null;
        }
        return null;
    }
    private void visit(AccessibilityNodeInfo info,Node parent,Node owner,int depth,boolean inCollection){
        if(info==null || depth>96 || nodes.size()>=3000 || SystemClock.elapsedRealtime()>expires)throw new StaleTree();
        if(info.isScrollable())scrollables++;
        if(info.getWindowId()!=window || !safe(info)){
            unverifiedTree=true;
            if(parent!=null)parent.restricted=true;
            return;
        }
        Node n=new Node(info,parent);nodes.add(n);
        n.collection=inCollection || info.getCollectionInfo()!=null;
        if(info.isEditable() && !n.collection && info.isVisibleToUser()){
            require(box==null && n.type("android.widget.EditText") && info.isEnabled(),NativeCall.BOX);
            box=n;
        }
        if(info.isEditable() || info.isClickable()){owner=n;controls.add(n);}
        if(owner!=null && n.type("android.widget.Button"))owner.button=true;
        n.body=n.type("android.widget.TextView");
        for(int i=0;i<info.getChildCount();i++)visit(info.getChild(i,0),n,owner,depth+1,n.collection);
        if(parent!=null){parent.body|=n.body;parent.restricted|=n.restricted;}
        // A conversation that fits the screen reports its list as not scrollable (her S26, rows=1 and rows=2).
        if(!inCollection && info.getCollectionInfo()!=null && info.isVisibleToUser()
                && info.getCollectionInfo().getColumnCount()==1){
            if(list!=null)ambiguousList=true;
            list=n;
        }
    }
    private boolean ambiguousList,occupied;
    int scrollables;
    boolean unverifiedTree;
    int rows(){return list==null || ambiguousList ? -1 : list.info.getCollectionInfo().getRowCount();}
    boolean atEnd(){
        return !ambiguousList && (list==null || !list.info.getActionList().contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD));
    }
    // Only item metadata owned by the outer list can identify a conversation row.
    private boolean outerBranch(Node n){
        for(Node p=n;p!=list;p=p.parent)
            if(p==null || p.info.getCollectionInfo()!=null)return false;
        return list!=null && !ambiguousList;
    }
    private Node rowGroup(){
        if(list==null || ambiguousList)return null;
        if(list.type("android.widget.ScrollView") && list.children.size()==1 &&
                list.children.get(0).type("android.widget.LinearLayout"))return list.children.get(0);
        return list;
    }
    Node outerRow(Node n){
        Node group=rowGroup();
        if(group==null || !outerBranch(n))return null;
        while(n!=null && n.parent!=group)n=n.parent;
        return n;
    }
    // Classify by text-node placement only. Nested collections and button subtrees
    // cannot provide a message boundary. No value getter belongs in this traversal.
    private static final int OUTGOING=1, REPLY_BODY=2;
    private int messageKind(Node n,boolean clickable){
        if(n.button || n.info.isEditable() || n.restricted || n.info.getCollectionInfo()!=null)return 0;
        clickable|=n.info.isClickable();
        int kind=n.type("android.widget.TextView")?(clickable?OUTGOING:REPLY_BODY):0;
        for(Node child:n.children)kind|=messageKind(child,clickable);
        return kind;
    }
    private boolean fullRowSequence(Node group){
        if(unverifiedTree || rows()<=0 || group.children.size()!=rows())return false;
        for(int i=0;i<group.children.size();i++){
            Node row=group.children.get(i);
            int expected=(i%2==0)?OUTGOING:REPLY_BODY;
            if(messageKind(row,false)!=expected)return false;
            int supplied=rowOf(row);
            if(supplied>=0 && supplied!=i)return false;
        }
        return true;
    }
    Node knownTail(){
        Node group=rowGroup();
        if(group==null || group.children.isEmpty())return null;
        Node last=group.children.get(group.children.size()-1);
        if(rows()>0 && (rowOf(last)==rows()-1 || fullRowSequence(group)))return last;
        return null;
    }
    Node visibleReplyTail(){
        Node last=lastRow();
        if(unverifiedTree || rows()<=0 || !atEnd() || !isReply(last) || !last.info.isVisibleToUser())return null;
        int index=rowOf(last);
        return index<0 || index==rows()-1?last:null;
    }
    void rememberMountedRows(HashSet<AccessibilityNodeInfo> rows){
        Node group=rowGroup();
        if(group!=null)for(Node row:group.children)rows.add(row.info);
    }
    boolean outgoingBeforeTail(){
        Node group=rowGroup();
        if(group==null || group.children.isEmpty())return false;
        if(group.children.size()==1)return true;
        Node previous=group.children.get(group.children.size()-2);
        int index=rowOf(previous);
        return isOutgoing(previous) && (index<0 || index==rows()-2);
    }
    boolean containsRow(AccessibilityNodeInfo identity){
        Node group=rowGroup();
        if(identity!=null && group!=null)for(Node row:group.children)if(row.info.equals(identity))return true;
        return false;
    }
    Node lastRow(){
        Node group=rowGroup();
        return group==null || group.children.isEmpty()?null:group.children.get(group.children.size()-1);
    }
    boolean isReply(Node row){return row!=null && messageKind(row,false)==REPLY_BODY;}
    boolean isOutgoing(Node row){return row!=null && messageKind(row,false)==OUTGOING;}
    Node rowAfter(AccessibilityNodeInfo id){
        Node group=rowGroup();
        if(group!=null && id!=null)for(int i=1;i<group.children.size();i++)
            if(group.children.get(i-1).info.equals(id))return group.children.get(i);
        return null;
    }
    // With every counted sibling mounted, Send's row count gives the outgoing
    // position. Allow plain intermediate rows and an inline link in the final reply.
    boolean mountedTurnTail(Node row,int before){
        Node group=rowGroup();
        if(group==null || unverifiedTree || !atEnd() || before<0 || rows()-before<2
                || group.children.size()!=rows() || row==null || row!=lastRow() || !row.info.isVisibleToUser()
                || !isOutgoing(group.children.get(before)) || (messageKind(row,false)&REPLY_BODY)==0)return false;
        for(int i=before;i<rows();i++){
            Node child=group.children.get(i);
            int index=rowOf(child);
            if(index>=0 && index!=i)return false;
            if(i>before && i<rows()-1 && (messageKind(child,false)&OUTGOING)!=0)return false;
        }
        return true;
    }
    boolean hasMessagePair(){
        Node group=rowGroup();
        if(group==null)return false;
        boolean precedingOutgoing=false;
        for(Node row:group.children){
            if(precedingOutgoing && isReply(row))return true;
            precedingOutgoing=isOutgoing(row);
        }
        return false;
    }
    boolean entireExchangeVisible(){
        Node group=rowGroup();
        return group!=null && rows()>=2 && rows()%2==0 && fullRowSequence(group);
    }
    boolean rangeEndsOn(Node row,int start,int end,int count){
        if(count!=rows() || start<0 || end!=count-1 || start>end || !atEnd() ||
                row!=lastRow() || !isReply(row) || !row.info.isVisibleToUser())return false;
        int visible=0;
        for(Node child:rowGroup().children)if(child.info.isVisibleToUser()){
            if(!isOutgoing(child) && !isReply(child))return false;
            visible++;
        }
        return visible==end-start+1;
    }
    int rowOf(Node n){
        if(!outerBranch(n))return -1;
        for(Node p=n;p!=null && p!=list;p=p.parent){
            AccessibilityNodeInfo.CollectionItemInfo item=p.info.getCollectionItemInfo();
            if(item!=null)return item.getRowIndex();
        }
        return -1;
    }
    boolean streaming(){return generating || stopVisible();}
    private boolean stopVisible(){
        for(Node n:controls){
            // Inspect named external button roles only. Conversation values are private.
            if(n.collection || !n.role() || !n.info.isVisibleToUser())continue;
            String label=n.name();
            if("Stop".equals(label) || "Stop generating".equals(label) ||
                    "Stop streaming".equals(label) || "Stop response".equals(label))return true;
        }
        return false;
    }
    Node scrollTarget(){
        if(unverifiedTree || ambiguousList || list==null || !list.body || !list.info.isScrollable() ||
                !list.info.isEnabled() || list.restricted || list.info.isEditable() || list.info.isClickable() ||
                list.inside(composer) || composer.inside(list) || atEnd())return null;
        if(scrollables>1)return null;
        return list;
    }
    boolean unidentifiedRead,visibleRead;
    private void findComposer(){
        require(box!=null,NativeCall.BOX);
        // Find the smallest group containing the editor followed by Attachment and Dictation.
        // Crossing into a collection, or passing unrelated controls before the editor, ends the search.
        for(Node g=box.parent;g!=null;g=g.parent){
            ArrayList<Node> order=new ArrayList<>();
            for(Node n:controls)if(n.inside(g))order.add(n);
            if(order.isEmpty() || order.get(0)!=box || (list!=null && list.inside(g)))break;
            if(order.size()<3)continue;
            if(!"Attachment".equals(order.get(1).name()))break;
            int dictate=-1;
            for(int i=1;i<order.size();i++){
                Node n=order.get(i);
                if(n.inside(order.get(i-1)) || n.collection)throw new Refusal(NativeCall.BOX);
                if("Dictation".equals(n.name())){
                    require(dictate<0,NativeCall.BOX);dictate=i;
                }
            }
            if(dictate<0)continue;
            require(!g.restricted,NativeCall.BOX);
            composer=g;
            // If the box and Dictation meet before the trailing slot does, the tree
            // cannot prove that slot belongs to this composer.
            int sends=0;
            for(Node n:order)if(SEND.equals(n.name())){sends++;occupied=true;}
            if(dictate+2==order.size()){
                Node last=order.get(dictate+1);
                if(sends==1 && SEND.equals(last.name()))send=last;
                if(sends==0 && VOICE.equals(last.name()))voice=last;
                generating=last.actionable() && ("Stop".equals(last.name()) || "Stop generating".equals(last.name())
                    || "Stop streaming".equals(last.name()) || "Stop response".equals(last.name()));
            }
            return;
        }
        throw new Refusal(NativeCall.BOX);
    }
    private void findPlayer(){
        for(Node slider:nodes){
            if(slider.collection || slider.inside(composer) || !slider.type("android.widget.SeekBar")
                    || !slider.info.isVisibleToUser())continue;
            if(!"Audio playback position".contentEquals(String.valueOf(slider.info.getContentDescription())))continue;
            Node owner=slider;
            while(owner!=null && !owner.info.isClickable())owner=owner.parent;
            if(owner==null || owner.restricted || composer.inside(owner) || (list!=null && list.inside(owner)))continue;
            if(bar!=null){incompletePlayer=true;return;}
            bar=owner;
            int transports=0;
            for(Node n:controls)if(n!=bar && n.inside(bar) && n.role() && n.actionable()){
                if("Close".equals(n.name())){
                    if(close!=null){incompletePlayer=true;return;}
                    close=n;
                }else if(!n.name().isEmpty() && !"?".equals(n.name())){
                    String label=n.name();
                    boolean pause=label.equals("Pause") || label.equals("Pause audio") || label.equals("Pause playback") || label.equals("Pause reading aloud");
                    boolean play=label.equals("Play") || label.equals("Play audio") || label.equals("Resume") || label.equals("Resume audio")
                            || label.equals("Resume playback") || label.equals("Resume reading aloud");
                    if(pause || play){transports++;pausedControl=pause;playControl=play;}
                    playbackButton=n;
                }
            }
            if(transports!=1)pausedControl=playControl=false;
            incompletePlayer=close==null || playbackButton==null;
            CharSequence state=slider.info.getStateDescription();
            if(state!=null && state.length()<=24){
                java.util.regex.Matcher match=PERCENT.matcher(state);
                if(match.matches())percent=new java.math.BigDecimal(match.group(1)).movePointRight(3).intValue();
            }
        }
    }
    private static final java.util.regex.Pattern PERCENT=java.util.regex.Pattern.compile(
        "(100(?:[.]0+)?|[1-9]?[0-9](?:[.][0-9]+)?)[ ]*(?:percent|%)[.]?");
    static final class PlayerLocation {
        final AccessibilityNodeInfo bar,close,parent;
        final int index;
        final HashSet<AccessibilityNodeInfo> neighbors=new HashSet<>();
        PlayerLocation(NativeScreen s){
            bar=s.bar.info;close=s.close.info;
            Node group=s.bar.parent;
            parent=group==null?null:group.info;
            index=group==null?-1:group.children.indexOf(s.bar);
            if(group!=null)for(Node child:group.children)if(child!=s.bar)neighbors.add(child.info);
        }
        boolean stillHasClose(NativeScreen s){
            for(Node n:s.controls){
                if(n.collection || n.inside(s.composer) || !n.role())continue;
                for(Node p=n;p!=null;p=p.parent){
                    boolean same=p.info.equals(bar) || n.info.equals(close);
                    boolean sameSlot=p.parent!=null && p.parent.info.equals(parent) &&
                        p.parent.children.indexOf(p)==index && !neighbors.contains(p.info) && !s.composer.inside(p);
                    if((same || sameSlot) && "Close".equals(n.name()))return true;
                }
            }
            return false;
        }
    }
    boolean empty(){
        CharSequence text=box.info.getText();
        return box.info.isShowingHintText() || text==null || text.length()==0;
    }
    boolean writable(){return !occupied && empty();}
    boolean finishedGenerating(){return voice!=null && voice.actionable() && empty() && bar==null;}
    boolean matches(byte[] draft){
        CharSequence text=box.info.getText();
        return draft!=null && text!=null && !box.info.isShowingHintText() && MessageDigest.isEqual(draft,fingerprint(text));
    }
    boolean put(String words){
        if(!box.info.refresh() || !safe(box.info) || !box.info.isEditable() || !box.info.isVisibleToUser()
                || !box.info.isEnabled() || !writable())return false;
        Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,words);
        return box.info.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
    }
    // Inspect only sibling strips of button roles inside a reply collection. A clickable
    // message, TextView, card, or the list itself is never a source of toolbar labels.
    private boolean toolbar(Node strip){
        if(!outerBranch(strip) || strip.restricted || strip==list || strip.parent==list || !strip.inside(list))return false;
        for(Node p=strip;p!=list;p=p.parent)if(p.type("android.widget.TextView") || p.info.isClickable() || p.info.isLongClickable())return false;
        int count=0;
        for(Node n:strip.children)if(n.role())count++;
        return count>=TOOLBAR.length;
    }
    private boolean onlyButtons(Node strip){
        if(!outerBranch(strip) || strip.children.isEmpty())return false;
        for(Node n:strip.children)if(!n.button || !n.info.isClickable())return false;
        for(Node p=strip;p!=list;p=p.parent)if(p==null || p.type("android.widget.TextView") ||
                p.info.isClickable() || p.info.isLongClickable())return false;
        return true;
    }
    private void rememberBranch(Node node,HashSet<AccessibilityNodeInfo> ids){
        ids.add(node.info);
        for(Node child:node.children)rememberBranch(child,ids);
    }
    // During manual selection the person can see controls the provider has not named.
    // Recognizable non-read buttons can still reject a misplaced click immediately.
    android.graphics.Rect manualControls(HashSet<AccessibilityNodeInfo> other){
        android.graphics.Rect readBounds=new android.graphics.Rect();
        // Only button-role controls inside the message list can be manual read targets.
        for(Node button:controls){
            if(!button.role() || !button.actionable())continue;
            if(button.parent==null)continue;
            if(button.collection && !toolbar(button.parent) && !onlyButtons(button.parent))continue;
            String name=button.name();
            if(button.collection && READ.equals(name)){
                android.graphics.Rect rect=new android.graphics.Rect();
                button.info.getBoundsInScreen(rect);readBounds.union(rect);
            }else if(!name.isEmpty()){
                rememberBranch(button,other);
            }
        }
        return readBounds;
    }
    Node newest(HashSet<AccessibilityNodeInfo> before,boolean remember){
        Node last=null;
        unidentifiedRead=visibleRead=false;
        for(Node strip:nodes){
            if(!toolbar(strip)){

                // A partially mounted strip can already contain Read aloud. Wait for all
                // its siblings before either reading or scrolling again.
                if(list!=null && strip.inside(list) && strip!=list && strip.parent!=list &&
                        onlyButtons(strip) && !strip.restricted && !strip.info.isClickable() && !strip.info.isLongClickable()){
                    for(Node n:strip.children)if(n.role() && n.info.isVisibleToUser() && READ.equals(n.name())){
                        if(remember)before.add(n.info);
                        else if(!before.contains(n.info))unidentifiedRead=true;
                    }
                }
                continue;
            }
            Node read=null;
            int next=0;
            boolean valid=true;
            for(Node n:strip.children)if(n.role()){
                String name=n.name();
                if(READ.equals(name)){
                    if(remember)before.add(n.info);
                    read=n;
                }
                for(String marker:TOOLBAR)if(marker.equals(name)){
                    valid &= next<TOOLBAR.length && marker.equals(TOOLBAR[next]);
                    next++;break;
                }
            }
            if(valid && next==TOOLBAR.length && read!=null && read.actionable())visibleRead=true;
            if(!remember && read!=null && !before.contains(read.info))
            {
                last=valid && next==TOOLBAR.length && read.actionable()?read:null;
                if(last==null)unidentifiedRead=true;
            }
        }
        return last;
    }
}
