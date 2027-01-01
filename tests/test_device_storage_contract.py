from pathlib import Path
import unittest
class DeviceStorageContract(unittest.TestCase):
    def test_load_and_save_fail_closed(self):
        code=(Path(__file__).resolve().parents[1]/"android/src/MainActivity.java").read_text()
        load=code.split("private void load(){",1)[1].split("private boolean save",1)[0]
        self.assertIn("key(false)",load)
        self.assertIn("if(v==null){storageGate.loaded(null);return;}",load)
        self.assertLess(load.index("validate(candidate.getJSONObject"),load.index("storageGate.loaded(v)"))
        self.assertIn("catch(Exception e){devices=new JSONArray();storageBlocked();}",load)
        self.assertNotIn(".edit()",load)
        save=code.split("private boolean save",1)[1].split("int dp(",1)[0]
        self.assertLess(save.index("storageGate.mayWrite"),save.index("Cipher.getInstance"))
        self.assertLess(save.index("key(storageGate.mayCreateKey())"),save.index(".edit()"))
        self.assertIn("storageGate.saved(encrypted)",save)
        self.assertIn("catch(Exception ex){storageBlocked();return false;}",save)
        self.assertIn("if(!storageGate.readable()){storageBlocked();return;}",code)
        key=code.split("private static SecretKey key(",1)[1].split("private void storageBlocked",1)[0]
        self.assertLess(key.index("if(!allowCreate)throw"),key.index("k.generateKey()"))

    def test_http_401_distinct_from_unreachable(self):
        code=(Path(__file__).resolve().parents[1]/"android/src/MainActivity.java").read_text()
        self.assertIn("if(status==401)throw new InvalidPairing()",code)
        self.assertIn("catch(InvalidPairing e){errors[index]=getString(R.string.main_pairing_revoked);}",code)
