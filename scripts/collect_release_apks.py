import json
import shutil
import struct
import sys
from pathlib import Path
from zipfile import ZipFile


# Android 原生库使用小端 ELF，分别校验 EI_CLASS 和 e_machine，避免只看目录名。
ELF_TARGETS = {"arm64-v8a": (2, 183), "x86_64": (2, 62), "armeabi-v7a": (1, 40)}
ELF64_PROGRAM_HEADER = struct.Struct("<IIQQQQQQ")
PAGE_16K = 16 * 1024
OPENCC_RESOURCES = ("opencc/normalize.bin", "opencc/s2t.bin", "opencc/t2s.bin", "opencc/LICENSE.txt")


def verify_elf64_alignment(data, source):
    if len(data) < 64:
        raise ValueError(f"{source} 的 ELF64 文件头不完整")
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    if offset < 64 or size != ELF64_PROGRAM_HEADER.size or offset + count * size > len(data):
        raise ValueError(f"{source} 的 ELF64 程序头表无效")

    has_load = False
    for i in range(count):
        kind, _, file_offset, address, _, _, _, align = ELF64_PROGRAM_HEADER.unpack_from(data, offset + i * size)
        if kind != 1:  # PT_LOAD
            continue
        has_load = True
        if align < PAGE_16K or align & (align - 1) or (address - file_offset) % align:
            raise ValueError(f"{source} 的 PT_LOAD[{i}] 不满足 16 KB 对齐要求 (p_align={align})")
    if not has_load:
        raise ValueError(f"{source} 缺少 PT_LOAD 段")


def verify_apk(apk, abi, resources):
    with ZipFile(apk) as archive:
        names = archive.namelist()
        for name, expected in resources.items():
            if names.count(name) != 1 or not expected or archive.read(name) != expected:
                raise ValueError(f"{apk} 中的 {name} 缺失、重复或与源码不符")
        if names.count(f"lib/{abi}/libmmkv.so") != 1:
            raise ValueError(f"{apk} 缺少或重复打包 {abi} 的 libmmkv.so")
        libs = [name for name in names if name.startswith("lib/") and name.endswith(".so")]
        for name in libs:
            data = archive.read(name)
            if (not name.startswith(f"lib/{abi}/") or len(data) < 20 or
                    data[:4] != b"\x7fELF" or data[5] != 1 or
                    (data[4], int.from_bytes(data[18:20], "little")) != ELF_TARGETS[abi]):
                raise ValueError(f"{apk} 中的 {name} 与 {abi} 架构不符")
            if data[4] == 2:
                verify_elf64_alignment(data, f"{apk}!/{name}")


def collect(root, version_name, version_code):
    resources = {name: (root / "core/novel/src/main/resources" / name).read_bytes() for name in OPENCC_RESOURCES}
    resources["assets/history.json"] = (root / "changelogs/history.json").read_bytes()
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
            verify_apk(apk, abi, resources)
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
