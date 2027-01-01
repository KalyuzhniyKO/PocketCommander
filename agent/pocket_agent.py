"""Pocket Commander 0.1: authenticated, TLS-only personal PC agent."""
import argparse, base64, datetime, hashlib, hmac, ipaddress, json, os, platform, secrets, socket, ssl, subprocess, sys, time, threading, re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import psutil
from disk_metrics import snapshot as disk_snapshot
from windows_disk_inventory import inventory as windows_disks
from token_rotation import instance_guard, rotate_token, RotationError
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

VERSION = "0.1.13"
PRIVATE = [ipaddress.ip_network(n) for n in ("127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "100.64.0.0/10")]
def private_address(value):
    ip = ipaddress.ip_address(value)
    if not isinstance(ip, ipaddress.IPv4Address) or not any(ip in net for net in PRIVATE):
        raise ValueError("Only an explicit loopback, LAN or Tailscale IPv4 address is supported")
    return str(ip)

def init(path, name, address, port):
    address = private_address(address)
    if not 1024 <= port <= 65535: raise ValueError("port out of range")
    if not 1 <= len(name.strip()) <= 80: raise ValueError("invalid name")
    path.mkdir(mode=0o700, parents=True, exist_ok=False)
    key = ec.generate_private_key(ec.SECP256R1())
    subject = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Pocket Commander")])
    now = datetime.datetime.now(datetime.timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(subject).issuer_name(subject).public_key(key.public_key())
      .serial_number(x509.random_serial_number()).not_valid_before(now-datetime.timedelta(minutes=5))
      .not_valid_after(now+datetime.timedelta(days=365)).add_extension(x509.SubjectAlternativeName([x509.IPAddress(ipaddress.ip_address(address))]), critical=False)
      .add_extension(x509.BasicConstraints(ca=False,path_length=None), critical=True).sign(key,hashes.SHA256()))
    config = {"name":name.strip(),"address":address,"port":port,"token":secrets.token_urlsafe(32),"pin":cert.fingerprint(hashes.SHA256()).hex()}
    for filename, data in [("key.pem",key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption())),("cert.pem",cert.public_bytes(serialization.Encoding.PEM)),("config.json",json.dumps(config).encode())]:
        fd=os.open(path/filename,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
        with os.fdopen(fd,"wb") as f: f.write(data)
    return config

def available_actions(allow_lock=False, allow_power=False):
    # Actions are intentionally local, opt-in, and not arbitrary command execution.
    actions={}
    system=platform.system()
    if system=="Windows":
        system32=Path(os.environ.get("SystemRoot","C:/Windows"))/"System32"
        if allow_lock: actions["lock"]=[str(system32/"rundll32.exe"),"user32.dll,LockWorkStation"]
        if allow_power:
            actions.update({"poweroff":[str(system32/"shutdown.exe"),"/s","/t","0"],"restart":[str(system32/"shutdown.exe"),"/r","/t","0"]})
    elif system=="Linux":
        if allow_lock and os.environ.get("XDG_SESSION_ID"):
            actions["lock"]=["/usr/bin/loginctl","lock-session",os.environ["XDG_SESSION_ID"]]
        if allow_power:
            actions.update({"poweroff":["/usr/bin/systemctl","poweroff"],"restart":["/usr/bin/systemctl","reboot"]})
    elif system=="Darwin" and allow_power:
        actions.update({"poweroff":["/usr/bin/osascript","-e",'tell application "System Events" to shut down'],"restart":["/usr/bin/osascript","-e",'tell application "System Events" to restart']})
    return actions

def metrics(config, actions):
    mem = psutil.virtual_memory()
    disk = psutil.disk_usage(str(Path.home().anchor))
    disks, disks_partial = disk_snapshot.get()
    try: battery=psutil.sensors_battery() if hasattr(psutil,"sensors_battery") else None
    except (OSError, NotImplementedError): battery=None
    result = {"version":VERSION,"name":config["name"],"hostname":socket.gethostname(),"os":platform.system(),"os_release":platform.release(),
      "utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"uptime_s":max(0,int(time.time()-psutil.boot_time())),
      "cpu_percent":psutil.cpu_percent(interval=.2),"cpu_count":psutil.cpu_count(),
      "ram_used":mem.total-mem.available,"ram_total":mem.total,"disk_used":disk.used,"disk_total":disk.total,"disks":disks,"disks_partial":disks_partial,
      "battery_percent":None if battery is None else battery.percent,"battery_plugged":None if battery is None else battery.power_plugged,
      "actions":sorted(actions)}
    count = windows_disks.get()
    if count is not None: result["windows_disk_count"] = count
    return result

# Limits apply before HTTP authentication, including TLS handshakes on stalled sockets.
MAX_CLIENTS = 16
SOCKET_TIMEOUT = 5
REQUEST_DEADLINE = 15

class BoundedTLSHTTPServer(ThreadingHTTPServer):
    daemon_threads = True
    def __init__(self, address, handler, tls_context):
        self.tls_context = tls_context
        self.slots = threading.BoundedSemaphore(MAX_CLIENTS)
        super().__init__(address, handler)

    def process_request(self, request, client_address):
        # Never perform TLS work in the accept loop or enqueue unlimited workers.
        if not self.slots.acquire(blocking=False):
            self.shutdown_request(request)
            return
        try:
            super().process_request(request, client_address)
        except BaseException:
            self.slots.release()
            raise

    @staticmethod
    def abort(sock):
        try: sock.shutdown(socket.SHUT_RDWR)
        except OSError: pass

    def process_request_thread(self, request, client_address):
        conn=None; deadline=None
        try:
            request.settimeout(SOCKET_TIMEOUT)
            conn=self.tls_context.wrap_socket(request,server_side=True,do_handshake_on_connect=False)
            # A per-read socket timeout alone permits a slow trickle indefinitely.
            deadline=threading.Timer(REQUEST_DEADLINE,self.abort,args=(conn,));deadline.daemon=True;deadline.start()
            conn.do_handshake()
            self.finish_request(conn,client_address)
        except (OSError, ssl.SSLError):
            pass # do not expose peer data or authentication details
        except Exception:
            self.handle_error(conn or request,client_address)
        finally:
            if deadline is not None: deadline.cancel()
            try:self.shutdown_request(conn or request)
            finally:self.slots.release()

    def handle_error(self, request, client_address):
        pass # request bodies and credentials must never appear in logs

def validate_config(config,path):
    address=private_address(config["address"])
    if type(config["port"]) is not int or not 1024<=config["port"]<=65535:raise ValueError("invalid port")
    token=config["token"];pin=config["pin"];name=config["name"]
    if not isinstance(token,str) or not re.fullmatch(r"[A-Za-z0-9_-]{40,128}",token):raise ValueError("invalid token")
    if not isinstance(pin,str) or not re.fullmatch(r"[a-fA-F0-9]{64}",pin):raise ValueError("invalid certificate pin")
    if not isinstance(name,str) or not 1<=len(name.strip())<=80:raise ValueError("invalid name")
    cert=x509.load_pem_x509_certificate((path/"cert.pem").read_bytes())
    if not hmac.compare_digest(cert.fingerprint(hashes.SHA256()).hex(),pin.lower()):raise ValueError("certificate pin mismatch")
    now=datetime.datetime.now(datetime.timezone.utc)
    if not cert.not_valid_before_utc<=now<=cert.not_valid_after_utc:raise ValueError("certificate expired or not yet valid")
    if ipaddress.ip_address(address) not in cert.extensions.get_extension_for_class(x509.SubjectAlternativeName).value.get_values_for_type(x509.IPAddress):raise ValueError("certificate address mismatch")
    return token

def server(config,path,allow_lock=False,allow_power=False):
    token=validate_config(config,path)
    actions=available_actions(allow_lock,allow_power)
    action_guard=threading.Lock()
    last_action=[-1e9]
    class Handler(BaseHTTPRequestHandler):
        protocol_version="HTTP/1.0"
        def setup(self):
            super().setup(); self.connection.settimeout(SOCKET_TIMEOUT)
        def log_message(self,*args): pass # no secrets or request data in logs
        def reply(self,code,body):
            b=json.dumps(body,ensure_ascii=False).encode()
            self.send_response(code); self.send_header("Content-Type","application/json")
            self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(b))); self.end_headers(); self.wfile.write(b)
        def authorized(self):
            headers=self.headers.get_all("Authorization",[])
            return len(headers)==1 and hmac.compare_digest(headers[0].encode(),("Bearer "+token).encode())
        def do_GET(self):
            if not self.authorized(): return self.reply(401,{"error":"unauthorized"})
            if self.path!="/v1/status": return self.reply(404,{"error":"not_found"})
            try: self.reply(200,metrics(config,actions))
            except Exception: self.reply(503,{"error":"metrics_unavailable"})
        def do_POST(self):
            if not self.authorized(): return self.reply(401,{"error":"unauthorized"})
            action={"/v1/lock":"lock","/v1/poweroff":"poweroff","/v1/restart":"restart"}.get(self.path)
            if not action: return self.reply(404,{"error":"not_found"})
            if action not in actions: return self.reply(403,{"error":"action_disabled"})
            if self.headers.get_all("Content-Length",[]) not in ([],["0"]) or self.headers.get_all("Transfer-Encoding",[]): return self.reply(400,{"error":"invalid_body"})
            if not action_guard.acquire(blocking=False): return self.reply(409,{"error":"action_in_progress"})
            try:
                if time.monotonic()-last_action[0]<15: return self.reply(429,{"error":"action_cooldown"})
                last_action[0]=time.monotonic()
                cp=subprocess.run(actions[action],shell=False,timeout=5,capture_output=True)
                self.reply(200 if cp.returncode==0 else 503,{"accepted":cp.returncode==0})
            except (OSError,subprocess.TimeoutExpired): self.reply(503,{"accepted":False})
            finally: action_guard.release()
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.minimum_version=ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(path/"cert.pem",path/"key.pem")
    return BoundedTLSHTTPServer((config["address"],config["port"]),Handler,ctx)

def main():
    parser=argparse.ArgumentParser(); parser.add_argument("--data",type=Path,default=Path.home()/".pocket-commander")
    sub=parser.add_subparsers(dest="command",required=True)
    setup=sub.add_parser("init");setup.add_argument("--name",required=True);setup.add_argument("--address",default="127.0.0.1");setup.add_argument("--port",default=8765,type=int)
    run=sub.add_parser("serve");run.add_argument("--allow-lock",action="store_true");run.add_argument("--allow-power",action="store_true");run.add_argument("--discover",action="store_true",help="Announce this private LAN PC via DNS-SD; never advertises token")
    pair=sub.add_parser("pair");pair.add_argument("--qr",action="store_true",help="Show a private QR in a local GUI window; no file or output")
    rotate=sub.add_parser("rotate-token",help="Replace local pairing token; stop the agent first. All old clients must pair again.")
    rotate.add_argument("--confirm-revoke",action="store_true",help="Confirm revocation of all existing pairing codes and clients.")
    ns=parser.parse_args()
    if ns.command=="init":
        init(ns.data,ns.name,ns.address,ns.port)
        print("Initialized. Use pair locally to obtain pairing code.")
        return
    if ns.command=="rotate-token":
        if not ns.confirm_revoke:
            raise SystemExit("Stop the agent, then run rotate-token --confirm-revoke. ALL existing clients and QR codes will be revoked.")
        try:rotate_token(ns.data,validate_config)
        except RotationError as e:raise SystemExit(str(e))
        except Exception:raise SystemExit("Rotation could not be completed. Inspect the local configuration before restarting; no token was printed.")
        print("Pairing token replaced. Existing clients and QR codes are no longer valid. Restart the agent and pair again locally.")
        return
    if ns.command=="pair":
        cfg=json.loads((ns.data/"config.json").read_text())
        validate_config(cfg,ns.data)
        if ns.qr:
            try:
                from pairing_qr import show_pairing_qr
                show_pairing_qr(cfg)
            except Exception:
                raise SystemExit("QR window unavailable. Use a local graphical session with Tk and the pinned optional QR dependency, or use pair for manual entry.")
        else:
            from pairing_qr import pairing_payload
            print(pairing_payload(cfg))
        return
    try:
        with instance_guard(ns.data):
            cfg=json.loads((ns.data/"config.json").read_text())
            srv=server(cfg,ns.data,ns.allow_lock,ns.allow_power)
            announcement=None
            try:
                if ns.discover:
                    from discovery import Announcement
                    announcement=Announcement(cfg,VERSION)
                    print("LAN discovery enabled",flush=True)
                print("Listening (TLS) on",cfg["address"],cfg["port"],flush=True)
                srv.serve_forever()
            except KeyboardInterrupt:pass
            finally:
                if announcement is not None:announcement.close()
                srv.server_close()
    except RotationError as e:raise SystemExit(str(e))
if __name__=="__main__":main()
