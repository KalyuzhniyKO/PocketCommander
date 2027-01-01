"""Count Windows-visible disks via the built-in Storage module.

Get-Disk reports OS-visible Disk objects, not all hardware (e.g. dynamic
disks are excluded); neither capacity usage nor mounted volume count is
inferred. No identifiers other than number and size leave the subprocess.
"""
import json
import os
from pathlib import Path
import platform
import subprocess
import threading
import time

TTL = 60
TIMEOUT = 8
MAX_DISKS = 256
MAX_OUTPUT = 32768
COMMAND = (
    "$ErrorActionPreference='Stop'; $ProgressPreference='SilentlyContinue'; "
    "$rows=@(Get-Disk | Select-Object -First 257 -Property Number,Size); "
    "ConvertTo-Json -InputObject $rows -Compress"
)

def parse_count(raw):
    if not isinstance(raw, bytes) or len(raw)>MAX_OUTPUT:
        return None
    try:
        rows=json.loads(raw.decode("utf-8-sig"))
    except (ValueError, UnicodeError, RecursionError):
        return None
    if not isinstance(rows,list) or len(rows)>MAX_DISKS:
        return None
    seen=set()
    for row in rows:
        if not isinstance(row,dict) or set(row)!={"Number","Size"}:
            return None
        number,size=row["Number"],row["Size"]
        if type(number) is not int or not 0<=number<2**32 or number in seen:
            return None
        if type(size) is not int or not 0<size<2**64:
            return None
        seen.add(number)
    return len(seen)

def query_count(run=subprocess.run):
    system32=Path(os.environ.get("SystemRoot",r"C:\Windows"))/"System32"
    exe=system32/"WindowsPowerShell"/"v1.0"/"powershell.exe"
    try:
        result=run([str(exe),"-NoProfile","-NoLogo","-NonInteractive","-Command",COMMAND],
                   stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                   shell=False,timeout=TIMEOUT,check=False,
                   creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
        return parse_count(result.stdout) if result.returncode==0 else None
    except (OSError, subprocess.SubprocessError):
        return None

class WindowsDiskInventory:
    """At most one background query; status never waits for PowerShell."""
    def __init__(self, collector=query_count, clock=time.monotonic, operating_system=platform.system):
        self.collector = collector
        self.clock = clock
        self.operating_system = operating_system
        self.lock = threading.Lock()
        self.running = False
        self.value = None
        self.next_query = 0

    def _refresh(self):
        try:
            result=self.collector()
        except Exception:
            result=None
        with self.lock:
            self.value=result
            self.next_query=self.clock()+TTL
            self.running=False

    def get(self):
        if self.operating_system()!="Windows":
            return None
        with self.lock:
            if self.clock()>=self.next_query and not self.running:
                self.running=True
                self.value=None # stale/unknown rather than overstating hardware count
                threading.Thread(target=self._refresh,daemon=True).start()
            return self.value

inventory=WindowsDiskInventory()
