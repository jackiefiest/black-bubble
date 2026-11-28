package app.blackbubble.reader;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.*;

final class Whisper {
    static final int BLACK=0xff050508, VIOLET=0xff7c3aed, LIGHT=0xffa78bfa, INK=0xffc4b5fd;
    private static Typeface italic;
    static int dp(Context c,float size){return Math.round(c.getResources().getDisplayMetrics().density*size);}
    static Typeface face(Context c){
        if(italic==null)italic=Typeface.createFromAsset(c.getAssets(),"CormorantGaramond-Italic.ttf");
        return italic;
    }
    static TextView text(Context c,String words,float size,boolean whisper){
        TextView t=new TextView(c);t.setText(words);t.setGravity(Gravity.CENTER);
        t.setTextSize(size);t.setTextColor(INK);
        if(whisper)t.setTypeface(face(c));
        return t;
    }
    static GradientDrawable shape(Context c,int fill,int line){
        GradientDrawable d=new GradientDrawable();
        d.setColor(fill);d.setStroke(dp(c,1),line);d.setCornerRadius(dp(c,50));return d;
    }
    static Button button(Context c,String words,boolean primary,Runnable action){
        Button b=new Button(c);b.setText(words);b.setAllCaps(false);b.setTextColor(INK);
        b.setTextSize(primary?32:14);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setStateListAnimator(null);
        GradientDrawable bg=shape(c,BLACK,0x55c4b5fd);
        if(primary){
            b.setTypeface(face(c));bg.setColors(new int[]{VIOLET,0xff4c1d95});
            bg.setOrientation(GradientDrawable.Orientation.TL_BR);
        }else b.setLetterSpacing(.08f);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x557c3aed),bg,null));
        b.setPadding(dp(c,primary?32:12),dp(c,primary?6:0),dp(c,primary?32:12),dp(c,primary?6:0));
        b.setOnClickListener(v->action.run());return b;
    }
}
