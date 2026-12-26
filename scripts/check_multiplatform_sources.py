"""检查独立跨平台工程的源码边界和多语言资源。无需 Gradle 或 Android SDK。"""
import argparse
from collections import Counter
import json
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
    folders = [root / "app/src/main/res", design.parent / "sharedLabels"]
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


# 同步只保留构建时确实需要的外部归档、资源和 Android 测试样例。
SYNC_TASKS = {
    "extractOAuth": ("lib/pixivapi/desktop", "从登录 AAR 中提取 JVM 字节码", "DesktopOAuthTest"),
    "previewArt": ("multiplatform/feature/library", "将 Android 矢量图交给 Compose 资源编译器", "WindowFlowTest"),
    "tabletSamples": ("multiplatform/desktopApp", "共用平板场景及测量样例，隔离设备测试", "TabletRenderTest"),
}


def sync_inputs(root, task, config, errors):
    if task == "extractOAuth":
        if 'include("classes.jar")' not in config or "oauthArchive.singleFile" not in config:
            errors.append("Unexpected OAuth archive selection")
        return ["libs.pixiv.login@aar!/classes.jar"]
    if task == "tabletSamples":
        folder = root / "app/src/androidTest/java"
        result = []
        for name in ("TabletSceneData.kt", "TabletTextMetrics.kt"):
            matches = list(folder.rglob(name))
            if len(matches) != 1 or config.count(f'"**/{name}"') != 1:
                errors.append(f"Expected one Android test sample {name}")
            result.extend(matches)
        if 'kotlin.srcDir(tabletSamples)' not in config or not re.search(
                r'sourceSets\.test\s*\{[^{}]*kotlin\.srcDir\(tabletSamples\)', config):
            errors.append("Tablet samples must belong to desktop tests")
    else:
        result = sorted((root / "feature/onboarding/src/main/res/drawable").glob("preview_illust_*.xml"))
        if not result or "drawable/preview_illust_*.xml" not in config:
            errors.append("Missing onboarding artwork")
        for layer in ("background", "foreground"):
            file = root / f"app/src/main/res/drawable/ic_launcher_{layer}.xml"
            if not file.is_file() or f"drawable/{file.name}" not in config:
                errors.append(f"Missing preview artwork: {file}")
            result.append(file)
    return [p.relative_to(root).as_posix() for p in result]


def registered_core(config, errors):
    rows = re.findall(r'^\s*"(:core:\w+)"\s+to\s+(?:emptySet(?:<String>)?|setOf)\(([^)]*)\)', config, re.M)
    edges = {name: re.findall(r'"([^"]+)"', values) for name, values in rows}
    required = {":core:" + name for name in ("models", "interaction", "labels", *SHARED_UI)}
    if len(rows) != len(edges) or edges.keys() != required:
        errors.append("Inconsistent shared core registration")
    for key, targets in edges.items():
        if not set(targets) <= required or key in targets:
            errors.append(f"Invalid shared dependency: {key} -> {targets}")
    return edges


def fixture_roles(config, desktop):
    """只把明确登记在测试源集中的样例视为测试输入。"""
    config = re.sub(r"(?m)^\\s*//.*$", "", config)
    if desktop:
        scopes = [("test", body) for body in re.findall(r"sourceSets\.test\s*\{([^{}]*)}", config)]
    else:
        scopes = re.findall(r'sourceSets\["(test|androidTest)"\]([^\n]+)', config)
        for kinds, body in re.findall(r'for \(name in listOf\(([^)]*)\)\) \{([^{}]*)}', config):
            if "sourceSets[name]" in body:
                scopes.extend((kind, body) for kind in re.findall(r'"(test|androidTest)"', kinds))
    return {(name, kind) for kind, body in scopes for name in re.findall(r'checks/fixtures/(\w+)', body)}


def build_inventory(root, errors):
    base = root / "multiplatform"
    registry = root / "gradle/shared-core.settings.gradle.kts"
    edges = registered_core(registry.read_text(encoding="utf8"), errors)
    for parent, prefix in ((root, ""), (base, "../")):
        settings = (parent / "settings.gradle.kts").read_text(encoding="utf8")
        build = (parent / "build.gradle.kts").read_text(encoding="utf8")
        if settings.count(f'apply(from = "{prefix}gradle/shared-core.settings.gradle.kts")') != 1:
            errors.append(f"{parent}: shared settings must be loaded exactly once")
        if not all(fragment in build for fragment in (
                'gradle.extra["sharedCore"]', 'in sharedCore ->', 'in sharedUi)',
                f'file("{prefix}compose_stability.conf")', 'stabilityConfigurationFiles.add(stabilityConfig)',
                'inputs.file(stabilityConfig).withPropertyName("composeStability")')):
            errors.append(f"{parent}: missing shared dependencies or Compose stability inputs")
    stability = root / "compose_stability.conf"
    if not stability.is_file() or not stability.stat().st_size:
        errors.append("Missing Compose stability configuration")

    def files(folder):
        return [p.relative_to(root).as_posix() for p in sorted(folder.rglob("*")) if p.is_file()]

    projects = {}
    for name, allowed in edges.items():
        module = base / name[1:].replace(":", "/")
        config = (module / "build.gradle.kts").read_text(encoding="utf8")
        dependencies = re.findall(r'\b(?:api|implementation)\(project\("([^"]+)"\)\)', config)
        if not set(dependencies) <= set(allowed):
            errors.append(f"{name}: unexpected production dependency {dependencies}")
        projects[name] = dict(allowed=allowed, dependencies=dependencies, inputs=files(module / "src"))

    direct = [dict(android=owner, desktop=target, sourceSet=kind, inputs=files(root / owner / jvm_directory(kind)))
              for owner, target, kind in JVM_ROOTS]
    fixtures = {d.name: dict(inputs=files(d), android=[], desktop=[])
                for d in sorted((base / "checks/fixtures").iterdir()) if d.is_dir()}
    sync = {}
    modules = [root / "app", base / "desktopApp", base / "sharedApp", root / "lib/pixivapi/desktop"]
    for parent in (root, base):
        for family in ("core", "feature"):
            modules.extend(sorted((parent / family).glob("*")))
    for module in modules:
        build = module / "build.gradle.kts"
        if not build.is_file():
            continue
        path = module.relative_to(root).as_posix()
        config = build.read_text(encoding="utf8")
        desktop = base in module.parents
        roles = fixture_roles(config, desktop)
        references = re.findall(r'checks/fixtures/(\w+)', config)
        if set(references) != {name for name, kind in roles} or len(references) != len(set(references)):
            errors.append(f"{path}: unexpected fixture registration")
        for name, kind in sorted(roles):
            if name not in fixtures:
                errors.append(f"{path}: missing fixture {name}")
            else:
                fixtures[name]["desktop" if desktop else "android"].append(f"{path}/{kind}")
        for task in re.findall(r'tasks\.register<Sync>\("([^"]+)"\)', config):
            if task not in SYNC_TASKS or SYNC_TASKS[task][0] != path or task in sync:
                errors.append(f"{path}: unexpected Sync task {task}")
                continue
            _, reason, test = SYNC_TASKS[task]
            sync[task] = dict(owner=path, reason=reason, test=test, inputs=sync_inputs(root, task, config, errors))
    if sync.keys() != SYNC_TASKS.keys():
        errors.append("Missing shared resource or fixture Sync task")
    if set(fixtures) != {"backup", "download", "export", "network", "paging", "reading"}:
        errors.append("Incomplete shared fixtures")
    for name, item in fixtures.items():
        if not all(item.values()):
            errors.append(f"{name}: shared fixture lacks inputs or a test owner")
    return dict(projects=projects, jvm=direct, fixtures=fixtures, sync=sync, stability=stability.name)


def check(root=ROOT, inventory=None):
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
    files.extend((design.parent / "sharedLabels").rglob("*.xml"))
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
        if check_jvm_inputs(base, config, errors):
            errors.append(f"{module}: production must compile JVM sources directly")
        files.append(build)
    files.extend(direct_jvm_files(root, errors))
    inputs = build_inventory(root, errors)
    if inventory is not None:
        inventory.update(inputs)
    files.extend(root / name for name in ("compose_stability.conf", "gradle/shared-core.settings.gradle.kts"))
    files.extend(root / name for group in inputs["fixtures"].values() for name in group["inputs"])
    files.extend(root / name for group in inputs["sync"].values() for name in group["inputs"] if "!/" not in name)
    # Git 中未跟踪且被忽略的源码不会进入全新检出。
    visible = subprocess.check_output(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z", "--", "multiplatform", "core", "feature", "app", "gradle", "compose_stability.conf"],
        cwd=root).decode("utf8").split("\0")
    missing = {p.relative_to(root).as_posix() for p in files} - set(visible)
    errors.extend(f"Ignored source: {path}" for path in sorted(missing))
    return errors, strings_count


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--inventory", action="store_true", help="输出两套工程的共享输入和归属 JSON")
    args = parser.parse_args()
    inventory = {}
    problems, count = check(inventory=inventory)
    if problems:
        raise SystemExit("\n".join(problems))
    if args.inventory:
        print(json.dumps(inventory, indent=2, sort_keys=True))
    else:
        print(f"Multiplatform sources OK, {count} localized keys in {len(LANGUAGES)} languages")
