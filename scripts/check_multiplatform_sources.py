"""检查独立跨平台工程的源码边界和多语言资源。无需 Gradle 或 Android SDK。"""
from collections import Counter
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = ("values", "values-en", "values-zh-rTW", "values-ja")
PLATFORM = re.compile(
    r"(?m)^\s*import\s+(?:android|java|javax|kotlin\.jvm|okhttp3|retrofit2|org\.jetbrains\.skia"
    r"|androidx\.(?:activity|work|room|datastore|hilt)|com\.pixiv\.api)(?:\.|$)"
)
DIRECT_CALL = re.compile(r"\bpixivRepository\s*\.\s*(?:api|webApi)\b")
PARAMETER = re.compile(r"%(?:([1-9]\d*)\$)?([dsf])")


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
    if "commonMain" in path.parts and PLATFORM.search(source):
        errors.append(f"{path}: platform dependency in commonMain")
    if ("ViewModel" in source or "ViewModel" in path.stem) and DIRECT_CALL.search(source):
        errors.append(f"{path}: use the repository contract")
    if "feature" in path.parts and "androidx.work.WorkManager" in source:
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


def check_tablet_sources(root, config, labels, errors):
    """校验平板组件清单和宿主导入映射，避免 Gradle 的 include 忽略改名的文件。"""
    block = re.search(r"(?ms)^val tabletSources\s*=\s*mapOf\((.*?)^\)", config)
    if block is None:
        errors.append("Missing tabletSources map in multiplatform/build.gradle.kts")
        return []
    modules = re.findall(r'"([\w/]+)"\s+to\s+listOf\(([^)]*)\)', block.group(1))
    if not modules or len(modules) != block.group(1).count("listOf("):
        errors.append("Unrecognized tabletSources declaration")
        return []
    imports = set(re.findall(r'^\s*"(import [^"]+)"(?:,| ->)', config, re.MULTILINE))
    declared = set()
    files = []
    indexes = {}
    for module, names in modules:
        base = root / module / "src/main/java"
        if base not in indexes:
            index = indexes[base] = {}
            for path in base.rglob("*.kt"):
                index.setdefault(path.stem, []).append(path)
        for name in re.findall(r'"(\w+)"', names):
            if (module, name) in declared:
                errors.append(f"{module}: duplicate tablet source {name}.kt")
                continue
            declared.add((module, name))
            matches = indexes[base].get(name, [])
            if len(matches) != 1:
                errors.append(f"{module}: expected one {name}.kt, found {len(matches)}")
                continue
            path = matches[0]
            files.append(path)
            source = path.read_text(encoding="utf8")
            for line in source.splitlines():
                special = re.match(r"import (?:androidx\.compose\.ui\.res\.|com\.pixiv\.reader\.[\w.]+\.R\b)", line)
                if (special or PLATFORM.match(line)) and line not in imports:
                    errors.append(f"{path}: unmapped tablet {line}")
            for key in sorted(set(re.findall(r"\b\w*R\.string\.(\w+)", source)) - labels):
                errors.append(f"{path}: missing tablet string {key}")
    return files


def check(root=ROOT):
    base = root / "multiplatform"
    errors = []
    files = []
    strings_count = 0
    for module in sorted(base.glob("**/src")):
        if "build" in module.relative_to(base).parts or ".gradle" in module.parts:
            continue
        for sets in ("commonMain", "androidMain", "desktopMain", "main"):
            source = module / sets
            for path in sorted(source.rglob("*.kt")):
                check_kotlin(path, path.read_text(encoding="utf8"), errors)
                files.append(path)
            resources = source / "composeResources"
            if resources.is_dir():
                strings_count += check_resources(resources, errors)
                files.extend(resources.rglob("*.xml"))
    if not strings_count:
        errors.append("No localized resources found")
    design = base / "core/design/src/commonMain/composeResources"
    labels = {key for kind, key in strings(design / LANGUAGES[0], []) if kind == "string"}
    android = tablet_labels(root, design, errors)
    strings_count += len(android - labels)
    labels.update(android)
    config = (base / "build.gradle.kts").read_text(encoding="utf8")
    files.extend(check_tablet_sources(root, config, labels, errors))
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
