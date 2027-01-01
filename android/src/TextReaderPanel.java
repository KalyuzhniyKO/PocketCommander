package com.pocketcommander.mobile;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Native read-only document view. Pages bound the amount of text Android lays out at once. */
final class TextReaderPanel extends LinearLayout {
    private final Activity owner;
    private TextDocument.Candidate candidate;
    private TextDocument.Decoded active;
    private final TextView meta,content,pageStatus;
    private final ScrollView scroll;
    private final Button previous,next,legacy;
    private final LinearLayout pager;
    private int page;
    TextReaderPanel(Activity owner,PocketUi ui,String name,TextDocument.Candidate candidate,Runnable onClose){
        super(owner);this.owner=owner;this.candidate=candidate;active=candidate.auto;
        setOrientation(VERTICAL);setSaveEnabled(false);setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        LinearLayout header=new LinearLayout(owner);header.setGravity(Gravity.CENTER_VERTICAL);
        Button close=ui.button(owner.getString(R.string.close),PocketUi.Kind.QUIET,onClose);
        header.addView(close,new LinearLayout.LayoutParams(-2,-2));
        TextView title=ui.heading(name,20);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(0,-2,1);titleParams.leftMargin=ui.dp(8);header.addView(title,titleParams);
        addView(header);
        meta=ui.text("",13,ui.palette.MUTED,false);meta.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(this,meta,4);
        legacy=ui.button(owner.getString(R.string.text_windows1251),PocketUi.Kind.PRIMARY,()->{if(this.candidate!=null&&this.candidate.legacy!=null){active=this.candidate.legacy;page=0;render();}});
        ui.add(this,legacy,8);
        scroll=new ScrollView(owner);scroll.setFillViewport(true);scroll.setBackground(ui.shape(ui.palette.CARD,12,ui.palette.BORDER));scroll.setSaveEnabled(false);
        content=ui.text("",15,ui.palette.FG,false);content.setTypeface(Typeface.MONOSPACE);
        content.setPadding(ui.dp(14),ui.dp(12),ui.dp(14),ui.dp(12));content.setLineSpacing(0,1.12f);
        content.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);content.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        content.setAutoLinkMask(0);content.setLinksClickable(false);content.setTextIsSelectable(false);content.setSaveEnabled(false);content.setFreezesText(false);
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        LinearLayout.LayoutParams body=new LinearLayout.LayoutParams(-1,0,1);body.topMargin=ui.dp(8);addView(scroll,body);
        pager=new LinearLayout(owner);pager.setGravity(Gravity.CENTER_VERTICAL);
        previous=ui.button("‹",PocketUi.Kind.SECONDARY,()->move(-1));previous.setContentDescription(owner.getString(R.string.text_previous_page));
        next=ui.button("›",PocketUi.Kind.SECONDARY,()->move(1));next.setContentDescription(owner.getString(R.string.text_next_page));
        pager.addView(previous,new LinearLayout.LayoutParams(ui.dp(56),-2));
        pageStatus=ui.text("",14,ui.palette.FG,true);pageStatus.setGravity(Gravity.CENTER);pageStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pager.addView(pageStatus,new LinearLayout.LayoutParams(0,-2,1));pager.addView(next,new LinearLayout.LayoutParams(ui.dp(56),-2));ui.add(this,pager,8);
        render();
    }
    private void move(int delta){
        if(active==null)return;
        int target=page+delta;if(target<0||target>=active.pages())return;page=target;render();
    }
    private void render(){
        if(candidate==null)return;
        if(active==null){
            meta.setText(owner.getString(R.string.text_encoding_unknown));legacy.setVisibility(View.VISIBLE);pager.setVisibility(View.GONE);content.setText(owner.getString(R.string.text_encoding_help));return;
        }
        legacy.setVisibility(View.GONE);
        meta.setText(owner.getString(R.string.text_document_meta,active.encoding,candidate.bytes));
        content.setText(active.text.isEmpty()?owner.getString(R.string.text_empty):active.page(page),TextView.BufferType.NORMAL);
        pager.setVisibility(active.pages()>1?View.VISIBLE:View.GONE);
        pageStatus.setText(owner.getString(R.string.text_page,page+1,active.pages()));
        previous.setEnabled(page>0);next.setEnabled(page+1<active.pages());
        scroll.scrollTo(0,0);scroll.post(()->scroll.scrollTo(0,0));
    }
    void clear(){candidate=null;active=null;content.setText("");meta.setText("");pageStatus.setText("");}
}
