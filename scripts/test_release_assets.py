import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from archive_changelog import ROOT
from release_assets import collect, versions


class ReleaseVersionTest(unittest.TestCase):
    def test_job_outputs(self):
        for tag, code, windows, preview in [
            ("v1.0.0", 10000999, "1.0.300", "false"),
            ("v1.0.1-beta.1", 10001101, "1.0.401", "true"),
        ]:
            with self.subTest(tag=tag):
                result = subprocess.check_output(
                    [sys.executable, "-B", ROOT / "scripts/release_assets.py", "version", tag], text=True,
                )
                self.assertEqual(result.splitlines(), [
                    f"versionName={tag[1:]}", f"versionCode={code}",
                    f"windowsVersion={windows}", f"prerelease={preview}",
                ])

    def test_upgrade_order_and_installer_limits(self):
        last = (-1, ())
        for tag in [
            "v0.99.99", "v1.0.0-alpha.1", "v1.0.0-alpha.99", "v1.0.0-beta.1", "v1.0.0-beta.99",
            "v1.0.0-rc.1", "v1.0.0-rc.99", "v1.0.0", "v1.0.1-alpha.1", "v1.0.99", "v1.1.0-alpha.1",
            "v209.99.99-rc.99", "v209.99.99",
        ]:
            with self.subTest(tag=tag):
                name, code, windows = versions(tag)
                self.assertEqual(name, tag[1:])
                major, minor, build = (int(x) for x in windows.split("."))
                self.assertTrue(0 <= major <= 255 and 0 <= minor <= 255 and 0 <= build <= 65535)
                self.assertGreater(code, last[0])
                self.assertGreater((major, minor, build), last[1])
                last = code, (major, minor, build)

    def test_reject_invalid_tag(self):
        for tag in ["v1.0", "v1.00.0", "v1.0.0-rc.0", "v210.0.0", "v1.0.0\nx=y"]:
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                versions(tag)


class ReleaseAssetsTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.source = self.root / "build/release-input"
        self.output = self.root / "build/release-assets"
        (self.root / "changelogs").mkdir()
        (self.root / "changelogs/history.json").write_bytes(b"{}")

    def packages(self, version="1.0.0", windows="1.0.300", deb="1.0.0"):
        paths = [
            f"release-android/PixivReader-{version}-arm64-v8a.apk",
            f"release-android/PixivReader-{version}-x86_64.apk",
            f"release-android/PixivReader-{version}-armeabi-v7a.apk",
            f"release-Windows-x64/exe/PixivReader-{windows}.exe",
            f"release-Windows-x64/msi/PixivReader-{windows}.msi",
            f"release-Windows-x64/portable/PixivReader-{version}-windows-x64.zip",
            f"release-Linux-x64/deb/pixiv-reader_{deb}_amd64.deb",
            f"release-Linux-x64/portable/PixivReader-{version}-linux-x64.tar.gz",
        ]
        files = [self.source / path for path in paths]
        for file in files:
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_bytes(file.name.encode())
        return files

    def test_stable_packages_and_history(self):
        self.packages()
        collect(self.root, "v1.0.0")
        self.assertEqual({p.name for p in self.output.iterdir()}, {
            "PixivReader-1.0.0-arm64-v8a.apk", "PixivReader-1.0.0-x86_64.apk", "PixivReader-1.0.0-armeabi-v7a.apk",
            "PixivReader-1.0.0.exe", "PixivReader-1.0.0.msi", "PixivReader-1.0.0-windows-x64.zip",
            "pixiv-reader_1.0.0_amd64.deb", "PixivReader-1.0.0-linux-x64.tar.gz", "history.json",
        })
        self.assertEqual((self.output / "history.json").read_bytes(), b"{}")

    def test_prerelease_keeps_tag_names(self):
        self.packages("1.0.1-beta.1", "1.0.401", "1.0.1~beta.1")
        collect(self.root, "v1.0.1-beta.1")
        self.assertEqual((self.output / "PixivReader-1.0.1-beta.1.msi").read_bytes(), b"PixivReader-1.0.401.msi")
        self.assertEqual((self.output / "pixiv-reader_1.0.1-beta.1_amd64.deb").read_bytes(),
                         b"pixiv-reader_1.0.1~beta.1_amd64.deb")

    def test_missing_empty_or_stale_package_stops_publication(self):
        files = self.packages()
        for path in files:
            data = path.read_bytes()
            path.unlink()
            with self.subTest(missing=path.name), self.assertRaises(ValueError):
                collect(self.root, "v1.0.0")
            path.touch()
            with self.subTest(empty=path.name), self.assertRaises(ValueError):
                collect(self.root, "v1.0.0")
            path.write_bytes(data)
        (self.source / "release-android/PixivReader-0.9.0-x86_64.apk").write_bytes(b"old")
        with self.assertRaises(ValueError):
            collect(self.root, "v1.0.0")
        self.assertFalse(self.output.exists())
