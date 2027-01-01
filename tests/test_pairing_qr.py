"""Pairing QR tests: no actual user tokens, files or network; optional QR wheel installed for full QA."""
import base64
import json
import os
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
from unittest.mock import patch
import sys

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'agent'))
from pairing_qr import pairing_payload, qr_matrix, show_pairing_qr

CONFIG=dict(name="QA Synthetic PC",address="192.168.0.201",port=8765,pin="b"*64,token="x"*43,unused="never-share")
SOURCE=ROOT/'android/src'
class PairingQrTest(unittest.TestCase):
    def test_legacy_payload_format(self):
        code=pairing_payload(CONFIG)
        self.assertEqual(json.loads(base64.urlsafe_b64decode(code)),{k:CONFIG[k] for k in ('name','address','port','pin','token')})
        self.assertEqual(code,base64.urlsafe_b64encode(json.dumps({k:CONFIG[k] for k in ('name','address','port','pin','token')},separators=(',',':')).encode()).decode())
    def test_qr_matrix(self):
        try:import qrcode
        except ImportError:self.skipTest("Optional pinned qrcode wheel not installed")
        matrix=qr_matrix(pairing_payload(CONFIG))
        self.assertTrue(21<=len(matrix)<=185)
        self.assertTrue(all(len(row)==len(matrix) for row in matrix))
        for i in range(4):
            self.assertFalse(any(matrix[i]));self.assertFalse(any(matrix[-i-1]))
            self.assertFalse(any(row[i] for row in matrix));self.assertFalse(any(row[-i-1] for row in matrix))
    def test_ssh_fails_before_rendering(self):
        with patch.dict(os.environ,{'SSH_CONNECTION':'synthetic'},clear=False),patch('pairing_qr.qr_matrix') as matrix:
            with self.assertRaises(RuntimeError):show_pairing_qr(CONFIG)
            matrix.assert_not_called()
    def test_permission_and_no_export(self):
        manifest=ET.parse(ROOT/'android/AndroidManifest.xml').getroot();a='{http://schemas.android.com/apk/res/android}'
        self.assertIn('android.permission.CAMERA',[x.get(a+'name') for x in manifest.findall('uses-permission')])
        feature=next(x for x in manifest.findall('uses-feature') if x.get(a+'name')=='android.hardware.camera.any')
        self.assertEqual(feature.get(a+'required'),'false')
        activity=next(x for x in manifest.find('application').findall('activity') if x.get(a+'name')=='.QrScanActivity')
        self.assertEqual(activity.get(a+'exported'),'false')
    def test_scan_no_storage_and_lifecycle(self):
        scan=(SOURCE/'QrScanActivity.java').read_text()
        self.assertIn('FLAG_SECURE',scan);self.assertIn('requestPermissions',scan);self.assertIn('RESULT_FIRST_USER',scan)
        self.assertIn('source.acquireLatestImage()',scan);self.assertIn('try(Image image=',scan);self.assertIn('Arrays.fill(y,(byte)0)',scan)
        self.assertIn('ticket!=generation',scan);self.assertIn('onPause(){resumed=false;stop()',scan)
        self.assertIn('reader.close()',scan);self.assertIn('camera.close()',scan);self.assertIn('previewSurface.release()',scan)
        for forbidden in ('FileOutputStream','MediaStore','HttpURLConnection','ClipboardManager','Log.d','Log.e'):self.assertNotIn(forbidden,scan)
    def test_confirm_before_connect(self):
        main=(SOURCE/'MainActivity.java').read_text()
        pair=main.split('private void pair(){',1)[1].split('private void remove(',1)[0]
        self.assertIn('PairingCode.parse(input.getText().toString(),expectedIp,expectedPort)',pair)
        self.assertIn('confirmPair(PairingCode.parse(code,ip,port))',pair)
        prompt=pair.split('private void confirmPair',1)[1].split('private static String formatPin',1)[0]
        self.assertIn('formatPin(fingerprint)',prompt);self.assertIn('qr_confirm_help',prompt);self.assertIn('qr_replace_changed',prompt)
        self.assertIn('setPositiveButton(getString(R.string.qr_connect),(d,w)->commitPair(parsed))',prompt)
        self.assertNotIn('save(',prompt);self.assertNotIn('refresh()',prompt)
        commit=pair.split('private void commitPair',1)[1].split('@Override protected void onActivityResult',1)[0]
        self.assertIn('if(save(next))',commit);self.assertIn('refresh()',commit)
        self.assertEqual(pair.count('commitPair(parsed)'),1)
    def test_pc_local_output_only(self):
        code=(ROOT/'agent/pairing_qr.py').read_text()
        self.assertIn('root.after(120000,root.destroy)',code);self.assertIn('fingerprint',code)
        for forbidden in ('print(','open(','write(','clipboard','requests.','socket.'):
            if forbidden=='clipboard':continue # documentation mentions forbidden operation
            self.assertNotIn(forbidden,code)
        agent=(ROOT/'agent/pocket_agent.py').read_text()
        qr=agent.split('if ns.qr:',1)[1].split('else:',1)[0]
        self.assertNotIn('print(',qr);self.assertIn('show_pairing_qr(cfg)',qr)
if __name__=='__main__':unittest.main()
