from pathlib import Path
import tempfile
import unittest

from check_android_compat import WORKERS, check_mapping


class AndroidCompatibilityTest(unittest.TestCase):
    def test_rejects_missing_and_renamed_workers(self):
        with tempfile.TemporaryDirectory() as folder:
            mapping = Path(folder) / "mapping.txt"
            lines = [f"{name} -> {name}:\n" for name in WORKERS]
            mapping.write_text("".join(lines), encoding="utf8")
            self.assertEqual([], check_mapping(mapping))
            lines[0] = f"{WORKERS[0]} -> a.b:\n"
            mapping.write_text("".join(lines[:-1]), encoding="utf8")
            errors = check_mapping(mapping)
            self.assertEqual(2, len(errors))
            self.assertIn(WORKERS[0], errors[0])
            self.assertIn(WORKERS[-1], errors[1])
