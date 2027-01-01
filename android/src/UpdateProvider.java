package com.pocketcommander.mobile;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
public final class UpdateProvider extends ContentProvider{
    static final String AUTH="com.pocketcommander.mobile.update";
    private boolean valid(Uri u){return u!=null&&"content".equals(u.getScheme())&&AUTH.equals(u.getAuthority())&&"/update.apk".equals(u.getPath())&&u.getQuery()==null;}
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return valid(u)?"application/vnd.android.package-archive":null;}
    @Override public Cursor query(Uri u,String[] projection,String selection,String[] args,String sort){
        if(!valid(u))throw new SecurityException();File f=new File(getContext().getFilesDir(),"update.apk");String[] p=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor c=new MatrixCursor(p);Object[] row=new Object[p.length];for(int i=0;i<p.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(p[i]))row[i]="PocketCommander-update.apk";else if(OpenableColumns.SIZE.equals(p[i]))row[i]=f.length();}c.addRow(row);return c;
    }
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!valid(u)||!"r".equals(mode))throw new SecurityException();return ParcelFileDescriptor.open(new File(getContext().getFilesDir(),"update.apk"),ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
