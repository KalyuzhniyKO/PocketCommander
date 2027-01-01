import sys
import unittest
from pathlib import Path
from collections import namedtuple
import threading
import time
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'agent'))
from disk_metrics import collect, DiskSnapshot, MAX_VOLUMES
P=namedtuple("Partition","device mountpoint fstype opts")
U=namedtuple("Usage","used total")
def win(letter,opts="fixed,rw",device=None):
    root=letter+":\\"
    return P(device or root,root,"NTFS",opts)
def scan(parts,system="Windows",usage=lambda _:U(30,100),identify=None):
    return collect(system=system,partitions=lambda **_:parts,usage=usage,identify=identify)
class DiskTests(unittest.TestCase):
    def test_four_local_windows(self):
        rows,partial=scan([win("F","removable,rw"),win("D"),win("C"),win("E")])
        self.assertEqual([r["mount"] for r in rows],["C:","D:","E:","F:"])
        self.assertFalse(partial)
        self.assertEqual(rows[0],dict(mount="C:",used=30,total=100))
    def test_network_and_invalid_skipped(self):
        calls=[]
        rows,partial=scan([win("D","remote,rw"),win("X","cdrom"),win("Y","ramdisk"),win("C")],
                          usage=lambda path:calls.append(path) or U(10,20))
        self.assertEqual(calls,["C:\\"]);self.assertFalse(partial)
    def test_duplicate_and_inaccessible(self):
        def usage(path):
            if path=="D:\\":raise OSError("fixture")
            return U(30,100)
        rows,partial=scan([win("D"),win("C"),win("E"),win("F")],
                          usage=usage,identify=lambda p,s:"same" if p.mountpoint[0] in "CE" else p.device)
        self.assertEqual([r["mount"] for r in rows],["C:","F:"])
        self.assertTrue(partial)
    def test_linux(self):
        rows,partial=scan([P("/dev/sda1","/","ext4","rw"),P("/dev/sda1","/alias","ext4","rw"),
          P("/dev/sdb1","/data","xfs","rw"),P("/dev/loop0","/snap","ext4","ro"),
          P("server:/path","/net","nfs","rw"),P("/dev/sda2","/boot/efi","vfat","rw"),
          P("pool/dataset","/z","zfs","rw")],system="Linux",identify=lambda p,s:p.device)
        self.assertEqual([r["mount"] for r in rows],["/","/data","/z"]);self.assertFalse(partial)
    def test_mac(self):
        rows,partial=scan([P("/dev/disk1s1","/","apfs","ro"),
            P("/dev/disk1s2","/System/Volumes/Data","apfs","rw"),P("/dev/disk1s3","/System/Volumes/Preboot","apfs","rw"),
            P("/dev/disk2s1","/Volumes/External","exfat","rw")],system="Darwin",identify=lambda p,s:p.device)
        self.assertEqual([r["mount"] for r in rows],["/","/System/Volumes/Data","/Volumes/External"]);self.assertFalse(partial)
    def test_invalid_stats_and_bound(self):
        rows,partial=scan([P("/dev/sd"+str(i),"/mnt/"+str(i),"ext4","rw") for i in range(40)],system="Linux",identify=lambda p,s:p.device)
        self.assertEqual(len(rows),MAX_VOLUMES);self.assertTrue(partial)
        self.assertEqual(scan([win("C")],usage=lambda p:U(101,100)),([],True))
    def test_cache_slow_bounded(self):
        release=threading.Event();entered=threading.Event();calls=[]
        def slow():
            entered.set();calls.append(1);release.wait(2);return ([dict(mount="C:",used=10,total=20)],False)
        snap=DiskSnapshot(slow)
        start=time.monotonic()
        try:
            self.assertEqual(snap.get(),([],True))
            self.assertLess(time.monotonic()-start,1.2)
            self.assertTrue(entered.is_set())
            self.assertEqual(snap.get(),([],True));self.assertEqual(len(calls),1)
        finally:release.set()
        self.assertTrue(snap.event.wait(1));self.assertEqual(snap.get()[0][0]["mount"],"C:")
        self.assertEqual(len(calls),1)
    def test_enumeration_error(self):
        def fail(**kw):raise OSError("fixture")
        self.assertEqual(collect(partitions=fail),([],True))
