import json
import subprocess
import sys
import threading
import time
import unittest
from pathlib import Path
from unittest.mock import Mock
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'agent'))
import windows_disk_inventory as inv

class InventoryTests(unittest.TestCase):
    def test_four_disks_and_no_volume_inference(self):
        self.assertEqual(inv.parse_count(json.dumps([{"Number":i,"Size":1000*(i+1)} for i in range(4)]).encode()),4)
        self.assertEqual(inv.parse_count(b"[]"),0)
    def test_malformed_or_unbounded(self):
        for raw in (b'',b'junk',bytes([255]),b'{}',b'[true]',b'[{"Number":1,"Size":0}]',
            b'[{"Number":true,"Size":20}]', b'[{"Number":1,"Size":true}]',b'[{"Number":1,"Size":1.5}]',
            b'[{"Number":1,"Size":20,"SerialNumber":"synthetic"}]',b'[{"Number":1,"Size":20},{"Number":1,"Size":30}]',
            b' '* (inv.MAX_OUTPUT+1), json.dumps([{"Number":i,"Size":1} for i in range(257)]).encode()):
            self.assertIsNone(inv.parse_count(raw))
    def test_query_fixed_and_timeout(self):
        run=Mock(return_value=Mock(returncode=0,stdout=b'[{"Number":0,"Size":42}]'))
        self.assertEqual(inv.query_count(run),1)
        args,kw=run.call_args
        self.assertEqual(args[0][-1],inv.COMMAND)
        self.assertIn("-NoProfile",args[0]);self.assertIn("-NonInteractive",args[0])
        self.assertFalse(kw["shell"]);self.assertEqual(kw["timeout"],8);self.assertEqual(kw["stderr"],subprocess.DEVNULL)
        self.assertNotIn("SerialNumber",inv.COMMAND);self.assertNotIn("Set-Disk",inv.COMMAND)
        self.assertIsNone(inv.query_count(Mock(side_effect=subprocess.TimeoutExpired("fixture",8))))
        self.assertIsNone(inv.query_count(Mock(side_effect=PermissionError("fixture"))))
        self.assertIsNone(inv.query_count(Mock(return_value=Mock(returncode=1,stdout=b'[]'))))
    def test_other_platform_not_called(self):
        collector=Mock()
        for os in ("Linux","Darwin"):
            snap=inv.WindowsDiskInventory(collector=collector,operating_system=lambda:os)
            self.assertIsNone(snap.get())
        collector.assert_not_called()
    def test_async_cache_refresh_failure(self):
        release=threading.Event();entered=threading.Event();calls=[];clock=[1.0]
        def slow():
            entered.set();calls.append(1);release.wait(1.5);return 4 if len(calls)==1 else None
        snap=inv.WindowsDiskInventory(collector=slow,clock=lambda:clock[0],operating_system=lambda:"Windows")
        start=time.monotonic()
        try:
            self.assertIsNone(snap.get());self.assertLess(time.monotonic()-start,0.3)
            self.assertTrue(entered.wait(0.2));self.assertIsNone(snap.get());self.assertEqual(len(calls),1)
        finally:release.set()
        until=time.monotonic()+1
        while snap.running and time.monotonic()<until:time.sleep(.01)
        self.assertEqual(snap.get(),4);clock[0]+=59;self.assertEqual(snap.get(),4);self.assertEqual(len(calls),1)
        clock[0]+=1;self.assertIsNone(snap.get())
        until=time.monotonic()+1
        while snap.running and time.monotonic()<until:time.sleep(.01)
        self.assertIsNone(snap.get());self.assertEqual(len(calls),2)
