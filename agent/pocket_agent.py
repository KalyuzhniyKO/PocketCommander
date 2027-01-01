"""Pocket Commander 0.1: authenticated, TLS-only personal PC agent."""
import argparse, base64, datetime, hashlib, hmac, ipaddress, json, os, platform, secrets, socket, ssl, subprocess, sys, time, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import psutil
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

VERSION = "0.1.3"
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
    try: battery=psutil.sensors_battery() if hasattr(psutil,"sensors_battery") else None
    except (OSError, NotImplementedError): battery=None
    return {"version":VERSION,"name":config["name"],"hostname":socket.gethostname(),"os":platform.system(),"os_release":platform.release(),
      "utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"uptime_s":max(0,int(time.time()-psutil.boot_time())),
      "cpu_percent":psutil.cpu_percent(interval=.2),"cpu_count":psutil.cpu_count(),
      "ram_used":mem.total-mem.available,"ram_total":mem.total,"disk_used":disk.used,"disk_total":disk.total,
      "battery_percent":None if battery is None else battery.percent,"battery_plugged":None if battery is None else battery.power_plugged,
      "actions":sorted(actions)}

def server(config,path,allow_lock=False,allow_power=False):
    private_address(config["address"])
    if not isinstance(config["port"],int) or not 1024<=config["port"]<=65535: raise ValueError("invalid port")
    token=config["token"]
    if len(token)<40: raise ValueError("token too short")
    actions=available_actions(allow_lock,allow_power)
    action_guard=threading.Lock()
    last_action=[-1e9]
    class Handler(BaseHTTPRequestHandler):
        protocol_version="HTTP/1.0"
        def setup(self):
            super().setup(); self.connection.settimeout(5)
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
            if self.headers.get("Content-Length","0")!="0" or self.headers.get("Transfer-Encoding"): return self.reply(400,{"error":"invalid_body"})
            if not action_guard.acquire(blocking=False): return self.reply(409,{"error":"action_in_progress"})
            try:
                if time.monotonic()-last_action[0]<15: return self.reply(429,{"error":"action_cooldown"})
                last_action[0]=time.monotonic()
                cp=subprocess.run(actions[action],shell=False,timeout=5,capture_output=True)
                self.reply(200 if cp.returncode==0 else 503,{"accepted":cp.returncode==0})
            except (OSError,subprocess.TimeoutExpired): self.reply(503,{"accepted":False})
            finally: action_guard.release()
    srv=ThreadingHTTPServer((config["address"],config["port"]),Handler)
    ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.minimum_version=ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(path/"cert.pem",path/"key.pem"); srv.socket=ctx.wrap_socket(srv.socket,server_side=True)
    return srv

def main():
    parser=argparse.ArgumentParser(); parser.add_argument("--data",type=Path,default=Path.home()/".pocket-commander")
    sub=parser.add_subparsers(dest="command",required=True)
    setup=sub.add_parser("init");setup.add_argument("--name",required=True);setup.add_argument("--address",default="127.0.0.1");setup.add_argument("--port",default=8765,type=int)
    run=sub.add_parser("serve");run.add_argument("--allow-lock",action="store_true");run.add_argument("--allow-power",action="store_true");run.add_argument("--discover",action="store_true",help="Announce this private LAN PC via DNS-SD; never advertises token")
    sub.add_parser("pair")
    ns=parser.parse_args()
    if ns.command=="init":
        init(ns.data,ns.name,ns.address,ns.port)
        print("Initialized. Use pair locally to obtain pairing code.")
        return
    cfg=json.loads((ns.data/"config.json").read_text())
    if ns.command=="pair":
        print(base64.urlsafe_b64encode(json.dumps(cfg,separators=(",",":")).encode()).decode());return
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
if __name__=="__main__":main()
