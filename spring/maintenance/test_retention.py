import os
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from datetime import datetime, timezone, timedelta

from retention import rotate


class RetentionTest(unittest.TestCase):
    def test_only_managed_expired_files_and_requires_a_restored_backup(self):
        with TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            now = datetime.now(timezone.utc)

            def create(age, suffix):
                day = now - timedelta(days=age)
                path = root / f"iknow-{day.date()}.{suffix}"
                path.write_bytes(b"example")
                os.utime(path, (day.timestamp(), day.timestamp()))
                return path

            old = create(32, "log.gz")
            backup = create(16, "dump")
            recent = create(1, "dump")
            keep = [create(29, "log.gz"), create(13, "dump"), create(50, "txt")]
            held = create(33, "log.gz")
            Path(str(held) + ".hold").touch()
            link = root / f"iknow-{(now - timedelta(days=51)).date()}.log.gz"
            link.symlink_to(keep[-1])
            touched = create(52, "log.gz")
            touched.touch()
            self.assertEqual((1, 0), rotate(root, now, False))
            self.assertTrue(old.exists())
            self.assertEqual((1, 0), rotate(root, now, True))
            self.assertFalse(old.exists())
            self.assertTrue(backup.exists())
            Path(str(recent) + ".restored").touch()
            self.assertEqual((0, 1), rotate(root, now, True))
            self.assertFalse(backup.exists())
            self.assertTrue(all(p.exists() for p in [*keep, recent, link, held, touched]))
            self.assertEqual((0, 0), rotate(root, now, True))


if __name__ == "__main__":
    unittest.main()
