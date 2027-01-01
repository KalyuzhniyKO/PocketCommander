"""Bounded mounted-filesystem metrics; not a physical disk inventory."""
import os
import platform
import re
import threading
import time
import psutil

MAX_VOLUMES = 32
MAX_CANDIDATES = 256
CACHE_SECONDS = 10
STALE_SECONDS = 30
FIRST_WAIT = 0.35
LOCAL_FS = {"ntfs", "refs", "fat", "fat16", "fat32", "exfat", "vfat", "msdos",
            "ext2", "ext3", "ext4", "xfs", "btrfs", "f2fs", "jfs", "reiserfs",
            "zfs", "ufs", "apfs", "hfs", "hfsplus", "fuseblk", "bcachefs"}

def eligible(part, system):
    device, mount, fs = part.device, part.mountpoint, part.fstype.lower()
    if not mount or len(mount) > 256 or any(ord(c) < 32 for c in mount):
        return False
    if fs not in LOCAL_FS:
        return False
    if system == "Windows":
        # psutil may include mapped shares or CD-ROM, even when all=False.
        opts = set(part.opts.lower().split(","))
        return bool(re.fullmatch(r"[A-Za-z]:\\", mount)) and bool(opts & {"fixed", "removable"}) and not bool(opts & {"remote", "cdrom", "ramdisk"})
    if not mount.startswith("/") or mount in ("/boot", "/boot/efi") or mount.startswith(("/boot/efi/", "/run/credentials/")):
        return False
    if system == "Darwin":
        return device.startswith("/dev/disk") and (not mount.startswith("/System/Volumes/") or mount == "/System/Volumes/Data")
    # Exclude block-device images, optical devices, and network mounts. ZFS
    # datasets are not /dev paths and have their own quota-aware usage.
    return fs == "zfs" or (device.startswith("/dev/") and not re.match(r"/dev/(loop|ram|zram|sr|fd)\d",device))

def identity(part, system):
    if system == "Windows":
        # Native volume GUID deduplicates multiple drive-letter aliases where
        # possible. No network lookups; only accepted local roots get here.
        try:
            import ctypes
            buf = ctypes.create_unicode_buffer(1024)
            if ctypes.windll.kernel32.GetVolumeNameForVolumeMountPointW(part.mountpoint, buf, len(buf)):
                return buf.value.casefold()
        except (OSError, AttributeError):
            pass
        return part.device.casefold().rstrip("\\/")
    return os.path.realpath(part.device) if part.device.startswith("/dev/") else part.device

def collect(system=None, partitions=None, usage=None, identify=None):
    system = system or platform.system()
    partitions = partitions or psutil.disk_partitions
    usage = usage or psutil.disk_usage
    identify = identify or identity
    try:
        parts = partitions(all=False)
    except (OSError, RuntimeError, psutil.Error):
        return [], True
    # Root then shortest path; aliases for the same filesystem do not
    # produce extra bars. At most 256 candidates and 32 successful values.
    partial = len(parts) > MAX_CANDIDATES
    parts = sorted(parts[:MAX_CANDIDATES], key=lambda p: (p.mountpoint.count("/"), len(p.mountpoint), p.mountpoint.casefold()))
    seen, rows = set(), []
    for p in parts:
        if not eligible(p, system):
            continue
        try:
            key = identify(p, system)
            if key in seen:
                continue
            if len(rows) >= MAX_VOLUMES:
                partial = True
                break
            disk = usage(p.mountpoint)
            used, total = int(disk.used), int(disk.total)
            if total <= 0 or used < 0 or used > total or total >= 2**63:
                partial = True
                continue
        except (OSError, RuntimeError, ValueError, psutil.Error):
            partial = True
            continue
        seen.add(key)
        label = p.mountpoint[:2].upper() if system == "Windows" else p.mountpoint
        rows.append({"mount":label,"used":used,"total":total})
    return sorted(rows,key=lambda x:x["mount"].casefold()), partial

class DiskSnapshot:
    """One daemon worker only; slow/removable filesystems cannot stall status."""
    def __init__(self, collector=collect):
        self.collector = collector
        self.lock = threading.Lock()
        self.event = threading.Event()
        self.running = False
        self.after = 0.0
        self.value = None
        self.stamp = 0.0

    def _refresh(self):
        try:
            value = self.collector()
        except Exception:
            value = ([], True)
        with self.lock:
            self.value, self.stamp = value, time.monotonic()
            self.after = self.stamp + CACHE_SECONDS
            self.running = False
            self.event.set()

    def get(self):
        with self.lock:
            now = time.monotonic()
            if now >= self.after and not self.running:
                self.running = True
                self.event.clear()
                threading.Thread(target=self._refresh, daemon=True).start()
            first = self.value is None
        if first:
            self.event.wait(FIRST_WAIT)
        with self.lock:
            if self.value is None or time.monotonic() - self.stamp > STALE_SECONDS:
                return [], True
            rows, partial = self.value
            return rows, partial

snapshot = DiskSnapshot()
