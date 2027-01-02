"""核验持久化的 Worker 标识和共享模型的字段。只读，不需要设备、网络或签名文件。"""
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
# 迁移前由 @Keep 保护。Gson 读取已保存的搜索和翻译设置时，字段与枚举名仍是原始键。
SEARCH = "com.pixiv.reader.feature.discover.state."
TRANSLATE = "com.pixiv.reader.core.network.translate."
BACKUP = "com.pixiv.reader.core.common.model."
MODEL_FIELDS = {
    BACKUP + "LocalBackupDocument": (
        "schemaVersion appVersion exportedAt preferences browseHistory readLater searchHistory readingProgress"
    ),
    BACKUP + "BackupHistoryItem": "targetType targetId title coverUrl payloadJson viewedAt",
    BACKUP + "BackupReadLaterItem": "targetType targetId title coverUrl payloadJson addedAt",
    BACKUP + "BackupSearchHistoryItem": "keyword searchedAt",
    BACKUP + "BackupReadingProgressItem": "novelId seriesId title coverUrl chapterOrder charOffset percentage updatedAt",
    BACKUP + "BackupCard": (
        "id title coverUrl kind width height pageCount originalUrls authorId authorName authorAvatarUrl publishDate "
        "seriesTitle seriesId favoriteCount bookmarks wordCount tags serverMuted isR18 isAi"
    ),
    "com.pixiv.reader.core.datastore.PreferencesBackupSnapshot": (
        "appFontScale appFontFollowsSystem readerFontSize readerLineSpacing mutedTags blockedTargets blockedUsers"
    ),
    SEARCH + "SearchType": "ILLUST NOVEL USER",
    SEARCH + "AiFilter": "ALL HUMAN_ONLY AI_ONLY",
    SEARCH + "R18Filter": "ALL SAFE_ONLY R18_ONLY",
    SEARCH + "SavedSearch": "keyword type filters",
    SEARCH + "SearchFilters": (
        "sort searchTarget bookmarkNumMin keywordUsersBucket tool genre lang durationBucket startDate endDate "
        "aiType r18Mode ratioPattern resolutionBucket contentType bodyLengthUnit bodyLengthMin bodyLengthMax "
        "isOriginalOnly isReplaceableOnly"
    ),
    TRANSLATE + "LlmPreset": "name baseUrl apiKey model systemPrompt",
    TRANSLATE + "TranslationSettings": (
        "provider targetLanguage libreEndpoint libreApiKey llmBaseUrl llmApiKey llmModel llmSystemPrompt llmPresets"
    ),
}
ANDROID = "{http://schemas.android.com/apk/res/android}"


def check_mapping(path, models=None):
    models = models or {}
    required = (*WORKERS, *models)
    found = set()
    errors = []
    current = None
    with path.open(encoding="utf8") as lines:
        for line in lines:
            if line.startswith("com.pixiv.reader."):
                original, _, target = line.strip().partition(" -> ")
                if original in required and target == original + ":":
                    found.add(original)
                current = original if original in models else None
            elif current and not line.startswith("#"):
                if not line[0].isspace():
                    current = None
                elif "(" not in line and " -> " in line:
                    member, target = line.strip().split(" -> ", 1)
                    name = member.split()[-1]
                    if name in models[current].split() and target != name:
                        errors.append(f"{path}: renamed {current}.{name} to {target}")
    errors.extend(f"{path}: changed or removed {name}" for name in required if name not in found)
    return errors


def check_model_seeds(path, models=MODEL_FIELDS):
    # mapping.txt 会省略未改名的字段，另查 R8 实际命中的保留清单。
    missing = {(model, field) for model, fields in models.items() for field in fields.split()}
    with path.open(encoding="utf8") as lines:
        for line in lines:
            owner, _, member = line.partition(": ")
            if owner in models and member and "(" not in member:
                missing.discard((owner, member.split()[-1]))
    return [f"{path}: missing keep rule for {owner}.{field}" for owner, field in sorted(missing)]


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
    # 下载页没有作品 ID，不能继承其他 host 所在过滤器的路径限制。
    for intent in application.findall("activity/intent-filter"):
        data = intent.findall("data")
        if not any(e.get(ANDROID + "scheme") == "pixiv" and e.get(ANDROID + "host") == "downloads" for e in data):
            continue
        actions = {e.get(ANDROID + "name") for e in intent.findall("action")}
        categories = {e.get(ANDROID + "name") for e in intent.findall("category")}
        if ("android.intent.action.VIEW" in actions and
                {"android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"} <= categories and
                not any(key.startswith(ANDROID + "path") for e in data for key in e.attrib)):
            break
    else:
        errors.append("Missing pixiv://downloads route without a path")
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
            output = folder / "outputs/mapping/release"
            errors += check_mapping(output / "mapping.txt", MODEL_FIELDS)
            errors += check_model_seeds(output / "seeds.txt")
    return errors


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release", action="store_true", help="另查两种 release 的 ABI 构建和混淆映射")
    errors = check(release=parser.parse_args().release)
    if errors:
        raise SystemExit("\n".join(errors))
    print("Android compatibility checks passed")
