package com.pocketcommander.mobile;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
public final class UpdateProvider extends ContentProvider{
    static final String AUTH="com.pocketcommander.mobile.preview.update";
    private String name(Uri u){return u!=null&&"content".equals(u.getScheme())&&AUTH.equals(u.getEncodedAuthority())&&u.getEncodedQuery()==null&&u.getEncodedFragment()==null?UpdateStage.nameFromPath(u.getEncodedPath()):null;}
    private File file(Uri u)throws FileNotFoundException{String n=name(u);if(n==null)throw new SecurityException();try{File f=UpdateStage.file(UpdateStage.dir(getContext().getFilesDir()),n);if(!f.isFile())throw new FileNotFoundException();return f;}catch(IOException e){throw new FileNotFoundException();}}
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return name(u)!=null?"application/vnd.android.package-archive":null;}
    @Override public Cursor query(Uri u,String[] projection,String selection,String[] args,String sort){
        File f;try{f=file(u);}catch(FileNotFoundException e){return null;}String[] p=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor c=new MatrixCursor(p);Object[] row=new Object[p.length];for(int i=0;i<p.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(p[i]))row[i]="PocketCommander-update.apk";else if(OpenableColumns.SIZE.equals(p[i]))row[i]=f.length();}c.addRow(row);return c;
    }
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new SecurityException();return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
