"""Structural UI/security regression contracts; physical Keystore and Android interactions require device QA."""
import pathlib
import unittest
import re
import xml.etree.ElementTree as ET

ROOT=pathlib.Path(__file__).resolve().parents[1]
SRC=ROOT/'android/src'
SMB=(SRC/'SmbActivity.java').read_text()
VAULT=(SRC/'SmbVault.java').read_text()
CODEC=(SRC/'SmbVaultCodec.java').read_text()

def method(start,end):return SMB.split(start,1)[1].split(end,1)[0]

class VaultContract(unittest.TestCase):
    def test_local_encrypted_store_and_no_backup(self):
        manifest=ET.parse(ROOT/'android/AndroidManifest.xml').getroot().find('application')
        self.assertEqual(manifest.attrib['{http://schemas.android.com/apk/res/android}allowBackup'],'false')
        self.assertIn('getInstance("AndroidKeyStore")',VAULT)
        self.assertIn('setRandomizedEncryptionRequired(true)',VAULT)
        self.assertIn('setKeySize(256)',VAULT)
        self.assertIn('setBlockModes(KeyProperties.BLOCK_MODE_GCM)',VAULT)
        self.assertIn('!create||!prefs.getAll().isEmpty()',VAULT)
        self.assertIn('SmbVaultCodec.encrypt(key(true),newProfile,password).encode()',VAULT)
        self.assertIn('putString(newProfile.id,encoded)',VAULT)
        self.assertIn('prefs.edit().remove(id).commit()',VAULT)
        self.assertNotIn('.clear()',VAULT)
        self.assertIn('cipher.updateAAD(aad(profile))',CODEC)
        self.assertIn('cipher.updateAAD(aad(p))',CODEC)
        self.assertIn('Arrays.fill(bytes,(byte)0)',CODEC)

    def test_opt_in_only_after_non_guest_success(self):
        connect=method('private void connect(){','private void afterLogin()')
        auth=method('private void enumerate(){','private void authenticationFailed')
        prompt=method('private void afterLogin(){','private void openPreferredIfRequested()')
        self.assertIn('offerSave=selected==null',connect)
        self.assertNotIn('vault.save',connect)
        self.assertIn('session=conn.authenticate',auth)
        self.assertIn('!session.getSessionContext().isGuest()&&!session.getSessionContext().isAnonymous()',auth)
        self.assertIn('if(!verifiedAccount)offerSave=false',auth)
        self.assertEqual(auth.count('afterLogin();'),2)
        self.assertIn('}else{authenticationFailed();}',auth)
        self.assertIn('if(!offerSave){',prompt)
        self.assertIn('setNegativeButton(getString(R.string.vault_not_now),null)',prompt)
        self.assertLess(prompt.index('setPositiveButton(getString(R.string.vault_save)'),prompt.index('vault.save('))
        self.assertEqual(SMB.count('vault.save('),1)
        self.assertIn('setOnDismissListener',prompt)
        self.assertIn('openPreferredIfRequested();',prompt)

    def test_profile_selection_and_manual_connect(self):
        render=method('private void renderQuick(){','private void selectSavedComputer(')
        choose=method('private void useQuickProfile(','private void showVault()')
        connect=method('private void connect(){','private void afterLogin()')
        self.assertIn('vault.matching(target.host)',render)
        self.assertIn('smb_quick_verify',render)
        self.assertIn('()->useQuickProfile(target,profile)',render)
        self.assertNotIn('vault.load',render)
        self.assertNotIn('connect();',render)
        self.assertIn('!target.accepts(profile)||!target.matches(now.host,now.share)',choose)
        self.assertIn('selectedProfile=profile;',choose)
        self.assertNotIn('vault.load',choose)
        self.assertIn('connect();',choose)
        self.assertIn('if(!selected.host.equals(ip)',connect)
        self.assertIn('secret=vault.load(selected,ip)',connect)
        self.assertIn('password.getText().getChars',connect)
        self.assertNotIn('password.getText().toString()',SMB)
        self.assertIn('id==android.R.id.copy||id==android.R.id.cut',SMB)

    def test_favorite_open_and_denied_fallback(self):
        select=method('private void selectTarget','private SmbHistory.Target currentTarget')
        self.assertIn('preferredShare=t.share',select)
        self.assertIn('preferredHost=t.host',select)
        self.assertIn('openPreferred=true',select)
        self.assertNotIn('vault.load',select)
        self.assertNotIn('connect();',select)
        direct=method('private void openPreferredIfRequested(){','private void enumerate()')
        self.assertIn('address.equals(preferredHost)',direct)
        self.assertIn('openShare(preferredShare)',direct)
        self.assertIn('openPreferred=false',direct)
        retry=method('private void authenticationFailed(){','private void showShares()')
        self.assertIn('openPreferred=previousOpen',retry)
        self.assertIn('smb_folder_denied',SMB)
        self.assertIn('setText(getString(R.string.smb_wait))',method('private void toggleCurrentFavorite(){','private void clearSelection()'))
        self.assertGreaterEqual(SMB.count('()->switchHistory()'),2)
        self.assertIn('getString(R.string.vault_switch_help)',SMB)

    def test_delete_does_not_modify_history(self):
        delete=method('private void deleteProfile','private void connect()')
        self.assertIn('vault_delete_help',delete)
        self.assertIn('vault.remove(id)',delete)
        self.assertNotIn('history.remove',delete)
        self.assertNotIn('clearSecret',delete)

    def test_existing_transport_policy_unchanged(self):
        self.assertIn('withSigningRequired(true).withEncryptData(true).withDfsEnabled(false)',SMB)

if __name__=='__main__':unittest.main()
