import json
import re
import subprocess
import unittest

from archive_changelog import ROOT, TAG, archive, artifacts, version_code


class ArchiveTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        data = json.loads((ROOT / "changelogs/history.json").read_text("utf8"))
        cls.notes = {item["tag"]: item["notes"] for item in data["entries"]}

    def test_archived_assets_match_current_notes(self):
        archive(next(iter(self.notes)), check=True)

    def test_existing_tag_snapshots(self):
        tags = subprocess.check_output(["git", "tag", "--merged", "HEAD", "-l", "v*"], cwd=ROOT)
        for tag in tags.decode().splitlines():
            if not TAG.fullmatch(tag):
                continue
            with self.subTest(tag=tag):
                result = subprocess.run(
                    ["git", "show", f"{tag}:CHANGELOG.md"], cwd=ROOT, capture_output=True,
                    encoding="utf-8-sig",
                )
                if tag == "v0.1.1":
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIsNone(self.notes[tag])
                else:
                    result.check_returncode()
                    self.assertEqual(result.stdout.strip(), self.notes[tag])

    def test_skipped_releases_and_legacy_picker(self):
        target = "v0.8.3"
        earlier = {k: v for k, v in self.notes.items() if version_code(k) <= version_code(target)}
        self.assertIsNone(earlier["v0.1.1"])
        page = artifacts(target, earlier)["README.md"]
        self.assertIn("[0.7.1](#v0-7-2)", page)
        self.assertIn("[0.7.3-beta.5](#v0-8-0)", page)
        after = page.split('<a name="v0-7-2">')[1]
        self.assertEqual(re.findall(r"\*\*\[(v[^]]+)]", after),
                         ["v0.7.2", "v0.8.0", "v0.8.1", "v0.8.2", "v0.8.3"])
        for anchor in re.findall(r"\]\(#(.+?)\)", page):
            self.assertIn(f'<a name="{anchor}">', page)
        for link in re.findall(r"\]\((v.+?\.md)\)", page):
            self.assertTrue((ROOT / "changelogs" / link).is_file())

    def test_new_release_and_preview_order(self):
        tags = ["v0.9.3", "v0.10.0-alpha.1", "v0.10.0-beta.2", "v0.10.0-beta.10", "v0.10.0-rc.1"]
        notes = {key: "- 更新" for key in tags}
        result = artifacts(tags[-1], notes)
        self.assertIn("[0.10.0-beta.2](#v0-10-0-beta-10)", result["README.md"])
        self.assertIn("[0.9.3](#v0-10-0-alpha-1)", result["README.md"])
        notes["v0.10.0"] = "### 更新\n\n- 汇总"
        result = artifacts("v0.10.0", notes)
        self.assertIn("[0.9.3](#v0-10-0)", result["README.md"])
        data = json.loads(result["history.json"])
        self.assertEqual(data["schemaVersion"], 1)
        self.assertEqual([e["tag"] for e in data["entries"]], ["v0.10.0", *reversed(tags)])
        self.assertEqual(data["entries"][0]["notes"], result["v0.10.0.md"].strip())

    def test_release_guards(self):
        for tag in ["1.0", "v1.00.0", "v1.0.0-beta.0", "v1.0.0-rc.100", "v210.0.0", "v1.0.0/.."]:
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                version_code(tag)
        with self.assertRaises(ValueError):
            artifacts("v0.1.0", {"v0.1.0": "old", "v0.2.0": "new"})
        with self.assertRaises(ValueError):
            artifacts("v0.1.0", {"v0.1.0": ""})
        with self.assertRaises(ValueError):
            artifacts("v0.1.0", {"v0.1.0": "中" * 35_000})
        with self.assertRaises(ValueError):
            artifacts("v0.1.21", {f"v0.1.{i}": "a" * 100_000 for i in range(22)})
