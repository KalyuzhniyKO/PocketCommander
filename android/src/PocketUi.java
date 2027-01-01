package com.pocketcommander.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.EditText;
import android.widget.ImageView;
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
    enum Kind { PRIMARY, SECONDARY, QUIET, DANGER }
    private final Activity owner;
    final PocketPalette palette;
    final boolean dark;
    PocketUi(Activity owner){this.owner=owner;dark=PocketTheme.dark(owner);palette=PocketPalette.forDark(dark);}
    int dp(float n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(owner);l.setOrientation(LinearLayout.VERTICAL);return l;}
    TextView text(String title,int size,int color,boolean bold){
        TextView t=new TextView(owner);t.setText(title);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);
        return t;
    }
    TextView heading(String title,int size){
        TextView t=text(title,size,palette.FG,true);
        if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);
        return t;
    }
    GradientDrawable shape(int fill,int radius,int stroke){
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    LinearLayout card(){
        LinearLayout c=column();c.setBackground(shape(palette.CARD,16,palette.BORDER));c.setPadding(dp(16),dp(16),dp(16),dp(16));return c;
    }
    Button button(String title,Kind kind,Runnable r){
        Button b=new Button(owner);b.setText(title);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        int fill=kind==Kind.PRIMARY?palette.ACCENT:kind==Kind.SECONDARY?palette.SURFACE:kind==Kind.DANGER?palette.CARD:Color.TRANSPARENT;
        int fg=kind==Kind.PRIMARY?palette.INK:kind==Kind.DANGER?palette.DANGER:kind==Kind.SECONDARY?palette.FG:palette.ACCENT;
        int stroke=kind==Kind.SECONDARY?palette.BORDER:kind==Kind.DANGER?palette.DANGER:0;
        GradientDrawable content=shape(fill,10,stroke),mask=shape(Color.WHITE,10,0);
        b.setBackgroundTintList(null);b.setBackground(new RippleDrawable(ColorStateList.valueOf(kind==Kind.PRIMARY?(dark?0x30102438:0x30FFFFFF):(dark?0x3091C8FF:0x26125BB4)),content,mask));
        b.setTextColor(fg);b.setElevation(0);b.setStateListAnimator(null);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setMinWidth(dp(48));b.setMinimumWidth(dp(48));
        b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setOnClickListener(v->r.run());return b;
    }
    void input(EditText field){
        StateListDrawable background=new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_focused},shape(palette.SURFACE,10,palette.ACCENT));
        background.addState(new int[]{},shape(palette.SURFACE,10,palette.BORDER));
        field.setBackgroundTintList(null);field.setBackground(background);
        field.setTextColor(palette.FG);field.setHintTextColor(palette.MUTED);
        field.setMinHeight(dp(48));field.setPadding(dp(12),dp(10),dp(12),dp(10));
    }
    ImageView fileIcon(boolean folder){
        ImageView icon=new ImageView(owner);
        int res=owner.getResources().getIdentifier(folder?"pocket_folder":"pocket_file","drawable",owner.getPackageName());
        icon.setImageResource(res==0?(folder?android.R.drawable.ic_menu_agenda:android.R.drawable.ic_menu_save):res);
        icon.setImageTintList(ColorStateList.valueOf(folder?palette.ACCENT:palette.MUTED));
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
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
    void systemBars(){
        try{
            owner.getWindow().setStatusBarColor(palette.BG);owner.getWindow().setNavigationBarColor(palette.BG);
            View decor=owner.getWindow().getDecorView();
            if(decor.isAttachedToWindow())applyBarIcons(decor);
            else decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                @Override public void onViewAttachedToWindow(View v){
                    v.removeOnAttachStateChangeListener(this);applyBarIcons(v);
                }
                @Override public void onViewDetachedFromWindow(View v){}
            });
        }catch(RuntimeException unsupported){
            android.util.Log.w("PocketStartup","Unable to style system bars; keeping theme defaults",unsupported);
        }
    }
    private void applyBarIcons(View decor){
        try{
            if(owner.isFinishing()||owner.isDestroyed())return;
            if(Build.VERSION.SDK_INT>=30){
                int flags=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                android.view.WindowInsetsController controller=decor.getWindowInsetsController();
                if(controller!=null)controller.setSystemBarsAppearance(dark?0:flags,flags);
            }else decor.setSystemUiVisibility(dark?0:(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        }catch(RuntimeException unsupported){
            android.util.Log.w("PocketStartup","System bar icons unavailable; keeping theme defaults",unsupported);
        }
    }
    /** A single scrollable content column capped on wide windows, respecting Android 15 system insets. */
    LinearLayout page(){
        FrameLayout frame=new FrameLayout(owner);frame.setBackgroundColor(palette.BG);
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
        owner.setContentView(frame);systemBars();if(Build.VERSION.SDK_INT>=30)frame.requestApplyInsets();return content;
    }
    void addBadge(LinearLayout parent,String title,int foreground,int gap){
        TextView t=text(title,12,foreground,true);t.setPadding(dp(10),dp(6),dp(10),dp(6));t.setBackground(shape(palette.SURFACE,20,0));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.topMargin=dp(gap);parent.addView(t,p);
    }
}
