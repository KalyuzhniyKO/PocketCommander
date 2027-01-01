package com.pocketcommander.mobile;

import java.util.EnumSet;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileStandardInformation;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2CreateOptions;

/** Read-only positional SMB requests, never a read-ahead input stream. */
final class SmbTextReader {
    static TextDocument.Candidate read(DiskShare share,String path,BooleanSupplier cancelled)throws Exception{
        if(cancelled.getAsBoolean())throw new TextDocument.Failure(TextDocument.Kind.CANCELLED);
        try(File file=share.openFile(path,EnumSet.of(AccessMask.GENERIC_READ),EnumSet.noneOf(FileAttributes.class),
            SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE))){
            if(cancelled.getAsBoolean())throw new TextDocument.Failure(TextDocument.Kind.CANCELLED);
            long before=file.getFileInformation(FileStandardInformation.class).getEndOfFile();
            if(before<0)throw new TextDocument.Failure(TextDocument.Kind.CHANGED);
            if(before>TextDocument.MAX_BYTES)throw new TextDocument.Failure(TextDocument.Kind.TOO_LARGE);
            byte[] data=TextDocument.read((buffer,offset,destination,count)->{
                int n=file.read(buffer,offset,destination,count);
                // SMB servers can return a successful zero-length response at EOF.
                // Accept only when the open handle's initial length agrees, not midstream.
                if(n==0&&offset==before)return -1;
                if(n==0)throw new TextDocument.Failure(TextDocument.Kind.CHANGED);
                return n;
            },cancelled);
            try{
                if(cancelled.getAsBoolean())throw new TextDocument.Failure(TextDocument.Kind.CANCELLED);
                long after=file.getFileInformation(FileStandardInformation.class).getEndOfFile();
                if(cancelled.getAsBoolean())throw new TextDocument.Failure(TextDocument.Kind.CANCELLED);
                if(after>TextDocument.MAX_BYTES)throw new TextDocument.Failure(TextDocument.Kind.TOO_LARGE);
                if(data.length!=before||after!=before)throw new TextDocument.Failure(TextDocument.Kind.CHANGED);
                return TextDocument.decode(data);
            }finally{Arrays.fill(data,(byte)0);}
        }
    }
}
