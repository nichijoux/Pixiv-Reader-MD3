import json
import struct
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from collect_release_apks import OPENCC_RESOURCES, collect


def native_library(abi, align=16384, address=0x4010):
    bits, machine = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62)}[abi]
    header = bytearray(64 if bits == 2 else 52)
    header[:6] = b"\x7fELF" + bytes([bits, 1])
    struct.pack_into("<H", header, 18, machine)
    if bits == 1:
        struct.pack_into("<I", header, 28, 52)
        struct.pack_into("<HH", header, 42, 32, 1)
        return header + struct.pack("<8I", 1, 0, 0, 0, 0, 0, 5, 4096)
    struct.pack_into("<Q", header, 32, 64)
    struct.pack_into("<HH", header, 54, 56, 2)
    return (header + struct.pack("<II6Q", 1, 5, 0, 0, 0, 0, 0, 16384)
            + struct.pack("<II6Q", 1, 6, 16, address, 0, 0, 0, align))


class ReleaseApksTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        (self.root / "changelogs").mkdir()
        (self.root / "changelogs/history.json").write_bytes(b"{}")
        for name in OPENCC_RESOURCES:
            path = self.root / "core/novel/src/main/resources" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(b"data")
        self.output = self.root / "build/release-apks"
        self.build("app/build", ["arm64-v8a", "x86_64"])

    def build(self, build, abis, *, code=3001, history=b"{}", overrides=None, omit=None):
        folder = self.root / build / "outputs/apk/release"
        folder.mkdir(parents=True, exist_ok=True)
        elements = []
        for abi in abis:
            suffix = "-unsigned" if abi == "armeabi-v7a" else ""
            apk = folder / f"app-{abi}-release{suffix}.apk"
            libraries = {"libmmkv.so": native_library(abi)}
            libraries.update((overrides or {}).get(abi, {}))
            with ZipFile(apk, "w") as archive:
                archive.writestr("assets/history.json", history)
                for resource in OPENCC_RESOURCES:
                    if resource != omit:
                        archive.writestr(resource, b"data")
                for name, data in libraries.items():
                    if data is not None:
                        archive.writestr(f"lib/{abi}/{name}", data)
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
            (["armeabi-v7a"], {"overrides": {"armeabi-v7a": {"libmmkv.so": None}}}),
            (["armeabi-v7a"], {"omit": "opencc/s2t.bin"}),
            (["armeabi-v7a"], {"omit": "opencc/t2s.bin"}),
            (["armeabi-v7a"], {"omit": "opencc/normalize.bin"}),
            (["armeabi-v7a"], {"omit": "opencc/LICENSE.txt"}),
            (["armeabi-v7a"], {"overrides": {"armeabi-v7a": {"libmmkv.so": native_library("arm64-v8a")}}}),
            (["armeabi-v7a"], {"code": 3999}), (["armeabi-v7a"], {"history": b"old"}),
        ]:
            with self.subTest(abis=abis, options=options):
                self.build("app/build/v7a", abis, **options)
                with self.assertRaises(ValueError):
                    collect(self.root, "0.0.3-alpha.1", 3001)
                self.assertFalse(self.output.exists())

    def test_rejects_outdated_dictionary(self):
        self.build("app/build/v7a", ["armeabi-v7a"])
        (self.root / "core/novel/src/main/resources/opencc/s2t.bin").write_bytes(b"updated")
        with self.assertRaisesRegex(ValueError, "opencc/s2t.bin"):
            collect(self.root, "0.0.3-alpha.1", 3001)
        self.assertFalse(self.output.exists())

    def test_rejects_bad_load_segments_in_any_64_bit_library(self):
        self.build("app/build/v7a", ["armeabi-v7a"])
        for abi, name, data in [
            ("arm64-v8a", "libmmkv.so", native_library("arm64-v8a", align=4096)),
            ("x86_64", "libother.so", native_library("x86_64", address=0x1010)),
            ("x86_64", "libother.so", native_library("x86_64", align=4096)),
            ("arm64-v8a", "libmmkv.so", native_library("arm64-v8a")[:-1]),
        ]:
            with self.subTest(abi=abi, name=name):
                self.build("app/build", ["arm64-v8a", "x86_64"], overrides={abi: {name: data}})
                with self.assertRaisesRegex(ValueError, f"{abi}/{name}.*(16 KB|程序头表)"):
                    collect(self.root, "0.0.3-alpha.1", 3001)
                self.assertFalse(self.output.exists())
