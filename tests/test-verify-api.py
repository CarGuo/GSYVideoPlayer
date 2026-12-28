"""Post-16. JVM lookup regressions checked before accepting a published candidate."""
from pathlib import Path
import io
import runpy
import subprocess
import tempfile
import unittest
import zipfile

API = runpy.run_path(str(Path(__file__).with_name('verify-api.py')))
METHOD = ('method', 'render', '()V')
INTERFACE = 0x601

def cls(parent=None, interfaces=(), method=None, flags=1):
    return flags, [parent, *interfaces], {} if method is None else {METHOD: method}, 'fixture'

class ApiCases(unittest.TestCase):
    def test_new_ancestor_adds_abstract_contract_but_default_is_safe(self):
        old = {'i': cls(flags=INTERFACE)}
        new = {'i': cls(interfaces=['base'], flags=INTERFACE), 'base': cls(method=0x401, flags=INTERFACE)}
        self.assertEqual([('i', 'render', '()V')], list(API['abstract_additions'](old, new)))
        new['i'] = cls(interfaces=['base'], method=1, flags=INTERFACE)
        self.assertFalse(list(API['abstract_additions'](old, new)))
        self.assertEqual([], list(API['abstract_additions'](new, new)))

    def test_package_peer_retains_protected_access(self):
        types = {'a/Child': cls('b/Parent'), 'b/Parent': cls(method=4)}
        self.assertIn('package', API['check'](types, ('a/Child', *METHOD), 4))
        types['b/Parent'] = cls(method=1)
        self.assertEqual('signature present', API['check'](types, ('a/Child', *METHOD), 4))

    def test_grandparent_beats_default_interface(self):
        types = {'C': cls('B', ['I']), 'I': cls(method=1, flags=INTERFACE),
                 'B': cls('A'), 'A': cls(method=0x11)}
        self.assertIn('final', API['check'](types, ('C', *METHOD), 1))

    def test_prerelease_module_comes_from_maven_directory(self):
        version = "2.1.0-rc1"
        module = "gsyvideoplayer-test-api"
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work) / "com" / "shuyu" / module / version
            folder.mkdir(parents=True)
            src = folder / "Sample.java"
            src.write_text("public class Sample { protected int field; }")
            subprocess.run(["javac", "-proc:none", str(src)], check=True)
            data = io.BytesIO()
            with zipfile.ZipFile(data, "w") as jar:
                jar.write(folder / "Sample.class", "Sample.class")
            aar = folder / f"{module}-{version}.aar"
            with zipfile.ZipFile(aar, "w") as package:
                package.writestr("classes.jar", data.getvalue())
            fields = runpy.run_path(str(Path(__file__).with_name("verify-field-contract.py")))
            self.assertEqual(module, API["load"]([aar])["Sample"][3])
            self.assertEqual(module, fields["load"](Path(work), version)[0]["Sample"][3])

    def test_reabstracted_default(self):
        old = {'i': cls(method=1, flags=INTERFACE)}
        new = dict(old, child=cls(interfaces=['i'], method=0x401, flags=INTERFACE))
        old['child'] = cls(interfaces=['i'], flags=INTERFACE)
        self.assertEqual([('child','render','()V')], list(API['abstract_additions'](old, new)))

if __name__ == '__main__':
    unittest.main()
