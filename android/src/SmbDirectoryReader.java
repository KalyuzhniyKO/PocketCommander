package com.pocketcommander.mobile;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.Directory;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import java.io.IOException;
import java.util.EnumSet;
final class SmbDirectoryReader{
    static SmbDirectoryLimit.Result<FileIdBothDirectoryInformation> list(DiskShare share,String path)throws IOException{
        try(Directory d=share.openDirectory(path,EnumSet.of(AccessMask.FILE_LIST_DIRECTORY,AccessMask.FILE_READ_ATTRIBUTES,AccessMask.FILE_READ_EA),null,SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,null)){
            return SmbDirectoryLimit.collect(d.iterator(),f->SmbHistory.validShare(f.getFileName()));
        }
    }
}
