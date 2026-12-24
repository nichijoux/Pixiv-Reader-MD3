from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from measure_desktop_size import measure, package_paths, summarize
from release_assets import versions


class DesktopSizeTest(unittest.TestCase):
    def test_each_format_has_its_own_median_and_range(self):
        samples = [{"zip": x, "msi": 42} for x in (13, 10, 1000, 11, 12)]
        self.assertEqual(summarize(samples), {
            "zip": {"median": 12, "min": 10, "max": 1000, "spread": 990},
            "msi": {"median": 42, "min": 42, "max": 42, "spread": 0},
        })

    def test_release_paths_and_runtime_subset(self):
        name, _, windows = versions("v1.0.0")
        for system, runtime, paths in (
            ("Windows", "runtime", {
                "msi": "msi/PixivReader-1.0.300.msi", "exe": "exe/PixivReader-1.0.300.exe",
                "zip": "portable/PixivReader-1.0.0-windows-x64.zip",
            }),
            ("Linux", "lib/runtime", {
                "deb": "deb/pixiv-reader_1.0.0_amd64.deb", "tar.gz": "portable/PixivReader-1.0.0-linux-x64.tar.gz",
            }),
        ):
            with self.subTest(system=system), TemporaryDirectory() as temp:
                base = Path(temp)
                self.assertEqual(paths, package_paths(system, name, windows))
                for key, relative in paths.items():
                    (base / relative).parent.mkdir()
                    (base / relative).write_bytes(key.encode())
                image = base / "app/PixivReader"
                (image / runtime / "lib").mkdir(parents=True)
                release = b'JAVA_VERSION="21.0.1"\n'
                (image / runtime / "release").write_bytes(release)
                (image / runtime / "lib/modules").write_bytes(b"java")
                (image / "launcher").write_bytes(b"app")
                expected = {key: len(key) for key in paths}
                expected.update(image=len(release) + 7, runtime=len(release) + 4)
                self.assertEqual(expected, measure(base, system, paths, "21.0.1"))
                with self.assertRaisesRegex(ValueError, "运行时版本"):
                    measure(base, system, paths, "21.0.2")
                portable = base / paths["zip" if system == "Windows" else "tar.gz"]
                portable.rename(portable.with_suffix(".old"))
                with self.assertRaisesRegex(ValueError, "便携包无效"):
                    measure(base, system, paths, "21.0.1")
                portable.touch()
                with self.assertRaisesRegex(ValueError, "便携包无效"):
                    measure(base, system, paths, "21.0.1")
