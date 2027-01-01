"""Optional LAN-only DNS-SD announcement. Never advertises authentication secrets."""
import hashlib
import ipaddress
import re
import socket

TYPE="_pocketcommander._tcp.local."
LAN=[ipaddress.ip_network(s) for s in ("10.0.0.0/8","172.16.0.0/12","192.168.0.0/16")]
def lan_ip(value):
    ip=ipaddress.ip_address(value)
    if not isinstance(ip,ipaddress.IPv4Address) or not any(ip in net for net in LAN):
        raise ValueError("Discovery accepts an explicit private LAN IPv4 only")
    return ip

def service_info(config,version,hostname=None):
    ip=lan_ip(config['address'])
    port=config['port']
    if not isinstance(port,int) or not 1024<=port<=65535: raise ValueError("Invalid discovery port")
    hostname=hostname or socket.gethostname()
    label=re.sub(r"[^a-zA-Z0-9-]","-",hostname).strip("-")[:35] or "pocket-agent"
    suffix=hashlib.sha256(f"{ip}:{port}".encode()).hexdigest()[:8]
    from zeroconf import ServiceInfo
    return ServiceInfo(TYPE,f"{label}-{suffix}.{TYPE}",addresses=[ip.packed],port=port,
        properties={"name":str(config["name"])[:63],"host":hostname[:63],"version":version},server=f"{label}-{suffix}.local.")

class Announcement:
    def __init__(self,config,version):
        from zeroconf import Zeroconf,IPVersion
        self.info=service_info(config,version)
        self.zc=Zeroconf(interfaces=[str(lan_ip(config["address"]))],ip_version=IPVersion.V4Only)
        try:self.zc.register_service(self.info)
        except Exception:self.zc.close();raise
    def close(self):
        try:self.zc.unregister_service(self.info)
        finally:self.zc.close()
