import json
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from collect_release_apks import collect


class ReleaseApksTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        (self.root / "changelogs").mkdir()
        (self.root / "changelogs/history.json").write_bytes(b"{}")
        self.output = self.root / "build/release-apks"
        self.build("app/build", ["arm64-v8a", "x86_64"])

    def build(self, build, abis, *, code=3001, history=b"{}", mmkv=True, wrong_arch=False):
        folder = self.root / build / "outputs/apk/release"
        folder.mkdir(parents=True, exist_ok=True)
        elements = []
        for abi in abis:
            suffix = "-unsigned" if abi == "armeabi-v7a" else ""
            apk = folder / f"app-{abi}-release{suffix}.apk"
            bits, machine = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62)}[abi]
            if wrong_arch:
                bits, machine = 2, 183
            header = b"\x7fELF" + bytes([bits, 1]) + bytes(12) + machine.to_bytes(2, "little")
            with ZipFile(apk, "w") as archive:
                archive.writestr("assets/history.json", history)
                if mmkv:
                    archive.writestr(f"lib/{abi}/libmmkv.so", header)
            elements.append({
                "filters": [{"filterType": "ABI", "value": abi}], "outputFile": apk.name,
                "versionName": "0.0.3-alpha.1", "versionCode": code,
            })
        (folder / "output-metadata.json").write_text(json.dumps({"elements": elements}), encoding="utf-8")

    def test_collects_three_matching_apks_without_repacking(self):
        self.build("app/build/v7a", ["armeabi-v7a"])
        collect(self.root, "0.0.3-alpha.1", 3001)
        self.assertEqual(len(list(self.output.glob("*.apk"))), 3)
        for abi in ["arm64-v8a", "x86_64", "armeabi-v7a"]:
            original = next((self.root / "app").rglob(f"app-{abi}-*.apk"))
            self.assertEqual((self.output / f"PixivReader-0.0.3-alpha.1-{abi}.apk").read_bytes(),
                             original.read_bytes())

    def test_refuses_partial_or_mismatched_release(self):
        for abis, options in [
            ([], {}), (["armeabi-v7a"] * 2, {}), (["x86_64"], {}),
            (["armeabi-v7a"], {"mmkv": False}), (["armeabi-v7a"], {"wrong_arch": True}),
            (["armeabi-v7a"], {"code": 3999}), (["armeabi-v7a"], {"history": b"old"}),
        ]:
            with self.subTest(abis=abis, options=options):
                self.build("app/build/v7a", abis, **options)
                with self.assertRaises(ValueError):
                    collect(self.root, "0.0.3-alpha.1", 3001)
                self.assertFalse(self.output.exists())
