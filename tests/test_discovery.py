import unittest,sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"agent"))
from discovery import service_info,lan_ip
class DiscoveryTests(unittest.TestCase):
 def test_no_secret_in_announcement(self):
  info=service_info({"name":"Home PC","address":"192.168.0.201","port":8765,"token":"do-not-advertise","pin":"private-pairing"},"0.1.3","HOME-PC")
  self.assertEqual(info.port,8765);self.assertEqual(info.parsed_addresses(),["192.168.0.201"])
  self.assertEqual(set(info.properties),{b"name",b"host",b"version"})
  self.assertEqual(info.properties[b"name"],b"Home PC");self.assertEqual(info.properties[b"host"],b"HOME-PC")
 def test_lan_only(self):
  for ip in ["127.0.0.1","0.0.0.0","100.64.1.1","8.8.8.8","::1"]:
   with self.assertRaises(ValueError):lan_ip(ip)
 def test_invalid_port(self):
  with self.assertRaises(ValueError):service_info({"address":"192.168.0.10","port":80,"name":"PC"},"0.1.3")
 def test_instance_unique_per_address(self):
  a=service_info({"address":"192.168.0.10","port":8765,"name":"same"},"0.1.3","host")
  b=service_info({"address":"192.168.0.11","port":8765,"name":"same"},"0.1.3","host")
  self.assertNotEqual(a.name,b.name)
if __name__=="__main__":unittest.main()
