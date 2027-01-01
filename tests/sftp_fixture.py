"""Synthetic read-only SSH/SFTP fixture (Paramiko 4.0.0), loopback only, no user files/passwords.
Run in a disposable directory. Public fingerprint/counters only; no private host key on disk.
"""
import base64
import hashlib
import hmac
import io
import json
import os
import posixpath
import socket
import stat
import sys
import threading
import time
from pathlib import Path

import paramiko
from cryptography.hazmat.primitives.asymmetric import ed25519
from cryptography.hazmat.primitives import serialization

port=int(sys.argv[1])
meta=Path(sys.argv[2])
mode=sys.argv[3] if len(sys.argv)>3 else 'rsa'
if mode=='ed25519':
    k=ed25519.Ed25519PrivateKey.generate()
    pem=k.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.OpenSSH,serialization.NoEncryption()).decode('ascii')
    key=paramiko.Ed25519Key(file_obj=io.StringIO(pem))
else:key=paramiko.RSAKey.generate(2048)
other=paramiko.RSAKey.generate(2048)
pin='SHA256:'+base64.b64encode(hashlib.sha256(key.asbytes()).digest()).decode().rstrip('=')
lock=threading.Lock()
stats=dict(pin=pin,other=base64.b64encode(other.asbytes()).decode(),none=0,password=0,write=0,shell=0,slow=0,oversize_open=0)
def update(k=None):
    with lock:
        if k:stats[k]+=1
        temporary=meta.with_suffix('.tmp')
        temporary.write_text(json.dumps(stats))
        os.replace(temporary,meta)
update()

class Server(paramiko.ServerInterface):
    def check_auth_none(self, username):
        update('none')
        return paramiko.AUTH_FAILED
    def get_allowed_auths(self, username):return 'password'
    def check_auth_password(self, username, password):
        update('password')
        if hmac.compare_digest(username,'fixture') and hmac.compare_digest(password,'fixture-only'):
            return paramiko.AUTH_SUCCESSFUL
        return paramiko.AUTH_FAILED
    def check_channel_request(self, kind, chanid):
        return paramiko.OPEN_SUCCEEDED if kind=='session' else paramiko.OPEN_FAILED_ADMINISTRATIVELY_PROHIBITED
    def check_channel_exec_request(self, channel, command):update('shell');return False
    def check_channel_shell_request(self, channel):update('shell');return False

FILES={
    '/home/readme.txt':'Synthetic SFTP text\nQA Київ 😀\n'.encode(),
    '/home/utf16.txt':'Synthetic UTF-16 Ж'.encode('utf-16'),
    '/home/cp1251.txt':'Привіт'.encode('cp1251'),
    '/home/empty.txt':b'',
    '/home/limit.txt':b'x'*(1024*1024),
    '/home/oversize.txt':b'x'*(1024*1024+5),
    '/home/binary.txt':b'PK\x03\x04synthetic',
    '/home/a*?.txt':b'literal wildcard file',
    '/home/back\\slash.txt':b'literal backslash file',
    '/home/київ.txt':b'unicode name',
}
DIRS={'/','/home','/home/many','/home/denied','/home/sub*?','/home/slow'}
LINKS={'/home/link.txt'}
for i in range(750):FILES[f'/home/many/file-{i:04}.txt']=b'entry'
FILES['/home/sub*?/nested.txt']=b'nested literal directory'
def normalize(path):
    if path in ('.',''):return '/home'
    return posixpath.normpath(path if path.startswith('/') else '/home/'+path)
def attrs(path):
    attr=paramiko.SFTPAttributes();attr.filename=posixpath.basename(path);attr.st_mtime=1_800_000_000;attr.st_atime=attr.st_mtime
    if path in DIRS:attr.st_mode=stat.S_IFDIR|0o555;attr.st_size=0
    elif path in LINKS:attr.st_mode=stat.S_IFLNK|0o777;attr.st_size=13
    elif path in FILES:attr.st_mode=stat.S_IFREG|0o444;attr.st_size=len(FILES[path])
    else:return paramiko.SFTP_NO_SUCH_FILE
    return attr

class Fixture(paramiko.SFTPServerInterface):
    def canonicalize(self,path):return normalize(path)
    def lstat(self,path):return attrs(normalize(path))
    def stat(self,path):return attrs(normalize(path))
    def list_folder(self,path):
        path=normalize(path)
        if path=='/home/denied':return paramiko.SFTP_PERMISSION_DENIED
        if path=='/home/slow':update('slow');time.sleep(3)
        if path not in DIRS:return paramiko.SFTP_NO_SUCH_FILE
        return [attrs(p) for p in sorted(DIRS|set(FILES)|LINKS) if p!=path and posixpath.dirname(p)==path]
    def open(self,path,flags,attr):
        path=normalize(path)
        if flags&(os.O_WRONLY|os.O_RDWR|os.O_CREAT|os.O_TRUNC|os.O_APPEND):
            update('write');return paramiko.SFTP_PERMISSION_DENIED
        if path not in FILES:return paramiko.SFTP_NO_SUCH_FILE
        if path=='/home/oversize.txt':update('oversize_open')
        handle=paramiko.SFTPHandle(flags);handle.readfile=io.BytesIO(FILES[path]);return handle
    def remove(self,*args):update('write');return paramiko.SFTP_PERMISSION_DENIED
    def rename(self,*args):update('write');return paramiko.SFTP_PERMISSION_DENIED
    def mkdir(self,*args):update('write');return paramiko.SFTP_PERMISSION_DENIED
    def rmdir(self,*args):update('write');return paramiko.SFTP_PERMISSION_DENIED
    def chattr(self,*args):update('write');return paramiko.SFTP_PERMISSION_DENIED

def handle(sock):
    transport=None
    try:
        transport=paramiko.Transport(sock,strict_kex=mode!='legacy')
        transport.add_server_key(key)
        transport.set_subsystem_handler('sftp',paramiko.SFTPServer,Fixture)
        transport.start_server(server=Server())
        while transport.is_active():time.sleep(.05)
    except (EOFError,OSError,paramiko.SSHException):pass
    finally:
        if transport is not None:transport.close()
        sock.close()

with socket.socket() as server:
    server.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
    server.bind(('127.0.0.1',port));server.listen(8)
    while True:
        client,_=server.accept();threading.Thread(target=handle,args=(client,),daemon=True).start()
