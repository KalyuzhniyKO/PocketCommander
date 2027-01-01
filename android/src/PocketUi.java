package com.pocketcommander.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native view design tokens and responsive layout shared by the dashboard and discovery. */
final class PocketUi {
    static final int BG=Color.rgb(12,20,30), CARD=Color.rgb(22,34,48), SURFACE=Color.rgb(30,45,60),
            BORDER=Color.rgb(52,70,86), FG=Color.rgb(238,245,249), MUTED=Color.rgb(167,187,200),
            ACCENT=Color.rgb(101,231,196), INK=Color.rgb(8,35,31), WARNING=Color.rgb(255,209,129),
            DANGER=Color.rgb(255,171,174);
    enum Kind { PRIMARY, SECONDARY, QUIET, DANGER }
    private final Activity owner;
    PocketUi(Activity owner){this.owner=owner;}
    int dp(float n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(owner);l.setOrientation(LinearLayout.VERTICAL);return l;}
    TextView text(String title,int size,int color,boolean bold){
        TextView t=new TextView(owner);t.setText(title);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);
        return t;
    }
    TextView heading(String title,int size){
        TextView t=text(title,size,FG,true);
        if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);
        return t;
    }
    GradientDrawable shape(int fill,int radius,int stroke){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    LinearLayout card(){
        LinearLayout c=column();c.setBackground(shape(CARD,20,BORDER));c.setPadding(dp(16),dp(16),dp(16),dp(16));return c;
    }
    Button button(String title,Kind kind,Runnable r){
        Button b=new Button(owner);b.setText(title);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        int fill=kind==Kind.PRIMARY?ACCENT:kind==Kind.SECONDARY?SURFACE:kind==Kind.DANGER?CARD:Color.TRANSPARENT;
        int fg=kind==Kind.PRIMARY?INK:kind==Kind.DANGER?DANGER:kind==Kind.SECONDARY?FG:ACCENT;
        int stroke=kind==Kind.SECONDARY?BORDER:kind==Kind.DANGER?DANGER:0;
        GradientDrawable content=shape(fill,12,stroke),mask=shape(Color.WHITE,12,0);
        b.setBackgroundTintList(null);b.setBackground(new RippleDrawable(ColorStateList.valueOf(kind==Kind.PRIMARY?0x3008201C:0x3074E9CB),content,mask));
        b.setTextColor(fg);b.setElevation(0);b.setStateListAnimator(null);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setMinWidth(dp(48));b.setMinimumWidth(dp(48));
        b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setOnClickListener(v->r.run());return b;
    }
    void add(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);parent.addView(child,p);
    }
    void row(LinearLayout parent,int gap,View... controls){
        LinearLayout line=new LinearLayout(owner);
        boolean stack=owner.getResources().getConfiguration().screenWidthDp<350||
            owner.getResources().getConfiguration().fontScale>1.25f;
        line.setOrientation(stack?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        for(int i=0;i<controls.length;i++){
            LinearLayout.LayoutParams p=stack?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1);
            if(i>0){if(stack)p.topMargin=dp(8);else p.leftMargin=dp(8);}
            line.addView(controls[i],p);
        }
        add(parent,line,gap);
    }
    /** A single scrollable content column capped on wide windows, respecting Android 15 system insets. */
    LinearLayout page(){
        owner.getWindow().setStatusBarColor(BG);owner.getWindow().setNavigationBarColor(BG);
        owner.getWindow().getDecorView().setSystemUiVisibility(0);
        FrameLayout frame=new FrameLayout(owner);frame.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=30){
            owner.getWindow().setDecorFitsSystemWindows(false);
            frame.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(b.left,b.top,b.right,b.bottom);return insets;
            });
        }
        ScrollView scroll=new ScrollView(owner);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-1,-1);frame.addView(scroll,sp);
        FrameLayout center=new FrameLayout(owner);center.setPadding(dp(16),dp(12),dp(16),dp(24));
        scroll.addView(center,new ScrollView.LayoutParams(-1,-2));
        LinearLayout content=column();int width=owner.getResources().getConfiguration().screenWidthDp;
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width>=760?dp(680):-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        center.addView(content,p);
        owner.setContentView(frame);if(Build.VERSION.SDK_INT>=30)frame.requestApplyInsets();return content;
    }
    void addBadge(LinearLayout parent,String title,int foreground,int gap){
        TextView t=text(title,12,foreground,true);t.setPadding(dp(10),dp(6),dp(10),dp(6));t.setBackground(shape(SURFACE,20,0));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.topMargin=dp(gap);parent.addView(t,p);
    }
}
