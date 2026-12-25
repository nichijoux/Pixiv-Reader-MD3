"""检查独立跨平台工程的源码边界和多语言资源。无需 Gradle 或 Android SDK。"""
from collections import Counter
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = ("values", "values-en", "values-zh-rTW", "values-ja")
SHARED_UI = ("components", "browseui", "libraryui", "readerui")
PLATFORM = re.compile(
    r"(?m)^\s*import\s+(?:android|java|javax|kotlin\.jvm|okhttp3|retrofit2|org\.jetbrains\.skia"
    r"|androidx\.(?:activity|work|room|datastore|hilt)|com\.pixiv\.api)(?:\.|$)"
)
ANDROID_UI = re.compile(
    r"(?m)^\s*import\s+(?:androidx\.compose\.ui\.(?:res\.|platform\.Local(?:Context|Configuration|Resources|View)\b)"
    r"|com\.pixiv\.reader\.[\w.]+\.R\b)"
)
RAW_STRINGS = re.compile(r"\borg\.jetbrains\.compose\.resources\.(?:\*|(?:getString|stringResource)\b)")
DIRECT_CALL = re.compile(r"\bpixivRepository\s*\.\s*(?:api|webApi)\b")
PARAMETER = re.compile(r"%(?:([1-9]\d*)\$)?([dsf])")
JVM_FOLDER = r'from\(rootProject\.file\("(\.\./[^"]+/src/main/(?:java|kotlin))"\)\)'
JVM_INPUTS = re.compile(JVM_FOLDER + r'\s*\{\s*include\(((?:\s*"[^"]+\.kt"\s*,?)+)\s*\)\s*\}')


# 模块内相对包名，分别核对两端直接编译的目录和已经迁出的旧入口。
JVM_ROOTS = {
    ("feature/user", "desktopApp", "main"): ("state/OfflineChangelog",),
    ("feature/user", "desktopApp", "test"): ("state/OfflineChangelogTest",),
    ("core/common", "core/network", "main"): (
        "model/CardProjection",
        "model/NovelCardData",
        "parse/PixivUrlParser",
    ),
    ("core/data", "core/network", "main"): (
        "SeriesDetailCache",
        "SeriesDetailLoader",
        "UserBlockActions",
        "UserProfileMapper",
    ),
    ("core/network", "core/network", "main"): (
        "download/CancellableCall",
        "fanbox/FanboxBodyParser",
        "fanbox/FanboxDisplayMapper",
        "model/ComicDisplayMapper",
        "model/InboxMapper",
        "novel/NovelMarkerLookup",
        "search/SauceNaoParser",
        "search/SearchApi",
        "session/NetworkSettings",
        "session/WebSessionToken",
        "translate/TextTranslator",
        "translate/TranslationJvm",
        "update/ReleaseHistory",
    ),
    ("core/network", "core/network", "test"): (
        "fanbox/FanboxParsingTest",
        "search/SauceNaoParserTest",
        "search/SearchApiTest",
        "translate/TextTranslatorCancellationTest",
        "translate/TextTranslatorTest",
        "update/ReleaseHistoryTest",
    ),
}


def signature(text):
    return Counter((int(index or sequential), kind)
                   for sequential, (index, kind) in enumerate(PARAMETER.findall(text.replace("%%", "")), 1))


def strings(folder, errors):
    result = {}
    for path in sorted(folder.glob("*.xml")):
        for entry in ElementTree.parse(path).getroot():
            if entry.tag not in {"string", "plurals", "string-array"}:
                continue
            key = (entry.tag, entry.attrib["name"])
            if key in result:
                errors.append(f"{path}: duplicate {key[1]}")
            value = "".join(entry.itertext()).strip()
            if not value:
                errors.append(f"{path}: empty {key[1]}")
            result[key] = signature(value)
    return result


def check_resources(root, errors):
    original = strings(root / LANGUAGES[0], errors)
    for lang in LANGUAGES[1:]:
        translations = strings(root / lang, errors)
        for key in sorted(set(original) | set(translations)):
            if key not in original or key not in translations:
                errors.append(f"{root / lang}: inconsistent resource {key[1]}")
            elif original[key] != translations[key]:
                errors.append(f"{root / lang}: changed arguments for {key[1]}")
    return len(original)


def check_kotlin(path, source, errors):
    if {"commonMain", "commonTest"}.intersection(path.parts) and (PLATFORM.search(source) or ANDROID_UI.search(source)):
        errors.append(f"{path}: platform dependency in commonMain")
    if ("ViewModel" in source or "ViewModel" in path.stem) and DIRECT_CALL.search(source):
        errors.append(f"{path}: use the repository contract")
    if ("feature" in path.parts or set(SHARED_UI).intersection(path.parts)) and "androidx.work.WorkManager" in source:
        errors.append(f"{path}: use the download coordinator")


def tablet_labels(root, design, errors):
    """按与 tabletLabels 相同的规则检查系统专用覆盖、四套翻译和不可翻译常量。"""
    folders = [root / "app/src/main/res"]
    for parent in ("core", "feature"):
        folders.extend((root / parent).glob("*/src/main/res"))
    labels = {}
    fixed = {}
    for lang in LANGUAGES:
        current = {}
        for folder in sorted(folders):
            for xml in sorted((folder / lang).glob("*.xml")):
                for node in ElementTree.parse(xml).getroot().findall("string"):
                    key = node.attrib["name"]
                    if key in current:
                        errors.append(f"{xml}: duplicate tablet string {key}")
                    value = "".join(node.itertext()).strip()
                    if not value or len(node):
                        errors.append(f"{xml}: expected plain text for {key}")
                    current[key] = signature(value)
                    if lang == LANGUAGES[0] and node.get("translatable") == "false":
                        fixed[key] = current[key]
        if lang == LANGUAGES[0]:
            labels = current
        else:
            for key, value in fixed.items():
                current.setdefault(key, value)
            for key in sorted(labels.keys() | current.keys()):
                if current.get(key) != labels.get(key):
                    errors.append(f"{lang}: inconsistent tablet string or arguments for {key}")
        for filename, overlay in (("desktop.xml", False), ("platform.xml", True)):
            path = design / lang / filename
            for node in ElementTree.parse(path).getroot().findall("string"):
                key = node.attrib["name"]
                if overlay != (key in current):
                    errors.append(f"{path}: wrong tablet override for {key}")
                elif overlay and signature("".join(node.itertext())) != current[key]:
                    errors.append(f"{path}: changed tablet arguments for {key}")
    return set(labels)


def source_id(path, source):
    package = re.search(r"(?m)^package\s+([\w.]+)", source)
    return (package[1] if package else "", path.name)


def check_shared_ui(root, labels, errors, modules=SHARED_UI):
    """检查两端直接编译的界面，资源和平台导入不能依赖桌面构建改写。"""
    files = []
    shared = {}
    for module in modules:
        base = root / "multiplatform/core" / module / "src/commonMain/kotlin"
        views = sorted(base.rglob("*.kt"))
        if not views:
            errors.append(f"{base}: missing shared UI sources")
        for path in views:
            source = path.read_text(encoding="utf8")
            for line in source.splitlines():
                if RAW_STRINGS.search(line.split("//", 1)[0]):
                    errors.append(f"{path}: use localizedString for per-screen language overrides")
                if ANDROID_UI.match(line) or PLATFORM.match(line):
                    errors.append(f"{path}: platform dependency {line.strip()}")
            used = set(re.findall(r"\b(?:Res|\w*R)\.string\.(\w+)", source))
            for key in sorted(used - labels):
                errors.append(f"{path}: missing tablet string {key}")
            key = source_id(path, source)
            if key in shared:
                errors.append(f"{path}: duplicate shared source {key[1]} ({shared[key]})")
            else:
                shared[key] = path
                files.append(path)
    for folder in [root / "app", *(root / "core").glob("*"), *(root / "feature").glob("*")]:
        for path in (folder / "src/main/java").rglob("*.kt"):
            key = source_id(path, path.read_text(encoding="utf8"))
            if key in shared:
                errors.append(f"{path}: Android shadows shared source {shared[key]}")
    return files


def check_ui_build(config, errors):
    if re.search(r"\b(?:tabletSources|tabletViews|tabletReader)\b|src/main/(?:java|kotlin)", config):
        errors.append("Shared UI must compile commonMain directly without copying Android sources")


def check_jvm_inputs(base, config, errors):
    """每条生产源码的 Sync 通配符应恰好命中一份文件。测试资源不受此约束。"""
    sources = []
    groups = JVM_INPUTS.findall(config)
    if len(groups) != len(re.findall(JVM_FOLDER, config)):
        errors.append("Unverified JVM production source selection")
    for folder, patterns in groups:
        source = (base / folder).resolve()
        for pattern in re.findall(r'"([^"]+\.kt)"', patterns):
            matches = [p for p in source.glob(pattern) if p.is_file()]
            if len(matches) != 1:
                errors.append(f"{source}: {pattern} matched {len(matches)} production sources, expected 1")
            elif matches[0] in sources:
                errors.append(f"{matches[0]}: duplicate production input")
            else:
                sources.append(matches[0])
    return sources


def jvm_directory(kind):
    return "src/jvmShared/kotlin" if kind == "main" else "src/jvmSharedTest/kotlin"


def check_direct_paths(owner, kind, names, candidates, errors):
    locations = {}
    for path in candidates:
        locations.setdefault(path.name.casefold(), []).append(path)
    package = owner / jvm_directory(kind) / "com/pixiv/reader" / owner.parent.name / owner.name
    for name in names:
        required = package / (name + ".kt")
        found = locations.get(required.name.casefold(), [])
        if required not in found:
            errors.append(f"Missing shared JVM source: {required}")
        if len(found) > 1:
            errors.append(f"Duplicate shared JVM source {required.name}: {found}")


def check_direct_bindings(module, kind, android, desktop, errors):
    directory = jvm_directory(kind)
    android_link = f'sourceSets["{kind}"].kotlin.directories.add("{directory}")'
    desktop_link = f'kotlin.srcDir(rootProject.file("../{module}/{directory}"))'
    if android.count(android_link) != 1:
        errors.append(f"{module}: expected one Android {kind} registration for {directory}")
    blocks = re.findall(r'sourceSets\.' + kind + r'\s*\{([^{}]*)\}', desktop)
    if desktop.count(desktop_link) != 1 or not any(desktop_link in block for block in blocks):
        errors.append(f"{module}: expected one desktop {kind} registration for {directory}")


def direct_jvm_files(root, errors):
    files = []
    for (module, target, kind), names in JVM_ROOTS.items():
        owner = root / module
        host = root / "multiplatform" / target
        android = owner / "build.gradle.kts"
        desktop = host / "build.gradle.kts"
        check_direct_bindings(module, kind, android.read_text(encoding="utf8"), desktop.read_text(encoding="utf8"), errors)
        files.extend((android, desktop))
        direct = sorted((owner / jvm_directory(kind)).rglob("*.kt"))
        candidates = direct + list((owner / "src" / kind).rglob("*.kt")) + list((host / "src" / kind).rglob("*.kt"))
        check_direct_paths(owner, kind, names, candidates, errors)
        for path in direct:
            content = path.read_text(encoding="utf8")
            check_kotlin(path, content, errors)
            if re.search(r"(?m)^\s*import\s+(?:android\.|androidx\.(?!annotation\.)|com\.pixiv\.reader\.desktop\.)", content):
                errors.append(f"{path}: host-only import in shared JVM source")
        files.extend(direct)
    return files


def check(root=ROOT):
    base = root / "multiplatform"
    errors = []
    files = []
    strings_count = 0
    for module in sorted(base.glob("**/src")):
        if "build" in module.relative_to(base).parts or ".gradle" in module.parts:
            continue
        for sets in ("commonMain", "androidMain", "desktopMain", "main", "jvmShared", "commonTest", "jvmSharedTest"):
            source = module / sets
            for path in sorted(source.rglob("*.kt")):
                check_kotlin(path, path.read_text(encoding="utf8"), errors)
                files.append(path)
            resources = source / "composeResources"
            if resources.is_dir():
                strings_count += check_resources(resources, errors)
                files.extend(resources.rglob("*.xml"))
    design = base / "core/labels/src/desktopLabels"
    strings_count += check_resources(design, errors)
    files.extend(design.rglob("*.xml"))
    if not strings_count:
        errors.append("No localized resources found")
    labels = {key for kind, key in strings(design / LANGUAGES[0], []) if kind == "string"}
    android = tablet_labels(root, design, errors)
    strings_count += len(android - labels)
    check_shared_ui(root, android, errors)
    builds = [base / "build.gradle.kts"]
    builds.extend(base / "core" / name / "build.gradle.kts" for name in SHARED_UI)
    builds.extend((base / "feature").glob("*/build.gradle.kts"))
    for build in builds:
        check_ui_build(build.read_text(encoding="utf8"), errors)
        files.append(build)
    for module in ("core/network", "desktopApp"):
        build = base / module / "build.gradle.kts"
        config = build.read_text(encoding="utf8")
        if module == "core/network":
            if "../feature/" in config or "SearchApi.kt" in config:
                errors.append(f"{build}: network must not copy feature or search sources")
            if "../core/network/src/jvmShared/kotlin" not in config:
                errors.append(f"{build}: compile shared network sources directly")
        files.extend(check_jvm_inputs(base, config, errors))
        files.append(build)
    files.extend(direct_jvm_files(root, errors))
    # Git 中未跟踪且被忽略的源码不会进入全新检出。
    visible = subprocess.check_output(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z", "--", "multiplatform", "core", "feature", "app"],
        cwd=root).decode("utf8").split("\0")
    missing = {p.relative_to(root).as_posix() for p in files} - set(visible)
    errors.extend(f"Ignored source: {path}" for path in sorted(missing))
    return errors, strings_count


if __name__ == "__main__":
    problems, count = check()
    if problems:
        raise SystemExit("\n".join(problems))
    print(f"Multiplatform sources OK, {count} localized keys in {len(LANGUAGES)} languages")
