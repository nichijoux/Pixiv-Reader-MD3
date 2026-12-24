"""按发布版本号重复打包当前源码，记录 x64 桌面包与应用镜像的字节数。"""
import argparse
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import platform
from statistics import median
import subprocess

from archive_changelog import ROOT
from release_assets import versions


def package_paths(system, name, windows):
    if system == "Windows":
        return {
            "msi": f"msi/PixivReader-{windows}.msi",
            "exe": f"exe/PixivReader-{windows}.exe",
            "zip": f"portable/PixivReader-{name}-windows-x64.zip",
        }
    if system == "Linux":
        return {
            "deb": f"deb/pixiv-reader_{name.replace('-', '~')}_amd64.deb",
            "tar.gz": f"portable/PixivReader-{name}-linux-x64.tar.gz",
        }
    raise ValueError(f"不支持的桌面系统 {system}")


def measure(base, system, packages, java_version):
    sizes = {}
    for key, relative in packages.items():
        path = base / relative
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"安装包或便携包无效 {path}")
        sizes[key] = path.stat().st_size

    image = base / "app/PixivReader"
    runtime = image / ("runtime" if system == "Windows" else "lib/runtime")
    if f'JAVA_VERSION="{java_version}"' not in (runtime / "release").read_text("utf8").splitlines():
        raise ValueError("包内运行时版本与 JAVA_HOME 不一致")
    # 按镜像内每个文件路径计算逻辑长度，避免文件系统分配单元影响结果。
    sizes.update(image=0, runtime=0)
    for path in image.rglob("*"):
        if path.is_file():
            size = path.stat().st_size
            sizes["image"] += size
            if runtime in path.parents:
                sizes["runtime"] += size
    return sizes


def summarize(samples):
    result = {}
    for key in samples[0]:
        values = [sample[key] for sample in samples]
        low, high = min(values), max(values)
        result[key] = dict(median=median(values), min=low, max=high, spread=high - low)
    return result


def benchmark(tag, runs, offline):
    name, _, windows = versions(tag)
    system = platform.system()
    packages = package_paths(system, name, windows)
    if runs < 1:
        raise ValueError("构建次数必须为正数")
    if not os.environ.get("JAVA_HOME"):
        raise ValueError("请将 JAVA_HOME 指向 x64 JDK 21")
    release = (Path(os.environ["JAVA_HOME"]) / "release").read_text("utf8")
    properties = (line.split("=", 1) for line in release.splitlines() if "=" in line)
    jdk = {key: value.strip('"') for key, value in properties}
    java_version = jdk.get("JAVA_VERSION", "")
    if java_version.split(".")[0] != "21" or jdk.get("OS_ARCH") not in ("amd64", "x86_64"):
        raise ValueError("请使用 x64 JDK 21")

    command = [str(ROOT / "gradlew.bat")] if system == "Windows" else ["bash", "gradlew"]
    command += ["-p", "multiplatform", "--console=plain", "--no-build-cache", "--max-workers=3",
                f"-PdesktopVersion={name}", f"-PwindowsPackageVersion={windows}"]
    if offline:
        command.append("--offline")
    # 只强制重做运行时、镜像和归档，允许未变的编译任务增量复用。
    native = ["packageMsi", "packageExe"] if system == "Windows" else ["packageDeb"]
    for task in ["createRuntimeImage", "createDistributable", "packagePortable", *native]:
        command += [f":desktopApp:{task}", "--rerun"]

    base = ROOT / "multiplatform/desktopApp/build/compose/binaries/main"
    samples = []
    for index in range(runs):
        print(f"[{index + 1}/{runs}] {system} x64 {tag}", flush=True)
        subprocess.run(command, cwd=ROOT, check=True)
        sizes = measure(base, system, packages, java_version)
        print(sizes, flush=True)
        samples.append(sizes)

    report = dict(
        tag=tag, system=system, arch="x64", jdk=jdk.get("JAVA_RUNTIME_VERSION", java_version),
        vendor=jdk.get("IMPLEMENTOR"), command=[Path(command[0]).name, *command[1:]],
        samples_bytes=samples, summary_bytes=summarize(samples),
    )
    output = ROOT / "build/desktop-size" / f"{system}-{tag}-{datetime.now(timezone.utc):%Y%m%dT%H%M%S%fZ}.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    with output.open("x", encoding="utf8") as stream:
        json.dump(report, stream, indent=2)
    print(json.dumps(report["summary_bytes"], indent=2))
    print(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag", help="仅用于设置打包版本，例如 v1.0.0，不切换源码")
    parser.add_argument("--runs", type=int, default=5, help="重复打包次数，默认 5")
    parser.add_argument("--offline", action="store_true", help="只使用已缓存的 Gradle 依赖")
    args = parser.parse_args()
    try:
        benchmark(args.tag, args.runs, args.offline)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
