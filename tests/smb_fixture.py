"""Optional independent SMB2 loopback fixture. Test-only dependency: impacket==0.13.0.
Run from a disposable working folder. Never bind to a user network interface.
"""
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from impacket.smbserver import SimpleSMBServer, SRVSServer
from impacket import smb3structs as smb2
from impacket.nt_errors import STATUS_ACCESS_DENIED
from impacket.ntlm import compute_lmhash, compute_nthash
from impacket.dcerpc.v5.srvs import NetrShareEnumResponse
from impacket.dcerpc.v5.ndr import NULL

if len(sys.argv)>2 and sys.argv[2]=='denied':
    def deny_enum(self,data):
        r=NetrShareEnumResponse()
        r['InfoStruct']['Level']=1
        r['InfoStruct']['ShareInfo']['tag']=1
        r['InfoStruct']['ShareInfo']['Level1']['EntriesRead']=0
        r['InfoStruct']['ShareInfo']['Level1']['Buffer']=NULL
        r['TotalEntries']=0;r['ResumeHandle']=0;r['ErrorCode']=5
        return r
    SRVSServer.NetrShareEnum=deny_enum

with TemporaryDirectory(dir='.') as tmp:
    Path(tmp,'fixture.txt').write_text('synthetic file\n')
    texts=Path(tmp,'text-fixtures');texts.mkdir()
    (texts/'utf8.txt').write_bytes(('synthetic line 1\n'+'QA text \u041a\u0438\u0457\u0432\n') .encode('utf-8'))
    (texts/'utf16.txt').write_bytes('synthetic UTF16 \u0416'.encode('utf-16'))
    (texts/'empty.txt').write_bytes(b'')
    (texts/'limit.txt').write_bytes(b'x'*(1024*1024))
    (texts/'oversize.txt').write_bytes(b'x'*(1024*1024+5))
    (texts/'binary.txt').write_bytes(b'PK\x03\x04synthetic')
    s=SimpleSMBServer(listenAddress='127.0.0.1',listenPort=int(sys.argv[1]));s.setSMB2Support(True);s.setLogFile('')
    s.addCredential('fixture',1000,compute_lmhash('fixture!').hex(),compute_nthash('fixture!').hex())
    s.addShare('DATA',tmp,'Synthetic data',readOnly='yes');s.addShare('ARCHIVE$',tmp,'Synthetic hidden data',readOnly='yes')
    s.addShare('DENIED',tmp,'Synthetic denied share',readOnly='yes')
    server=s.getServer()
    def deny_tree(conn_id,smb_server,packet):
        request=smb2.SMB2TreeConnect(packet['Data'])
        name=packet.getData()[request['PathOffset']:][:request['PathLength']].decode('utf-16le')
        if name.rsplit('\\',1)[-1].upper()=='DENIED':return [smb2.SMB2Error()],None,STATUS_ACCESS_DENIED
        return original(conn_id,smb_server,packet)
    original=server.hookSmb2Command(smb2.SMB2_TREE_CONNECT,deny_tree)
    s.start()
