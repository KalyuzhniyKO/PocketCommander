from unittest.mock import patch, Mock
import unittest,tempfile,threading,ssl,urllib.request,urllib.error,json,socket,sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'agent'))
from pocket_agent import init,server,private_address
class AgentTests(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.temp=tempfile.TemporaryDirectory();cls.root=Path(cls.temp.name)/'instance'
  with socket.socket() as s:s.bind(('127.0.0.1',0));port=s.getsockname()[1]
  cls.config=init(cls.root,'test PC','127.0.0.1',port)
  cls.server=server(cls.config,cls.root)
  cls.thread=threading.Thread(target=cls.server.serve_forever,daemon=True);cls.thread.start()
  cls.tls=ssl.create_default_context(cafile=str(cls.root/'cert.pem'))
 @classmethod
 def tearDownClass(cls):
  cls.server.shutdown();cls.server.server_close();cls.thread.join();cls.temp.cleanup()
 def request(self,path,token=None,method='GET',tls=None):
  headers={} if token is None else {'Authorization':'Bearer '+token}
  req=urllib.request.Request(f'https://127.0.0.1:{self.config["port"]}'+path,headers=headers,method=method)
  return urllib.request.urlopen(req,context=tls or self.tls,timeout=4)
 def test_live_metrics(self):
  with self.request('/v1/status',self.config['token']) as response:
   d=json.load(response)
  self.assertEqual(d['name'],'test PC');self.assertGreater(d['ram_total'],0);self.assertGreater(d['disk_total'],0);self.assertTrue(0<=d['cpu_percent']<=100);self.assertEqual(d['actions'],[]);self.assertIsInstance(d['disks'],list);self.assertIsInstance(d['disks_partial'],bool)
 def test_no_auth(self):
  with self.assertRaises(urllib.error.HTTPError) as e:self.request('/v1/status')
  self.assertEqual(e.exception.code,401)
 def test_wrong_auth(self):
  with self.assertRaises(urllib.error.HTTPError) as e:self.request('/v1/status','x'*43)
  self.assertEqual(e.exception.code,401)
 def test_lock_disabled(self):
  with self.assertRaises(urllib.error.HTTPError) as e:self.request('/v1/lock',self.config['token'],'POST')
  self.assertEqual(e.exception.code,403)
 def test_power_disabled(self):
  for action in ("poweroff","restart"):
   with self.assertRaises(urllib.error.HTTPError) as e:self.request("/v1/"+action,self.config["token"],"POST")
   self.assertEqual(e.exception.code,403)
 def test_power_routes_with_mock_executor(self):
  from pocket_agent import available_actions
  with patch("pocket_agent.platform.system",return_value="Windows"):
   a=available_actions(allow_power=True)
   self.assertEqual(a["poweroff"][1:],["/s","/t","0"])
   self.assertEqual(a["restart"][1:],["/r","/t","0"])
   self.assertEqual(available_actions(),{})
  with patch("pocket_agent.platform.system",return_value="Linux"):
   a=available_actions(allow_power=True);self.assertEqual(a["poweroff"],["/usr/bin/systemctl","poweroff"])
  with patch("pocket_agent.platform.system",return_value="Darwin"):
   self.assertEqual(available_actions(allow_power=True)["restart"][:2],["/usr/bin/osascript","-e"])
  with tempfile.TemporaryDirectory() as td:
   with socket.socket() as s:s.bind(("127.0.0.1",0));port=s.getsockname()[1]
   root=Path(td)/"instance";cfg=init(root,"mock","127.0.0.1",port)
   with patch("pocket_agent.available_actions", return_value={"restart":["MOCK_RESTART"]}), patch("pocket_agent.subprocess.run",return_value=Mock(returncode=0)) as run:
    srv=server(cfg,root,allow_power=True);t=threading.Thread(target=srv.serve_forever,daemon=True);t.start()
    try:
     uri=f"https://127.0.0.1:{port}/v1/restart";ctx=ssl.create_default_context(cafile=str(root/"cert.pem"))
     for i in range(2):
      req=urllib.request.Request(uri,headers={"Authorization":"Bearer "+cfg["token"]},method="POST")
      if i==0:
       with urllib.request.urlopen(req,context=ctx) as resp:self.assertTrue(json.load(resp)["accepted"])
      else:
       with self.assertRaises(urllib.error.HTTPError) as e:urllib.request.urlopen(req,context=ctx)
       self.assertEqual(e.exception.code,429)
     run.assert_called_once_with(["MOCK_RESTART"],shell=False,timeout=5,capture_output=True)
    finally:srv.shutdown();srv.server_close();t.join()
 def test_no_arbitrary_commands(self):
  with self.assertRaises(urllib.error.HTTPError) as e:self.request('/v1/shell',self.config['token'],'POST')
  self.assertEqual(e.exception.code,404)
 def test_wrong_cert(self):
  with self.assertRaises(urllib.error.URLError):self.request('/v1/status',self.config['token'],tls=ssl.create_default_context())
 def test_bind_safety(self):
  for ip in ['0.0.0.0','8.8.8.8','224.0.0.1','::','169.254.1.1']:
   with self.assertRaises(ValueError):private_address(ip)
 def test_addresses(self):
  for ip in ['127.0.0.1','192.168.1.1','10.0.0.1','172.16.0.1','100.64.0.1']:self.assertEqual(ip,private_address(ip))
 def test_config_no_overwrite(self):
  with self.assertRaises(FileExistsError):init(self.root,'other','127.0.0.1',8765)
if __name__=='__main__':unittest.main(verbosity=2)
