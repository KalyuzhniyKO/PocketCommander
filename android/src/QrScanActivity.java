package com.pocketcommander.mobile;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.*;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Private camera-only QR scanner. No frame storage, gallery, network or external activity. */
public final class QrScanActivity extends LocalizedActivity implements TextureView.SurfaceTextureListener {
    static final String EXTRA_CODE="pairing_qr_code", EXTRA_IP="expected_pair_ip", EXTRA_PORT="expected_pair_port";
    private static final int CAMERA_PERMISSION=91;
    private TextureView preview;
    private TextView status;
    private HandlerThread decoderThread;
    private Handler decoder;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface previewSurface;
    private boolean resumed,opening,permissionAsked,finished;
    private volatile int generation;
    private long lastFrame;
    private Size previewSize;
    private final AtomicBoolean accepted=new AtomicBoolean(false);
    private String expectedIp;
    private int expectedPort;
    @Override public void onCreate(Bundle saved){
        PocketTheme.apply(this);super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        expectedIp=getIntent().getStringExtra(EXTRA_IP);expectedPort=getIntent().getIntExtra(EXTRA_PORT,0);
        if(expectedIp!=null&&(!SmbHistory.validHost(expectedIp)||expectedPort<1024||expectedPort>65535)){finish();return;}
        PocketUi ui=new PocketUi(this);
        LinearLayout root=ui.column();root.setBackgroundColor(ui.palette.BG);root.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(12));
        ui.add(root,ui.heading(getString(R.string.qr_scan),24),0);
        ui.add(root,ui.text(getString(R.string.qr_scan_help),14,ui.palette.MUTED,false),8);
        preview=new TextureView(this);preview.setSurfaceTextureListener(this);preview.setContentDescription(getString(R.string.qr_scan));root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        status=ui.text(getString(R.string.qr_camera_start),14,ui.palette.FG,false);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(root,status,8);
        ui.add(root,ui.button(getString(R.string.qr_manual),PocketUi.Kind.SECONDARY,()->{Intent result=new Intent();if(expectedIp!=null)result.putExtra(EXTRA_IP,expectedIp).putExtra(EXTRA_PORT,expectedPort);setResult(RESULT_FIRST_USER,result);finished=true;finish();}),8);
        ui.add(root,ui.button(getString(R.string.cancel),PocketUi.Kind.QUIET,()->finish()),4);
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);root.setOnApplyWindowInsetsListener((v,insets)->{Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(b.left+ui.dp(16),b.top+ui.dp(12),b.right+ui.dp(16),b.bottom+ui.dp(12));return insets;});}
        setContentView(root);ui.systemBars();if(Build.VERSION.SDK_INT>=30)root.requestApplyInsets();
        decoderThread=new HandlerThread("qr-decoder");decoderThread.start();decoder=new Handler(decoderThread.getLooper());
    }
    @Override protected void onResume(){super.onResume();resumed=true;if(preview!=null)start();}
    @Override protected void onPause(){resumed=false;stop();super.onPause();}
    @Override protected void onDestroy(){stop();if(decoderThread!=null)decoderThread.quitSafely();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==CAMERA_PERMISSION){if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)start();else fail(R.string.qr_camera_denied);}
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface,int w,int h){start();}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture surface,int w,int h){transform();}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface){stop();return true;}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture surface){}
    private void fail(int message){stop();if(status!=null&&!finished)status.setText(getString(message));}
    private void start(){
        if(!resumed||finished||isFinishing()||preview==null||!preview.isAvailable()||opening||camera!=null)return;
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)){fail(R.string.qr_camera_unavailable);return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            if(!permissionAsked){permissionAsked=true;requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_PERMISSION);}
            else status.setText(getString(R.string.qr_camera_denied));return;
        }
        opening=true;int ticket=++generation;
        try{
            CameraManager manager=(CameraManager)getSystemService(CAMERA_SERVICE);
            String selected=null;CameraCharacteristics cc=null;
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics candidate=manager.getCameraCharacteristics(id);
                if(Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(candidate.get(CameraCharacteristics.LENS_FACING))){selected=id;cc=candidate;break;}
            }
            if(selected==null){fail(R.string.qr_camera_unavailable);return;}
            StreamConfigurationMap map=cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if(map==null)throw new IllegalStateException();
            Size analysis=choose(map.getOutputSizes(ImageFormat.YUV_420_888),640,480);
            previewSize=choose(map.getOutputSizes(SurfaceTexture.class),analysis.getWidth(),analysis.getHeight());
            int[] afModes=cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            boolean continuous=false;if(afModes!=null)for(int mode:afModes)if(mode==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)continuous=true;
            final boolean autofocus=continuous;
            reader=ImageReader.newInstance(analysis.getWidth(),analysis.getHeight(),ImageFormat.YUV_420_888,2);
            reader.setOnImageAvailableListener(r->readFrame(r,ticket),decoder);
            preview.getSurfaceTexture().setDefaultBufferSize(previewSize.getWidth(),previewSize.getHeight());
            previewSurface=new Surface(preview.getSurfaceTexture());transform();
            manager.openCamera(selected,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice value){
                    if(ticket!=generation||!resumed||finished){value.close();return;}
                    opening=false;camera=value;configure(ticket,autofocus);
                }
                @Override public void onDisconnected(CameraDevice value){value.close();if(ticket==generation)fail(R.string.qr_camera_unavailable);}
                @Override public void onError(CameraDevice value,int error){value.close();if(ticket==generation)fail(R.string.qr_camera_unavailable);}
            },new Handler(Looper.getMainLooper()));
        }catch(Exception e){fail(R.string.qr_camera_unavailable);}
    }
    private static Size choose(Size[] sizes,int width,int height){
        if(sizes==null||sizes.length==0)throw new IllegalStateException();
        Size best=null;double score=Double.MAX_VALUE;
        for(Size size:sizes){
            int w=size.getWidth(),h=size.getHeight();if(w<320||h<240||w>1920||h>1920)continue;
            double next=Math.abs(Math.log((double)w*h/(width*height)))+4*Math.abs((double)w/h-(double)width/height);
            if(next<score){score=next;best=size;}
        }
        if(best==null)throw new IllegalStateException();return best;
    }
    private void configure(int ticket,boolean autofocus){
        try{
            Surface yuv=reader.getSurface(),display=previewSurface;
            CameraDevice current=camera;
            current.createCaptureSession(Arrays.asList(display,yuv),new CameraCaptureSession.StateCallback(){
                @Override public void onConfigured(CameraCaptureSession value){
                    if(ticket!=generation||!resumed||finished){value.close();return;}
                    session=value;
                    try{
                        CaptureRequest.Builder request=current.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(display);request.addTarget(yuv);
                        if(autofocus)request.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        value.setRepeatingRequest(request.build(),null,new Handler(Looper.getMainLooper()));
                        status.setText(getString(R.string.qr_ready));
                    }catch(Exception e){fail(R.string.qr_camera_unavailable);}
                }
                @Override public void onConfigureFailed(CameraCaptureSession value){value.close();if(ticket==generation)fail(R.string.qr_camera_unavailable);}
            },new Handler(Looper.getMainLooper()));
        }catch(Exception e){fail(R.string.qr_camera_unavailable);}
    }
    private void transform(){
        if(previewSize==null||preview.getWidth()==0||preview.getHeight()==0)return;
        int rotation=getWindowManager().getDefaultDisplay().getRotation();float w=preview.getWidth(),h=preview.getHeight(),cx=w/2,cy=h/2;
        Matrix matrix=new Matrix();RectF view=new RectF(0,0,w,h);
        if(rotation==Surface.ROTATION_90||rotation==Surface.ROTATION_270){
            RectF buffer=new RectF(0,0,previewSize.getHeight(),previewSize.getWidth());
            buffer.offset(cx-buffer.centerX(),cy-buffer.centerY());matrix.setRectToRect(view,buffer,Matrix.ScaleToFit.FILL);
            float scale=Math.max(h/previewSize.getHeight(),w/previewSize.getWidth());matrix.postScale(scale,scale,cx,cy);
            matrix.postRotate(90*(rotation-2),cx,cy);
        }else{
            float bw=previewSize.getHeight(),bh=previewSize.getWidth();
            float scale=Math.min(w/bw,h/bh);matrix.setScale(bw*scale/w,bh*scale/h,cx,cy);
            if(rotation==Surface.ROTATION_180)matrix.postRotate(180,cx,cy);
        }
        preview.setTransform(matrix);
    }
    private void readFrame(ImageReader source,int ticket){
        byte[] y=null;
        try(Image image=source.acquireLatestImage()){
            if(image==null||ticket!=generation||accepted.get())return;
            long time=SystemClock.elapsedRealtime();if(time-lastFrame<130)return;lastFrame=time;
            Rect crop=image.getCropRect();Image.Plane plane=image.getPlanes()[0];y=QrFrame.luminance(plane.getBuffer(),plane.getRowStride(),plane.getPixelStride(),crop.left,crop.top,crop.width(),crop.height());
            String code=QrFrame.decode(y,crop.width(),crop.height());
            if(code==null)return;
            try{PairingCode.parse(code,expectedIp,expectedPort);}
            catch(Exception bad){runOnUiThread(()->{if(ticket==generation)status.setText(getString(R.string.qr_invalid));});return;}
            if(!accepted.compareAndSet(false,true))return;
            runOnUiThread(()->{
                if(ticket!=generation||!resumed||isFinishing()){accepted.set(false);return;}
                finished=true;stop();Intent result=new Intent().putExtra(EXTRA_CODE,code);
                if(expectedIp!=null)result.putExtra(EXTRA_IP,expectedIp).putExtra(EXTRA_PORT,expectedPort);
                setResult(RESULT_OK,result);finish();
            });
        }catch(RuntimeException ignored){}finally{if(y!=null)Arrays.fill(y,(byte)0);}
    }
    private void stop(){
        generation++;opening=false;
        if(session!=null){try{session.close();}catch(RuntimeException ignored){}session=null;}
        if(camera!=null){camera.close();camera=null;}
        if(reader!=null){reader.close();reader=null;}
        if(previewSurface!=null){previewSurface.release();previewSurface=null;}
        accepted.set(false);
    }
}
