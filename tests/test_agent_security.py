"""Actual loopback TLS, no real power/lock commands or user data."""
from unittest.mock import patch,Mock
import sys,tempfile,threading,ssl,urllib.request,urllib.error,socket,time,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'agent'))
import pocket_agent as agent
class AgentSecurity(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.path=Path(self.tmp.name)/'instance'
        with socket.socket() as s:s.bind(('127.0.0.1',0));port=s.getsockname()[1]
        self.cfg=agent.init(self.path,'security fixture','127.0.0.1',port)
        self.ctx=ssl.create_default_context(cafile=str(self.path/'cert.pem'));self.srv=None;self.worker=None
    def tearDown(self):
        if self.srv:self.srv.shutdown();self.srv.server_close();self.worker.join(3)
        self.tmp.cleanup()
    def start(self,allow=False):
        self.srv=agent.server(self.cfg,self.path,allow_power=allow);self.worker=threading.Thread(target=self.srv.serve_forever,daemon=True);self.worker.start()
    def raw(self):return socket.create_connection(('127.0.0.1',self.cfg['port']),2)
    def status(self):
        req=urllib.request.Request(f"https://127.0.0.1:{self.cfg['port']}/v1/status",headers={'Authorization':'Bearer '+self.cfg['token']})
        with urllib.request.urlopen(req,context=self.ctx,timeout=2) as r:return r.status
    def test_idle_tcp_does_not_block_tls_accept(self):
        self.start()
        with self.raw() as raw:
            self.assertEqual(self.status(),200)
    def test_worker_bound_and_release(self):
        with patch.object(agent,'MAX_CLIENTS',2),patch.object(agent,'SOCKET_TIMEOUT',.8),patch.object(agent,'REQUEST_DEADLINE',1.3):
            self.start()
            # Occupy two workers with incomplete TLS handshakes; no extra worker may be allocated.
            with self.raw() as a, self.raw() as b:
                end=time.monotonic()+.5
                while time.monotonic()<end and self.srv.slots.acquire(blocking=False):
                    self.srv.slots.release();time.sleep(.01)
                with self.raw() as extra:
                    extra.settimeout(.4);self.assertEqual(extra.recv(1),b'')
                time.sleep(1.0)
                self.assertEqual(self.status(),200)
    def test_absolute_deadline_during_partial_http(self):
        with patch.object(agent,'SOCKET_TIMEOUT',2),patch.object(agent,'REQUEST_DEADLINE',.45):
            self.start()
            with self.ctx.wrap_socket(self.raw(),server_hostname='127.0.0.1') as conn:
                conn.settimeout(1);conn.sendall(b'G');time.sleep(.2);conn.sendall(b'E');time.sleep(.4);self.assertEqual(conn.recv(1),b'')
            self.assertEqual(self.status(),200)
    def test_reject_duplicate_framing_before_mock_power(self):
        with patch.object(agent,'available_actions',return_value={'restart':['MOCK_RESTART']}),patch.object(agent.subprocess,'run',return_value=Mock(returncode=0)) as run:
            self.start(True)
            for extra in (b'Content-Length: 0\r\nContent-Length: 5\r\n',b'Transfer-Encoding:\r\n',b'Content-Length: 1\r\n'):
                with self.ctx.wrap_socket(self.raw(),server_hostname='127.0.0.1') as c:
                    c.sendall(b'POST /v1/restart HTTP/1.0\r\nAuthorization: Bearer '+self.cfg['token'].encode()+b'\r\n'+extra+b'\r\n')
                    self.assertIn(b'400',c.recv(1024).split(b'\r\n',1)[0])
            run.assert_not_called()
    def test_config_validation(self):
        for field,value in [('pin','0'*64),('token','x'*39),('token','x'*40+'\n'),('address','127.0.0.2'),('port',True)]:
            cfg=dict(self.cfg);cfg[field]=value
            with self.assertRaises(ValueError):agent.server(cfg,self.path)
if __name__=='__main__':unittest.main()
