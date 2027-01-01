package com.pocketcommander.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Accessible logical network map, built from interactive native views rather than a raster canvas. */
final class NetworkMapView extends LinearLayout {
    private final Activity owner;
    private final PocketUi ui;
    NetworkMapView(Activity owner,PocketUi ui){super(owner);this.owner=owner;this.ui=ui;setOrientation(VERTICAL);}
    void render(NetworkSnapshot snap,boolean searching,Consumer<NetworkSnapshot.Device> select){
        removeAllViews();
        if(snap.link==null){
            LinearLayout card=ui.card();ui.add(card,ui.heading(owner.getString(R.string.map_no_network),18),0);
            ui.add(card,ui.text(owner.getString(R.string.map_no_network_help),14,ui.palette.MUTED,false),8);
            ui.add(this,card,0);return;
        }
        NetworkSnapshot.LocalLink link=snap.link;
        LinearLayout hub=ui.card();
        ui.add(hub,ui.heading(owner.getString(R.string.map_lan),20),0);
        String transport=owner.getString(link.transport==NetworkSnapshot.Transport.WIFI?R.string.map_wifi:R.string.map_ethernet);
        ui.add(hub,ui.text(transport+" · "+link.subnet,16,ui.palette.FG,true),6);
        if(!link.iface.isEmpty())ui.add(hub,ui.text(owner.getString(R.string.map_interface,link.iface),13,ui.palette.MUTED,false),5);
        ui.addBadge(hub,owner.getString(R.string.map_observed_count,snap.devices.size()),ui.palette.ACCENT,10);
        if(snap.capturedAtMillis>0){
            Locale locale=owner.getResources().getConfiguration().getLocales().get(0);
            String time=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,locale).format(new Date(snap.capturedAtMillis));
            ui.add(hub,ui.text(owner.getString(R.string.map_snapshot,time),12,ui.palette.MUTED,false),8);
        }
        ui.add(this,hub,0);
        ui.add(this,ui.text(owner.getString(R.string.map_scope),13,ui.palette.MUTED,false),10);

        ArrayList<View> contextNodes=new ArrayList<>();
        LinearLayout phone=node(R.drawable.map_phone,owner.getString(R.string.map_phone),link.ip+"/"+link.prefix,
            owner.getString(R.string.map_os_source),null,null);contextNodes.add(phone);
        for(String ip:link.gateways){
            NetworkSnapshot.Device observed=snap.find(ip);
            String title=owner.getString(R.string.map_gateway);
            String subtitle=ip;
            if(observed!=null&&!observed.name.isEmpty())subtitle+=" · "+observed.name;
            String info=owner.getString(R.string.map_os_route);
            if(observed!=null)info+="\n"+owner.getString(R.string.map_seen)+" · "+sources(owner,observed);
            contextNodes.add(node(R.drawable.map_gateway,title,subtitle,info,observed,select));
        }
        branches(contextNodes);
        if(link.gateways.isEmpty())ui.add(this,ui.text(owner.getString(R.string.map_gateway)+" · "+owner.getString(R.string.map_unknown_gateway),13,ui.palette.MUTED,false),8);

        ui.add(this,ui.heading(owner.getString(R.string.map_devices),18),20);
        List<NetworkSnapshot.Device> devices=snap.nonGatewayDevices();
        if(devices.isEmpty()){
            LinearLayout empty=ui.card();ui.add(empty,ui.text(owner.getString(searching?R.string.map_searching:R.string.map_none),14,ui.palette.MUTED,false),0);
            ui.add(this,empty,10);return;
        }
        ArrayList<View> nodes=new ArrayList<>();
        for(NetworkSnapshot.Device d:devices){
            String name=d.name.isEmpty()?owner.getString(R.string.discovery_name_missing):d.name;
            String info=owner.getString(R.string.map_seen)+"\n"+sources(owner,d);
            if(d.nameSource!=null)info+="\n"+owner.getString(R.string.discovery_source,source(owner,d.nameSource));
            nodes.add(node(R.drawable.map_pc,name,d.ip,info,d,select));
        }
        branches(nodes);
    }
    private LinearLayout node(int icon,String title,String subtitle,String info,NetworkSnapshot.Device device,Consumer<NetworkSnapshot.Device> select){
        LinearLayout card=ui.card();card.setPadding(ui.dp(12),ui.dp(12),ui.dp(12),ui.dp(12));
        ImageView glyph=new ImageView(owner);glyph.setImageResource(icon);glyph.setImageTintList(ColorStateList.valueOf(ui.palette.ACCENT));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(glyph,new LayoutParams(ui.dp(30),ui.dp(30)));
        ui.add(card,ui.text(title,16,ui.palette.FG,true),8);
        ui.add(card,ui.text(subtitle,14,ui.palette.FG,false),5);
        ui.add(card,ui.text(info,12,ui.palette.MUTED,false),7);
        if(device!=null&&select!=null){
            Button details=ui.button(owner.getString(R.string.map_actions),PocketUi.Kind.QUIET,()->select.accept(device));
            details.setContentDescription(owner.getString(R.string.map_node_actions,title,device.ip));ui.add(card,details,6);
        }
        return card;
    }
    /** The short connector strokes signify membership in the displayed logical group, not routes or physical links. */
    private void branches(List<View> nodes){
        boolean wide=getResources().getConfiguration().screenWidthDp>=380&&getResources().getConfiguration().fontScale<=1.15f;
        int columns=wide?2:1;
        for(int i=0;i<nodes.size();i+=columns){
            LinearLayout row=new LinearLayout(owner);row.setOrientation(HORIZONTAL);row.setGravity(Gravity.TOP);
            int end=Math.min(nodes.size(),i+columns);
            // A small logical membership rail visually joins each pair. It is never a physical route.
            if(end-i==2){
                View rail=new View(owner){
                    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(Canvas canvas){
                        super.onDraw(canvas);paint.setColor(ui.palette.BORDER);paint.setStrokeWidth(ui.dp(2));
                        float left=(getWidth()-ui.dp(8))/4f,right=getWidth()-left,mid=getWidth()/2f,y=getHeight()/2f;
                        canvas.drawLine(mid,0,mid,y,paint);canvas.drawLine(left,y,right,y,paint);
                        canvas.drawLine(left,y,left,getHeight(),paint);canvas.drawLine(right,y,right,getHeight(),paint);
                    }
                };
                rail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LayoutParams railLayout=new LayoutParams(-1,ui.dp(14));railLayout.topMargin=ui.dp(i==0?4:8);addView(rail,railLayout);
            }
            for(int j=i;j<end;j++){
                LinearLayout branch=ui.column();branch.setGravity(Gravity.CENTER_HORIZONTAL);
                View connector=new View(owner);connector.setBackgroundColor(ui.palette.BORDER);connector.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                branch.addView(connector,new LayoutParams(ui.dp(2),ui.dp(13)));
                branch.addView(nodes.get(j),new LayoutParams(-1,-2));
                LayoutParams p=new LayoutParams(0,-2,1);if(j>i)p.leftMargin=ui.dp(8);row.addView(branch,p);
            }
            ui.add(this,row,end-i==2?0:(i==0?4:8));
        }
    }
    static String source(Activity owner,NetworkSnapshot.Source source){
        switch(source){
            case POCKET_AGENT:return "Pocket Agent";
            case SMB_DNS_SD:return "DNS-SD / SMB";
            case WINDOWS_DISCOVERY:return owner.getString(R.string.discovery_wsd);
            case NETBIOS:return "NetBIOS";
            default:throw new AssertionError(source);
        }
    }
    static String sources(Activity owner,NetworkSnapshot.Device device){
        ArrayList<String> names=new ArrayList<>();for(NetworkSnapshot.Source evidence:device.sources)names.add(source(owner,evidence));
        return android.text.TextUtils.join(" · ",names);
    }
}
