"""Native SFTP security/UI contract. Live SSH fixture covers actual auth and read-only I/O."""
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'android/src'
UI=(SRC/'SftpActivity.java').read_text()
SSH=(SRC/'SftpConnection.java').read_text()
CANCEL=(SRC/'SftpCancellation.java').read_text()

def between(s,a,b):return s.split(a,1)[1].split(b,1)[0]

class SftpContract(unittest.TestCase):
    def test_native_explicit_entry(self):
        manifest=ET.parse(ROOT/'android/AndroidManifest.xml').getroot();a='{http://schemas.android.com/apk/res/android}'
        activity=next(x for x in manifest.find('application').findall('activity') if x.get(a+'name')=='.SftpActivity')
        self.assertEqual(activity.get(a+'exported'),'false')
        main=(SRC/'MainActivity.java').read_text()
        self.assertIn('()->startActivity(new Intent(this,SftpActivity.class))',main)
        self.assertIn('FLAG_SECURE',UI)
        self.assertIn('setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)',UI)
        self.assertIn('passwordPane.setVisibility(View.GONE)',UI)
        self.assertIn('password.setSaveEnabled(false)',UI)
        self.assertIn('IME_FLAG_NO_PERSONALIZED_LEARNING',UI)
        self.assertIn('id==android.R.id.copy||id==android.R.id.cut',UI)
        self.assertNotIn('getSharedPreferences',UI+SSH)
        self.assertNotIn('password.getText().toString()',UI)
        self.assertNotIn('WebView',UI)

    def test_host_inspection_and_user_verified_pin_before_auth(self):
        inspect=between(UI,'private void inspect(){','private void verifyPin(){')
        verify=between(UI,'private void verifyPin(){','private void connect(){')
        connect=between(UI,'private void connect(){','private void browse(')
        self.assertIn('SftpConnection.inspect(endpoint,token)',inspect)
        self.assertNotIn('SftpConnection.connect',inspect)
        self.assertNotIn('getChars',inspect)
        self.assertIn('observed.agrees(value)',verify)
        self.assertIn('observed.endpoint.equals(target)',verify)
        self.assertIn('verified=observed;independent=value',verify)
        self.assertNotIn('SftpConnection.connect',verify)
        self.assertIn('verified.endpoint.equals(target)',connect)
        self.assertIn('verified.agrees(independent)',connect)
        self.assertIn('password.getText().getChars',connect)
        self.assertIn('SftpConnection.connect(target,pin,confirmation,secret,token)',connect)
        self.assertIn('Arrays.fill(secret,',connect)
        self.assertIn('clearVerification()',UI)
        self.assertIn('if(!updating){verified=null;independent=null;password.setText("")',UI)

    def test_strict_repository_and_crypto(self):
        self.assertIn('StrictHostKeyChecking","yes"',SSH)
        self.assertIn('require_strict_kex","yes"',SSH)
        self.assertIn('host_certificate_to_key_fallback","no"',SSH)
        self.assertIn('PreferredAuthentications",inspect?"none":"password"',SSH)
        self.assertIn('MaxAuthTries","1"',SSH)
        self.assertIn('!endpoint.keyHost().equals(host)',SSH)
        self.assertIn('if(expected==null)return NOT_INCLUDED',SSH)
        self.assertIn('matched=expected.same(observed)',SSH)
        self.assertIn('Host-key mutation forbidden',SSH)
        self.assertIn('jsch.setHostKeyRepository(repository)',SSH)
        implementation=between(SSH,'static SftpConnection connect(','static final int MAX_ENTRIES')
        self.assertIn('observation.agrees(independent)',implementation)
        self.assertLess(implementation.index('observation.agrees(independent)'),implementation.index('session.setPassword'))
        self.assertIn('if(!repo.matched)throw',implementation)
        self.assertLess(implementation.index('if(!repo.matched)throw'),implementation.index('openChannel("sftp")'))
        self.assertIn('Arrays.fill(bytes,(byte)0)',implementation)
        self.assertIn('Arrays.fill(password,',implementation)
        self.assertIn('isEnabled(int level){return false;}',SSH)
        self.assertNotIn('StrictHostKeyChecking","no"',SSH)
        self.assertNotIn('diffie-hellman-group14-sha1',SSH)
        self.assertNotIn('hmac-sha1',SSH)
        self.assertNotIn('aes128-cbc',SSH)

    def test_bounded_read_only_operations(self):
        self.assertIn('MAX_ENTRIES=500,MAX_SCANNED=1024',SSH)
        self.assertIn('channel.ls(literal,entry->',SSH)
        self.assertIn('values.size()>=MAX_ENTRIES',SSH)
        self.assertIn('SftpPath.literal(path)',SSH)
        self.assertIn('SftpPath.name(name)',SSH)
        self.assertIn('if(!before.isDir()||before.isLink())',SSH)
        self.assertIn('if(!before.isReg()||before.isLink())',SSH)
        self.assertIn('if(size>TextDocument.MAX_BYTES)',SSH)
        self.assertIn('channel.setBulkRequests(1)',SSH)
        self.assertIn('TextDocument.read(',SSH)
        self.assertIn('after.getSize()!=size',SSH)
        self.assertIn('Arrays.fill(data,(byte)0)',SSH)
        self.assertIn('new TextReaderPanel',UI)
        for forbidden in ('openChannel("exec")','openChannel("shell")','channel.put(','channel.rm(','channel.rename(','channel.mkdir(','FileOutputStream','MediaStore'):
            self.assertNotIn(forbidden,UI+SSH)
        self.assertIn('channel.get(literal,null,0L)',SSH)

    def test_cancel_close_and_late_result(self):
        self.assertIn('!endpoint.host.equals(host)||endpoint.port!=port||cancelled()',CANCEL)
        self.assertIn('socket=value;',CANCEL)
        self.assertIn('value.connect(new InetSocketAddress(host,port),TIMEOUT)',CANCEL)
        self.assertIn('void cancel(){cancelled.set(true);closeSocket();}',CANCEL)
        self.assertIn('if(operation!=token)return false',UI)
        self.assertIn('if(!allowed||!resumed||token.cancelled())',UI)
        self.assertIn('if(token.cancelled()||!resumed||!connection.alive())',UI)
        self.assertIn('operation.cancel()',UI)
        self.assertIn('onPause(){resumed=false;password.setText("");closeText();',UI)
        self.assertIn('if(connectionToken!=null)connectionToken.cancel()',UI)
        self.assertIn('channel.disconnect()',SSH)
        self.assertIn('session.disconnect()',SSH)
        self.assertIn('cancellation.closeSocket()',SSH)

if __name__=='__main__':unittest.main()
