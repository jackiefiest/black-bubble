package app.blackbubble.reader;

import android.content.res.Resources;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;

/** One traversal while ending a verified call. Conversation and draft values stay unread. */
final class ScreenDescription {
    private static final String[] LABELS = {
        NativeScreen.SCROLL_TO_BOTTOM, "Expand message editor", "Read aloud", "Read Aloud", "Read aloud again", "Start reading aloud", "Stop reading aloud",
        "Pause reading aloud", "Resume reading aloud", "Stop read aloud", "Stop Read Aloud",
        "Pause", "Resume", "Play", "Pause playback", "Resume playback", "Stop playback",
        "Play audio", "Pause audio", "Resume audio", "Stop audio", "Stop", "Close",
        "Copy", "Copy response", "Copy text", "Good response", "Bad response",
        "Send Message", "Attachment", "Dictation", "Start a voice conversation", "Navigation menu", "New chat", "Edit Menu", "More actions", "Audio playback position", "Send", "Send message", "Send prompt", "Message", "Message ChatGPT", "Ask anything",
        "Voice mode", "Start voice mode", "Start Voice Mode", "Dictate", "Dictate message",
        "Stop generating", "Stop streaming", "Stop response", "More", "More options",
        "Open menu", "Open sidebar", "Back", "Navigate up", "Edit", "Share", "Retry",
        "Upgrade", "Upgrade plan", "Subscribe", "Subscription", "Manage subscription"
    };
    private static String controlName(CharSequence description, String id, Resources target) {
        if (description == null || description.length() == 0) return "-";
        if (description.length() <= 48) {
            for (String label : LABELS) if (label.contentEquals(description)) return label;
            // Some views have a matching packaged label. Resolve only static, plain
            // string resources tied to this verified view ID. Never echo a runtime value.
            if (id.startsWith(Target.APP + ":id/")) {
                String entry = id.substring(id.indexOf('/') + 1);
                for (String key : new String[] {entry, entry + "_content_description",
                        entry + "_description", "content_description_" + entry}) {
                    int rid = target.getIdentifier(key, "string", Target.APP);
                    if (rid == 0) continue;
                    CharSequence defined = target.getText(rid);
                    if (defined.length() == description.length() && defined.length() <= 48
                            && defined.toString().matches("[^\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+")
                            && defined.toString().contentEquals(description)) return defined.toString();
                }
            }
        }
        return "[withheld]";
    }
    // Keep only the nearest described level in this control's own subtree. The
    // stack visits siblings in Android's accessibility order. Stop at nested controls.
    private static final class Name {
        int depth = Integer.MAX_VALUE;
        boolean overflow;
        final ArrayList<String> pieces = new ArrayList<>();
        int length;
        void offer(CharSequence value, int distance) {
            if (value == null || value.length() == 0 || distance > 8 || distance > depth) return;
            if (distance < depth) {
                pieces.clear();
                length = 0;
                overflow = false;
                depth = distance;
            }
            if (overflow) return;
            int separator = pieces.isEmpty() ? 0 : 1;
            if (value.length() > 48 - length - separator) { overflow = true; return; }
            length += value.length() + separator;
            pieces.add(value.toString());
        }
        String display(String id, Resources target) {
            if (overflow) return "[withheld]";
            if (pieces.isEmpty()) return "-";
            return controlName(String.join(" ", pieces), id, target);
        }
    }
    private static final class Row {
        final Name name = new Name();
        boolean statePresent;
        final int depth;
        final String id;
        final boolean sensitive;
        boolean button;
        String prefix, suffix;
        AccessibilityNodeInfo stopLabelNode;
        Row stopOwner;
        Row(int depth, String id, boolean sensitive) {
            this.depth = depth;
            this.id = id;
            this.sensitive = sensitive;
        }
    }
    private static String className(CharSequence name) {
        if (name == null) return "-";
        // Android permits virtual nodes to supply arbitrary strings even as their class.
        for (String known : CUSTOM_CLASSES) if (known.contentEquals(name)) return known;
        if (name.length() > 150) return "[withheld]";
        String type = name.toString();
        if (type.startsWith("android.widget.") || type.startsWith("android.view.") ||
                type.startsWith("android.webkit.") || type.startsWith("android.app.")) {
            try {
                Class<?> c = Class.forName(type, false, View.class.getClassLoader());
                if (View.class.isAssignableFrom(c) || c == android.app.Dialog.class) return c.getName();
            } catch (ClassNotFoundException | LinkageError ignored) {}
        }
        return "[withheld]";
    }
    private static final String[] CUSTOM_CLASSES = {
        "androidx.recyclerview.widget.RecyclerView", "androidx.compose.ui.platform.ComposeView",
        "androidx.compose.ui.platform.AndroidComposeView", "androidx.viewpager.widget.ViewPager",
        "androidx.viewpager2.widget.ViewPager2", "androidx.drawerlayout.widget.DrawerLayout"
    };
    private static String viewId(String name, Resources target) {
        if (name == null) return "-";
        if (name.length() > 240) return "[withheld]";
        // A runtime test tag can contain a title or a message. Emit only an actual
        // resource name from Android or the already authenticated target package.
        boolean platform = name.startsWith("android:id/");
        if (!platform && !name.startsWith(Target.APP + ":id/")) return "[withheld]";
        Resources resources = platform ? Resources.getSystem() : target;
        int id = resources.getIdentifier(name, null, null);
        if (id == 0) return "[withheld]";
        String declared = resources.getResourceName(id);
        return declared.equals(name) ? declared : "[withheld]";
    }
    interface Foreground { boolean stillHere(); }
    private static final class Frame {
        final AccessibilityNodeInfo node;
        final boolean privateField;
        boolean omitValues, inCollection;
        Row owner;
        int next;
        Frame(AccessibilityNodeInfo node, boolean parentPrivate) {
            this.node = node;
            privateField = parentPrivate || node.isPassword() ||
                (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive());
        }
    }
    static String read(AccessibilityNodeInfo root,int window,Resources target,Foreground foreground) {
        ArrayDeque<Frame> stack = new ArrayDeque<>();
        int count = 0, collections = 0, editors = 0;
        boolean conversationShape = true;
        ArrayList<Row> rows = new ArrayList<>();
        int deepest = 0;
        long expires = SystemClock.elapsedRealtime() + 5000;
        check(root, window);
        stack.push(new Frame(root, false));
        while (!stack.isEmpty()) {
            if (SystemClock.elapsedRealtime() > expires || !foreground.stillHere())
                throw new IllegalStateException();
            Frame frame = stack.peek();
            AccessibilityNodeInfo n = frame.node;
            if (frame.next == 0) {
                if (++count > 10000) throw new IllegalStateException();
                int depth = stack.size() - 1;
                deepest = Math.max(deepest, depth);
                String id = viewId(n.getViewIdResourceName(), target);
                Row row = new Row(depth, id, frame.privateField);
                rows.add(row);
                StringBuilder lines = new StringBuilder();
                lines.append("depth=").append(depth).append(" class=").append(className(n.getClassName()))
                    .append(" id=").append(id)
                    .append(" clickable=").append(n.isClickable()).append(" editable=").append(n.isEditable())
                    .append(" scrollable=").append(n.isScrollable()).append(" focused=").append(n.isFocused())
                    .append(" selected=").append(n.isSelected()).append(" enabled=").append(n.isEnabled());
                lines.append(" checkable=").append(n.isCheckable()).append(" checked=");
                if (frame.privateField) lines.append("[protected]");
                else lines.append(n.isChecked());
                boolean control = n.isClickable() || n.isEditable();
                // Eligible exterior descendants can provide the nearest button label.
                if (!frame.inCollection && n.getCollectionInfo()!=null) {
                    collections++;
                    conversationShape &= n.getCollectionInfo().getColumnCount()==1;
                }
                if (n.getCollectionInfo()!=null) frame.inCollection = true;
                if (frame.inCollection || n.isEditable()) frame.omitValues = true;
                if (control) frame.owner = row;
                if (n.isEditable()) {
                    editors++;
                    conversationShape &= "android.widget.EditText".equals(n.getClassName())
                            && !frame.inCollection;
                }
                // When landmarks are missing, even a clickable description may be a message.
                // Defer all value getters until the extent of the collection is established.
                if (!frame.omitValues && !frame.privateField && frame.owner!=null
                        && !"android.widget.TextView".equals(n.getClassName())) {
                    row.stopLabelNode = n;
                    row.stopOwner = frame.owner;
                }
                if (frame.owner != null && "android.widget.Button".contentEquals(
                        n.getClassName() == null ? "" : n.getClassName())) frame.owner.button = true;
                row.prefix = lines.toString();
                lines.setLength(0);
                lines.append(" textLength=");
                if (frame.privateField) lines.append("[protected]");
                else lines.append("[unread]");
                AccessibilityNodeInfo.CollectionInfo c = n.getCollectionInfo();
                if (c != null) lines.append(" rows=").append(c.getRowCount()).append(" columns=").append(c.getColumnCount());
                AccessibilityNodeInfo.CollectionItemInfo item = n.getCollectionItemInfo();
                if (item != null) lines.append(" rowIndex=").append(item.getRowIndex());
                row.suffix = lines.append('\n').toString();
            }
            if (frame.next == n.getChildCount()) stack.pop();
            else {
                AccessibilityNodeInfo child = n.getChild(frame.next++, 0);
                check(child, window);
                Frame next = new Frame(child, frame.privateField);
                next.inCollection = frame.inCollection;
                next.omitValues = frame.omitValues;
                next.owner = frame.owner;
                stack.push(next);
            }
        }
        if (!foreground.stillHere()) throw new IllegalStateException();
        if (collections==1 && editors==1 && conversationShape) {
            for (Row row:rows) {
                if (row.stopLabelNode==null || !row.stopOwner.button) continue;
                if (SystemClock.elapsedRealtime()>expires) throw new IllegalStateException();
                AccessibilityNodeInfo n=row.stopLabelNode;
                CharSequence label=n.getContentDescription();
                CharSequence state=n.getStateDescription();
                int distance=row.depth-row.stopOwner.depth;
                row.stopOwner.name.offer(label,distance);
                if(state!=null && state.length()>0 && distance<=8)row.stopOwner.statePresent=true;
                if (label!=null) row.prefix+=" descLength="+label.length();
                if (state!=null) row.prefix+=" stateDescLength="+state.length();
            }
        }
        String result=render(rows,target,count,deepest);
        if(SystemClock.elapsedRealtime()>expires || !foreground.stillHere())throw new IllegalStateException();
        return result;
    }
    private static String render(ArrayList<Row> rows,Resources target,int count,int deepest){
        LinkedHashSet<String> controls = new LinkedHashSet<>();
        StringBuilder lines = new StringBuilder();
        for (Row row : rows) {
            String name = row.sensitive ? "[protected]" : row.name.display(row.id, target);
            if (!"-".equals(name) && !"[withheld]".equals(name) && !"[protected]".equals(name))
                controls.add(name);
            lines.append(row.prefix);
            if (row.button) lines.append(" role=button");
            lines.append(" control=").append(name);
            if (row.statePresent)
                lines.append(" stateDescription=").append(row.sensitive ? "[protected]"
                        : "[withheld]");
            lines.append(row.suffix);
        }
        return "Include button names: OFF (verified names only) · call stop: verified control names only; conversation values unread"
            + "\nNodes=" + count + " deepest=" + deepest + " (root=0)\nControls: "
            + (controls.isEmpty() ? "none named" : String.join(", ", controls)) + "\n" + lines;
    }
    private static void check(AccessibilityNodeInfo n, int window) {
        if (n == null || n.getWindowId() != window || !Target.APP.contentEquals(
                n.getPackageName() == null ? "" : n.getPackageName())) throw new IllegalStateException();
    }
}
