"""核验 v0.9.0 已持久化的标识。只读，不需要设备、网络或签名文件。"""
import argparse
import json
from pathlib import Path
import re
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
WORKERS = (
    "com.pixiv.reader.app.download.UserBatchDownloadWorker",
    "com.pixiv.reader.app.wallpaper.AutoWallpaperWorker",
    "com.pixiv.reader.app.widget.DailyRankingWidgetWorker",
    "com.pixiv.reader.core.network.download.UgoiraExportWorker",
    "com.pixiv.reader.core.network.illust.IllustDownloadWorker",
    "com.pixiv.reader.feature.novel.data.NovelExportWorker",
)
ANDROID = "{http://schemas.android.com/apk/res/android}"


def check_mapping(path):
    found = set()
    with path.open(encoding="utf8") as lines:
        for line in lines:
            if line.startswith("com.pixiv.reader."):
                original, _, target = line.strip().partition(" -> ")
                if original in WORKERS and target == original + ":":
                    found.add(original)
    return [f"{path}: changed or removed {worker}" for worker in WORKERS if worker not in found]


def check(root=ROOT, release=False):
    errors = []
    app = root / "app"
    manifest = ElementTree.parse(app / "src/main/AndroidManifest.xml").getroot()
    application = manifest.find("application")
    if application.get(ANDROID + "allowBackup") != "false":
        errors.append("Account data must be excluded from Android backup")
    entries = {(e.get(ANDROID + "scheme"), e.get(ANDROID + "host"), e.get(ANDROID + "path"))
               for e in application.findall("activity/intent-filter/data")}
    if ("pixiv", "account", "/login") not in entries:
        errors.append("Missing OAuth callback")
    for host in ("illust", "novel", "reader", "user", "series"):
        if not any(s == "pixiv" and h == host for s, h, _ in entries):
            errors.append(f"Missing pixiv://{host} route")
    sources = {}
    for module in re.findall(r'^include\(":(.*?)"\)', (root / "settings.gradle.kts").read_text("utf8"), re.M):
        for path in (root / module.replace(":", "/") / "src/main").rglob("*.kt"):
            if path.stem.endswith("Worker"):
                source = path.read_text("utf8")
                package = re.search(r"^package (\S+)", source, re.M)
                if package and re.search(rf"\bclass\s+{path.stem}\b", source):
                    sources[package.group(1) + "." + path.stem] = path
    errors += [f"Missing persisted worker {w}" for w in WORKERS if w not in sources]
    if release:
        for folder in (app / "build", app / "build/v7a"):
            metadata = json.loads((folder / "outputs/apk/release/output-metadata.json").read_text("utf8"))
            if metadata.get("applicationId") != "com.pixiv.reader":
                errors.append(f"{folder}: unexpected applicationId")
            errors += check_mapping(folder / "outputs/mapping/release/mapping.txt")
    return errors


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release", action="store_true", help="另查两种 release 的 ABI 构建和混淆映射")
    errors = check(release=parser.parse_args().release)
    if errors:
        raise SystemExit("\n".join(errors))
    print("Android compatibility checks passed")
