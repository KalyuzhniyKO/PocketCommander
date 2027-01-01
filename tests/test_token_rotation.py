import contextlib
import json
import os
from pathlib import Path
import socket
import ssl
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"agent"))
from pocket_agent import init, server, validate_config
from token_rotation import instance_guard, rotate_token, RotationError

class TokenRotationTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.path=Path(self.temp.name)/"fixture"
        with socket.socket() as s:s.bind(("127.0.0.1",0));port=s.getsockname()[1]
        self.config=init(self.path,"Synthetic QA PC","127.0.0.1",port)
        self.cfg=self.path/"config.json"
        self.before=self.cfg.read_bytes()
        self.cert=(self.path/"cert.pem").read_bytes()
        self.key=(self.path/"key.pem").read_bytes()
    def tearDown(self):self.temp.cleanup()
    def cli(self,*args):
        return subprocess.run([sys.executable,str(Path(__file__).resolve().parents[1]/"agent/pocket_agent.py"),
            "--data",str(self.path),"rotate-token",*args],timeout=10,capture_output=True)
    def test_explicit_consent_and_no_disclosure(self):
        denied=self.cli()
        self.assertNotEqual(denied.returncode,0);self.assertEqual(self.cfg.read_bytes(),self.before)
        self.assertIn(b"ALL existing clients",denied.stderr)
        result=self.cli("--confirm-revoke");self.assertEqual(result.returncode,0,result.stderr.decode())
        new=json.loads(self.cfg.read_text())
        self.assertNotEqual(new["token"],self.config["token"])
        for name,value in self.config.items():
            if name!="token":self.assertEqual(new[name],value)
        for token in (new["token"],self.config["token"]):
            self.assertNotIn(token.encode(),result.stdout+result.stderr)
        self.assertEqual((self.path/"cert.pem").read_bytes(),self.cert)
        self.assertEqual((self.path/"key.pem").read_bytes(),self.key)
        self.assertFalse(list(self.path.glob(".config-rotate-*")))
        if os.name!="nt":self.assertEqual(self.cfg.stat().st_mode&0o777,0o600)
        validate_config(new,self.path)
    def test_old_agent_bound_refuses_rotation(self):
        srv=server(self.config,self.path)
        try:
            with self.assertRaises(RotationError):rotate_token(self.path,validate_config)
            self.assertEqual(self.cfg.read_bytes(),self.before)
        finally:srv.server_close()
    def test_instance_guard_refuses_and_releases(self):
        with instance_guard(self.path):
            with self.assertRaises(RotationError):rotate_token(self.path,validate_config)
            self.assertEqual(self.cfg.read_bytes(),self.before)
        rotate_token(self.path,validate_config)
        self.assertNotEqual(self.cfg.read_bytes(),self.before)
    def test_cli_serve_blocks_rotation(self):
        cmd=[sys.executable,str(Path(__file__).resolve().parents[1]/"agent/pocket_agent.py"),
             "--data",str(self.path),"serve"]
        proc=subprocess.Popen(cmd,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        try:
            deadline=time.monotonic()+3
            while time.monotonic()<deadline:
                try:
                    with socket.create_connection(("127.0.0.1",self.config["port"]),timeout=.1):break
                except OSError:
                    if proc.poll() is not None:self.fail("fixture agent exited")
                    time.sleep(.025)
            else:self.fail("fixture listener did not start")
            denied=self.cli("--confirm-revoke")
            self.assertNotEqual(denied.returncode,0)
            self.assertEqual(self.cfg.read_bytes(),self.before)
            self.assertIn(b"Agent is running",denied.stderr)
        finally:
            proc.terminate()
            try:proc.wait(timeout=4)
            except subprocess.TimeoutExpired:proc.kill();proc.wait(timeout=4)
    def test_replace_failure_preserves_original(self):
        with patch("token_rotation.os.replace",side_effect=PermissionError("fixture")):
            with self.assertRaises(PermissionError):rotate_token(self.path,validate_config)
        self.assertEqual(self.cfg.read_bytes(),self.before)
        self.assertFalse(list(self.path.glob(".config-rotate-*")))
    def test_bad_config_refuses(self):
        broken=dict(self.config);broken["pin"]="a"*64
        self.cfg.write_text(json.dumps(broken))
        bad=self.cfg.read_bytes()
        with self.assertRaises(ValueError):rotate_token(self.path,validate_config)
        self.assertEqual(self.cfg.read_bytes(),bad)
    @unittest.skipIf(os.name=="nt","POSIX permission semantics")
    def test_public_config_refused(self):
        self.cfg.chmod(0o644)
        with self.assertRaises(RotationError):rotate_token(self.path,validate_config)
        self.assertEqual(self.cfg.read_bytes(),self.before)
    def test_restarted_tls_accepts_only_new_token(self):
        rotate_token(self.path,validate_config)
        fresh=json.loads(self.cfg.read_text())
        srv=server(fresh,self.path)
        t=threading.Thread(target=srv.serve_forever,daemon=True);t.start()
        ctx=ssl.create_default_context(cafile=str(self.path/"cert.pem"))
        uri=f'https://127.0.0.1:{self.config["port"]}/v1/status'
        try:
            for token,expected in [(self.config["token"],401),(fresh["token"],200)]:
                req=urllib.request.Request(uri,headers={"Authorization":"Bearer "+token})
                if expected==401:
                    with self.assertRaises(urllib.error.HTTPError) as err:urllib.request.urlopen(req,context=ctx,timeout=4)
                    self.assertEqual(err.exception.code,401)
                else:
                    with urllib.request.urlopen(req,context=ctx,timeout=4) as resp:
                        self.assertEqual(resp.status,200);self.assertEqual(json.load(resp)["actions"],[])
        finally:srv.shutdown();srv.server_close();t.join()
