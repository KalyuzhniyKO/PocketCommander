"""Regression contracts for the native SMB read-only text viewer."""
import re
import unittest
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'android/src'
SMB=(SRC/'SmbActivity.java').read_text()
PANEL=(SRC/'TextReaderPanel.java').read_text()
READER=(SRC/'SmbTextReader.java').read_text()
MODEL=(SRC/'TextDocument.java').read_text()

def between(a,b):return SMB.split(a,1)[1].split(b,1)[0]

class TextReaderContract(unittest.TestCase):
    def test_entrypoint_retains_download_image_and_text(self):
        menu=between('private void fileMenu(', 'private void openText(')
        self.assertIn('TextDocument.supported(name)',menu)
        self.assertIn('len<=TextDocument.MAX_BYTES',menu)
        self.assertIn('setPositiveButton(getString(R.string.text_open)',menu)
        self.assertIn('openText(remote,name)',menu)
        self.assertIn('download(remote,name,len)',menu)
        self.assertIn('previewImage(remote,name)',menu)
        self.assertIn('DownloadPolicy.safeName(name)',menu)
        self.assertIn('text_too_large',menu)
        self.assertNotIn('65536',SMB)

    def test_positional_read_only_and_bounds(self):
        self.assertIn('MAX_BYTES=1024*1024',MODEL)
        self.assertIn('new byte[MAX_BYTES+1]',MODEL)
        self.assertIn('Math.min(CHUNK,staging.length-total)',MODEL)
        self.assertIn('source.read(staging,total,total,count)',MODEL)
        self.assertIn('if(total>MAX_BYTES)',MODEL)
        self.assertIn('Arrays.fill(staging,(byte)0)',MODEL)
        self.assertIn('AccessMask.GENERIC_READ',READER)
        self.assertIn('SMB2CreateDisposition.FILE_OPEN',READER)
        self.assertIn('file.read(buffer,offset,destination,count)',READER)
        self.assertIn('file.getFileInformation(FileStandardInformation.class).getEndOfFile()',READER)
        self.assertIn('if(data.length!=before||after!=before)',READER)
        self.assertNotIn('getInputStream',READER)
        self.assertNotIn('GENERIC_WRITE',READER)
        self.assertNotIn('write(',READER)
        self.assertIn('Arrays.fill(data,(byte)0)',READER)

    def test_read_only_native_no_external_viewer(self):
        self.assertIn('TextView.BufferType.NORMAL',PANEL)
        self.assertIn('new ScrollView(owner)',PANEL)
        self.assertIn('content.setTextIsSelectable(false)',PANEL)
        self.assertIn('content.setAutoLinkMask(0)',PANEL)
        self.assertIn('content.setSaveEnabled(false)',PANEL)
        for forbidden in ('WebView','Intent(','FileOutputStream','MediaStore','ClipboardManager','Log.','setTextIsSelectable(true)'):
            self.assertNotIn(forbidden,PANEL+READER)
        self.assertIn('content.setText("")',PANEL)
        self.assertIn('candidate=null;active=null',PANEL)
        self.assertIn('PAGE_CHARS=16*1024',MODEL)
        self.assertIn('active.page(page)',PANEL)
        self.assertIn('pageStatus.setText',PANEL)

    def test_explicit_encoding_choice(self):
        self.assertIn('new Candidate(null,new Decoded(legacy,"Windows-1251")',MODEL)
        self.assertIn('active=candidate.auto',PANEL)
        self.assertIn('active=this.candidate.legacy',PANEL)
        fallback=PANEL.split('if(active==null){',2)[-1]
        self.assertIn('text_encoding_help',fallback)
        self.assertIn('legacy.setVisibility(View.VISIBLE)',fallback)

    def test_cancellation_lifecycle_and_no_late_view(self):
        start=between('private void openText(', 'private void cancelTextLoad()')
        cancel=between('private void cancelTextLoad()', 'private void finishTextLoad(')
        finish=between('private void finishTextLoad(', 'private void closeTextPanel()')
        self.assertIn('SmbTextReader.read(s,remote,cancelled::get)',start)
        self.assertIn('textProgress.setOnCancelListener',start)
        self.assertIn('FLAG_SECURE',start)
        self.assertIn('textLoad.set(true)',cancel)
        self.assertNotIn('busy=false',cancel)
        self.assertIn('if(textLoad!=token)return',finish)
        self.assertIn('textLoad=null;busy=false',finish)
        self.assertIn('if(closed||isFinishing())return',finish)
        self.assertLess(finish.index('if(token.get())'),finish.index('new TextReaderPanel'))
        self.assertIn('onPause(){hidePassword();super.onPause();cancelTextLoad();closeTextPanel();}',SMB)
        self.assertIn('onDestroy(){closed=true;cancelTextLoad();closeTextPanel();',SMB)
        self.assertIn('if(textPanel!=null){closeTextPanel();return;}',SMB)

    def test_transport_unchanged(self):
        self.assertIn('withSigningRequired(true).withEncryptData(true).withDfsEnabled(false)',SMB)

if __name__=='__main__':unittest.main()
