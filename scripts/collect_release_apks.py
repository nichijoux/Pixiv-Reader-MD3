import json
import shutil
import sys
from pathlib import Path
from zipfile import ZipFile


# Android 原生库使用小端 ELF，分别校验 EI_CLASS 和 e_machine，避免只看目录名。
ELF_TARGETS = {"arm64-v8a": (2, 183), "x86_64": (2, 62), "armeabi-v7a": (1, 40)}


def verify_apk(apk, abi, history):
    with ZipFile(apk) as archive:
        if archive.read("assets/history.json") != history:
            raise ValueError(f"{apk} 的更新历史与发布附件不一致")
        libs = [name for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")]
        if libs.count(f"lib/{abi}/libmmkv.so") != 1:
            raise ValueError(f"{apk} 缺少或重复打包 {abi} 的 libmmkv.so")
        for name in libs:
            with archive.open(name) as lib:
                header = lib.read(20)
            if (not name.startswith(f"lib/{abi}/") or len(header) != 20 or
                    header[:4] != b"\x7fELF" or header[5] != 1 or
                    (header[4], int.from_bytes(header[18:20], "little")) != ELF_TARGETS[abi]):
                raise ValueError(f"{apk} 中的 {name} 与 {abi} 架构不符")


def collect(root, version_name, version_code):
    history = (root / "changelogs/history.json").read_bytes()
    verified = {}
    for build, expected in (("app/build", {"arm64-v8a", "x86_64"}), ("app/build/v7a", {"armeabi-v7a"})):
        path = root / build / "outputs/apk/release"
        metadata = json.loads((path / "output-metadata.json").read_text(encoding="utf-8"))
        for item in metadata["elements"]:
            apk = path / item["outputFile"]
            abis = [f["value"] for f in item["filters"] if f["filterType"] == "ABI"]
            if len(abis) != 1 or abis[0] not in expected:
                raise ValueError(f"{apk} 的 ABI 重复或不符合本次构建要求 {abis}")
            if item["versionName"] != version_name or item["versionCode"] != version_code:
                raise ValueError(f"{apk} 版本与发布标签不一致")
            abi = abis[0]
            verify_apk(apk, abi, history)
            verified[abi] = apk
            expected.remove(abi)
        if expected:
            raise ValueError(f"{path} 缺少 {sorted(expected)} 的 APK")

    output = root / "build/release-apks"
    output.mkdir(parents=True, exist_ok=True)
    for abi, apk in verified.items():
        target = output / f"PixivReader-{version_name}-{abi}.apk"
        shutil.copyfile(apk, target)
        print(f"{apk.name} -> {target.name}")


if __name__ == "__main__":
    collect(Path(__file__).resolve().parents[1], sys.argv[1], int(sys.argv[2]))
