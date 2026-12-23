from pathlib import Path
import tempfile
import unittest

from check_android_compat import MODEL_FIELDS, WORKERS, check_mapping, check_model_seeds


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

    def test_shared_model_has_unrenamed_class_and_kept_json_fields(self):
        name = "com.pixiv.reader.feature.discover.state.SavedSearch"
        model = {name: MODEL_FIELDS[name]}
        with tempfile.TemporaryDirectory() as folder:
            mapping = Path(folder) / "mapping.txt"
            seeds = Path(folder) / "seeds.txt"
            header = "".join(f"{worker} -> {worker}:\n" for worker in WORKERS)
            valid = header + f"{name} -> {name}:\n"
            mapping.write_text(valid + "    java.lang.String keyword -> keyword\n", encoding="utf8")
            fields = [f"{name}: java.lang.String {key}\n" for key in ("keyword", "type", "filters")]
            seeds.write_text("".join(fields), encoding="utf8")
            self.assertEqual([], check_mapping(mapping, model))
            self.assertEqual([], check_model_seeds(seeds, model))

            mapping.write_text(header + f"{name} -> a.b:\n", encoding="utf8")
            self.assertIn(name, check_mapping(mapping, model)[0])
            mapping.write_text(valid + "# sourceFile\n    java.lang.String keyword -> a\n", encoding="utf8")
            self.assertIn(f"{name}.keyword", check_mapping(mapping, model)[0])
            seeds.write_text("".join(fields[:-1]) + f"{name}: void filters()\n", encoding="utf8")
            self.assertIn(f"{name}.filters", check_model_seeds(seeds, model)[0])
