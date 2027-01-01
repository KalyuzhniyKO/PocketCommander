"""Parity of localized resources and Java references. No device or network needed."""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
LOCALES=('values','values-ru','values-uk','values-en','values-de')
FORMAT=re.compile(r'%([1-9]\d*)\$(?:\.\d+)?([dfs])')
LITERAL=re.compile(r'"(?:\\.|[^"\\])*"')
class LocalesTest(unittest.TestCase):
    def resources(self,locale):
        nodes=ET.parse(ROOT/'android'/'res'/locale/'strings.xml').getroot().findall('string')
        values={n.get('name'): n.text for n in nodes}
        self.assertEqual(len(nodes),len(values));self.assertTrue(all(values.values()));return values
    def test_parity(self):
        base=self.resources('values')
        self.assertEqual(base,self.resources('values-ru'))
        for locale in LOCALES:
            data=self.resources(locale);self.assertEqual(set(base),set(data),locale)
            for key,value in data.items():
                self.assertEqual(sorted(FORMAT.findall(base[key])),sorted(FORMAT.findall(value)),(locale,key))
                remaining=FORMAT.sub('',value).replace('%%','')
                self.assertNotIn('%',remaining,(locale,key))
    def test_java_references(self):
        keys=set(self.resources('values'));used=set()
        for path in (ROOT/'android'/'src').glob('*.java'):
            for k in re.findall(r'R\.string\.([a-z_][a-z0-9_]*)',path.read_text()):used.add(k)
        self.assertFalse(used-keys,used-keys)
        self.assertGreaterEqual(len(used),180)
    def test_no_cyrillic_ui_literals(self):
        for name in ('MainActivity','DiscoveryActivity','SmbActivity','SftpActivity','Updater','PocketUi','AppLanguage','LocalizedActivity','PocketTheme'):
            p=ROOT/'android'/'src'/(name+'.java')
            if not p.exists():continue
            for match in LITERAL.finditer(p.read_text()):
                self.assertIsNone(re.search('[\u0400-\u04ff]',match.group()),(p.name,match.group()))
if __name__=='__main__':unittest.main()
