"""为三端构建解析版本，并在发布前核对 GitHub Actions 下载的全部安装包。"""
import argparse
from pathlib import Path
import shutil

from archive_changelog import ROOT, version_code
from collect_release_apks import ELF_TARGETS


def versions(tag):
    code = version_code(tag)
    name = tag[1:]
    major, minor, patch = name.split("-")[0].split(".")
    # MSI 只比较前三段。每个修订版留出 300 个序号，最大 30000，低于第三段上限 65535。
    # 沿用 Android 的预发布序号 1–299，正式版排在该组最后。
    build = int(patch) * 300 + (code % 1000 if "-" in name else 300)
    return name, code, f"{major}.{minor}.{build}"


def collect(root, tag):
    name, _, windows = versions(tag)
    deb = name.replace("-", "~")
    packages = {
        f"release-android/PixivReader-{name}-{abi}.apk": f"PixivReader-{name}-{abi}.apk"
        for abi in ELF_TARGETS
    }
    # 多路径上传会保留公共根目录下的子目录。发布文件统一使用标签版本。
    packages.update({
        f"release-Windows-x64/msi/PixivReader-{windows}.msi": f"PixivReader-{name}.msi",
        f"release-Windows-x64/exe/PixivReader-{windows}.exe": f"PixivReader-{name}.exe",
        f"release-Windows-x64/portable/PixivReader-{name}-windows-x64.zip": f"PixivReader-{name}-windows-x64.zip",
        f"release-Linux-x64/deb/pixiv-reader_{deb}_amd64.deb": f"pixiv-reader_{name}_amd64.deb",
        f"release-Linux-x64/portable/PixivReader-{name}-linux-x64.tar.gz": f"PixivReader-{name}-linux-x64.tar.gz",
    })

    source = root / "build/release-input"
    found = {p.relative_to(source).as_posix() for p in source.rglob("*") if p.is_file()}
    if found != packages.keys():
        raise ValueError(f"缺少安装包 {sorted(packages.keys() - found)}，多余文件 {sorted(found - packages.keys())}")

    files = {source / path: target for path, target in packages.items()}
    files[root / "changelogs/history.json"] = "history.json"
    for path in files:
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"发布文件无效或为空：{path}")
    output = root / "build/release-assets"
    output.mkdir()
    for path, target in files.items():
        shutil.copyfile(path, output / target)
        print(f"{path.name} -> {target}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["version", "collect"])
    parser.add_argument("tag")
    args = parser.parse_args()
    try:
        if args.command == "version":
            name, code, windows = versions(args.tag)
            print(f"versionName={name}")
            print(f"versionCode={code}")
            print(f"windowsVersion={windows}")
            print(f"prerelease={'true' if '-' in name else 'false'}")
        else:
            collect(ROOT, args.tag)
    except (ValueError, OSError) as error:
        parser.error(str(error))
