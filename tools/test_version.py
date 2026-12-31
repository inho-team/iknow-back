import tempfile
import unittest
from pathlib import Path
from version import advance

class TestVersion(unittest.TestCase):
    def test_sync(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / 'example').mkdir()
            producer = root / 'gradle.properties'
            consumer = root / 'example/gradle.properties'
            producer.write_text('version=1.2.0\n')
            consumer.write_text('iknowStandardVersion=1.2.0\n')
            for invalid in ['1.1.0', '1.2.0', '2.0.0-beta', '1.03.0']:
                with self.assertRaises(ValueError):
                    advance(root, invalid)
            advance(root, '1.3.0')
            self.assertEqual('version=1.3.0\n', producer.read_text())
            self.assertEqual('iknowStandardVersion=1.3.0\n', consumer.read_text())

if __name__ == '__main__':
    unittest.main()
