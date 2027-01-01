"""Explicit local-only token replacement for a stopped Pocket Agent."""
import contextlib
import json
import os
from pathlib import Path
import secrets
import socket
import stat
import tempfile

class RotationError(Exception):
    pass

def _regular(path):
    st=path.lstat()
    if not stat.S_ISREG(st.st_mode) or st.st_nlink!=1 or getattr(st,"st_file_attributes",0)&0x400:
        raise RotationError("Configuration path must be a regular, unlinked local file.")
    return st

@contextlib.contextmanager
def instance_guard(path):
    """An OS advisory lock, released by the OS even after process termination."""
    lock=path/".agent.lock"
    if lock.exists() or lock.is_symlink():
        _regular(lock)
    flags=os.O_RDWR|os.O_CREAT|getattr(os,"O_NOFOLLOW",0)
    fd=os.open(lock,flags,0o600)
    try:
        if os.name=="nt":
            import msvcrt
            # Byte-range locks can cover a byte beyond EOF.
            os.lseek(fd,0,os.SEEK_SET)
            try: msvcrt.locking(fd,msvcrt.LK_NBLCK,1)
            except OSError as e: raise RotationError("Agent is running or another local operation holds the configuration.") from e
        else:
            import fcntl
            try: fcntl.flock(fd,fcntl.LOCK_EX|fcntl.LOCK_NB)
            except OSError as e: raise RotationError("Agent is running or another local operation holds the configuration.") from e
        yield
    finally:
        os.close(fd)

@contextlib.contextmanager
def stopped_endpoint(config):
    """Detect older agent releases lacking the lock. Never listen or connect."""
    with socket.socket(socket.AF_INET,socket.SOCK_STREAM) as guard:
        if os.name=="nt":
            guard.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1)
        try:guard.bind((config["address"],config["port"]))
        except OSError as e:raise RotationError("Stop the Pocket Agent first, and ensure that its local address and port are available.") from e
        yield

def _windows_dacl(path):
    """Compare DACLs before writing any secret into an empty temp file."""
    import ctypes
    from ctypes import wintypes
    api=ctypes.WinDLL("advapi32",use_last_error=True).GetFileSecurityW
    api.argtypes=[wintypes.LPCWSTR,wintypes.DWORD,wintypes.LPVOID,wintypes.DWORD,ctypes.POINTER(wintypes.DWORD)]
    api.restype=wintypes.BOOL
    needed=wintypes.DWORD()
    if api(str(path),4,None,0,ctypes.byref(needed)) or not 0<needed.value<=65536:
        raise RotationError("Cannot verify configuration file permissions.")
    buf=ctypes.create_string_buffer(needed.value)
    if not api(str(path),4,buf,len(buf),ctypes.byref(needed)):
        raise RotationError("Cannot verify configuration file permissions.")
    return bytes(buf.raw[:needed.value])

def atomic_replace(path, config):
    target=path/"config.json"
    before=_regular(target)
    if os.name!="nt":
        if before.st_uid!=os.geteuid() or before.st_mode&0o077:
            raise RotationError("Configuration permissions are not private; rotation refused.")
    fd,raw=tempfile.mkstemp(prefix=".config-rotate-",dir=path)
    tmp=Path(raw)
    try:
        # The new key is never written to a file with weaker permissions.
        if os.name=="nt":
            after=tmp.stat()
            if _windows_dacl(tmp)!=_windows_dacl(target) or bool(before.st_file_attributes&0x4000)!=bool(after.st_file_attributes&0x4000):
                raise RotationError("Temporary file permissions/encryption differ; rotation refused.")
        else:
            os.fchmod(fd,0o600)
        data=json.dumps(config,separators=(",",":"),ensure_ascii=True).encode("utf-8")
        with os.fdopen(fd,"wb") as f:
            fd=-1
            f.write(data);f.flush();os.fsync(f.fileno())
        current=_regular(target)
        if not os.path.samestat(before,current) or before.st_mtime_ns!=current.st_mtime_ns or before.st_size!=current.st_size:
            raise RotationError("Configuration changed concurrently; rotation refused.")
        os.replace(tmp,target) # same-directory atomic replacement; no backup with old secret
        if os.name!="nt":
            # Best-effort directory durability. Replacement has already happened.
            try:
                dirfd=os.open(path,os.O_RDONLY|getattr(os,"O_DIRECTORY",0))
                try:os.fsync(dirfd)
                finally:os.close(dirfd)
            except OSError: pass
    finally:
        if fd>=0:os.close(fd)
        try:tmp.unlink()
        except FileNotFoundError:pass

def rotate_token(path,validate):
    """Never output a token or pairing payload; preserve all non-token fields."""
    with instance_guard(path):
        target=path/"config.json"
        _regular(target)
        config=json.loads(target.read_text(encoding="utf-8"))
        validate(config,path)
        with stopped_endpoint(config):
            fresh=dict(config)
            fresh["token"]=secrets.token_urlsafe(32)
            if fresh["token"]==config["token"]:
                raise RotationError("Unable to create independent pairing credential.")
            atomic_replace(path,fresh)
