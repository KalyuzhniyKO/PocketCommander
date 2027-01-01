"""Explicit connection authorization and simplified native SMB entry regressions."""
import unittest
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'android/src'
SMB=(SRC/'SmbActivity.java').read_text()
FAVORITE=(SRC/'SmbFavoriteReader.java').read_text()
MAIN=(SRC/'MainActivity.java').read_text()

def method(start,end):return SMB.split(start,1)[1].split(end,1)[0]

class QuickSmbContract(unittest.TestCase):
    def test_card_target_and_inline_profile_actions(self):
        self.assertIn('.putExtra("host",d.optString("address")).putExtra("pc_name",d.optString("name"))',MAIN)
        render=method('private void renderQuick(){','private void selectSavedComputer(')
        self.assertIn('target.host.equals(incomingHost)',render)
        self.assertIn('target.title()',render)
        self.assertIn('target.matching(vault.matching(target.host))',render)
        self.assertIn('profiles.size()==1?PocketUi.Kind.PRIMARY:PocketUi.Kind.SECONDARY',render)
        self.assertIn('getString(R.string.smb_quick_as,target.title(),SmbQuickTarget.account(profile))',render)
        self.assertIn('()->useQuickProfile(target,profile)',render)
        self.assertIn('quickPane.setVisibility(profiles.isEmpty()&&!genericSaved?View.GONE:View.VISIBLE)',render)
        self.assertIn('manualPane.setVisibility(profiles.isEmpty()||manualRequested?View.VISIBLE:View.GONE)',render)
        self.assertNotIn('vault.load',render);self.assertNotIn('connect();',render)

    def test_generic_saved_computer_action_is_explicit(self):
        render=method('private void renderQuick(){','private void selectSavedComputer(')
        action=method('private void selectSavedComputer(','private void useQuickProfile(')
        self.assertIn('target==null&&host.getText().toString().trim().isEmpty()',render)
        self.assertIn('()->selectSavedComputer(destination,profile)',render)
        self.assertIn('destination.title(),SmbQuickTarget.account(profile)',render)
        self.assertIn('!host.getText().toString().trim().isEmpty()',action)
        self.assertIn('!target.accepts(profile)||target.share!=null',action)
        self.assertIn('host.setText(target.host)',action)
        self.assertIn('useQuickProfile(target,profile)',action)
        self.assertNotIn('vault.load',action)

    def test_manual_new_target_simple_and_safe(self):
        create=method('void onCreate(Bundle b){','private void setPasswordVisible')
        advanced=method('private void updateAdvanced(){','private void renderQuick()')
        self.assertIn('domain.setVisibility(advancedVisible?View.VISIBLE:View.GONE)',advanced)
        self.assertIn('user=field(manualPane',create)
        self.assertIn('password=field(manualPane',create)
        self.assertIn('domain=field(manualPane',create)
        self.assertIn('if(!current.equals(preferredHost)){preferredHost=null;preferredShare=null;openPreferred=false;}',create)
        self.assertIn('hidePassword();password.setText("");user.setText("");domain.setText("")',create)
        self.assertIn('addressExpanded=incomingHost==null',create)
        self.assertNotIn('vault.load',create);self.assertNotIn('enumerate();',create.split('sharePane=column();')[0])

    def test_no_auto_secret_load_or_stale_target(self):
        use=method('private void useQuickProfile(','private void showVault()')
        connect=method('private void connect(){','private void afterLogin()')
        self.assertIn('if(busy){state.setText(getString(R.string.smb_wait));return;}if(connected||choosing)return',use)
        self.assertIn('!target.accepts(profile)||!target.matches(now.host,now.share)',use)
        self.assertIn('selectedProfile=profile;',use)
        self.assertLess(use.index('!target.accepts(profile)'),use.index('selectedProfile=profile'))
        self.assertEqual(SMB.count('selectedProfile=profile;'),1)
        self.assertEqual(SMB.count('vault.load('),1)
        self.assertIn('if(!selected.host.equals(ip)||!selected.login.equals(u)||!selected.domain.equals(d))',connect)
        self.assertIn('secret=vault.load(selected,ip)',connect)
        self.assertIn('manualRequested=true;renderQuick();state.setText(getString(R.string.vault_error))',connect)
        self.assertIn('offerSave=selected==null',connect)
        self.assertIn('setLoginBusy(true)',connect)
        self.assertIn('setLoginBusy(false)',SMB)

    def test_one_tap_direct_favorite_and_no_auth_retry(self):
        history=method('private void historyRow(','private void selectTarget(')
        select=method('private void selectTarget(','private SmbHistory.Target currentTarget')
        direct=method('private void directFavorite(','private void enumerate()')
        self.assertIn('profiles.size()==1?profiles.get(0):null',history)
        self.assertIn('getString(R.string.smb_quick_favorite_open,t.title(),SmbQuickTarget.account(one))',history)
        self.assertIn('selectTarget(t);dialog.dismiss();',history)
        self.assertIn('if(one!=null&&actionTarget!=null)useQuickProfile(actionTarget,one)',history)
        self.assertNotIn('connect();',select);self.assertNotIn('vault.load',select)
        self.assertIn('SmbFavoriteReader.open(config(),target,445,login,pwd,realm)',direct)
        self.assertIn('showDirectory("",result)',direct)
        self.assertIn('else if(loggedIn){favoriteFallback=true;enumerate();}',direct)
        self.assertIn('else{openPreferred=true;authenticationFailed();}',direct)
        self.assertIn('catalogKnown=false',direct)
        self.assertIn('if(!catalogKnown){enumerate();return;}',SMB)
        self.assertIn('client.connect(target.host,port)',FAVORITE)
        self.assertIn('session.connectShare(target.share)',FAVORITE)
        self.assertIn('!session.getSessionContext().isGuest()&&!session.getSessionContext().isAnonymous()',FAVORITE)
        self.assertNotIn('SmbShareCatalog.list',FAVORITE)
        self.assertIn('authenticated=!storedLogin||account',SMB)

    def test_manager_save_and_existing_protocol_unchanged(self):
        vault=method('private void showVault(){','private void deleteProfile(')
        self.assertIn('manualRequested=true;renderQuick()',vault)
        prompt=method('private void afterLogin(){','private void openPreferredIfRequested()')
        self.assertIn('vault_not_now',prompt);self.assertIn('vault.save(profile,replace,secret)',prompt)
        self.assertEqual(SMB.count('vault.save('),1)
        self.assertIn('withSigningRequired(true).withEncryptData(true).withDfsEnabled(false)',SMB)
        self.assertIn('history.recordSuccess(currentTarget());saveHistory()',SMB)
        self.assertIn('private void download(',SMB)
        self.assertIn('private void openText(',SMB)

if __name__=='__main__':unittest.main()
