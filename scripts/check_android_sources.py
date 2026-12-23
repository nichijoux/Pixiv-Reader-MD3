"""Check localized Android resources and prevent new UI/data boundary violations."""
import os
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree


def resources(directory):
    return {
        (node.tag, node.attrib["name"])
        for file in directory.glob("*.xml")
        for node in ElementTree.parse(file).getroot()
        if node.tag in {"string", "plurals", "string-array"}
        and node.get("translatable") != "false"
    }


def check_sources():
    errors = []
    base = os.environ.get("BASE_SHA")
    if base:
        subprocess.run(["git", "cat-file", "-e", f"{base}^{{commit}}"], check=True)
    for module in re.findall(r'include\(":(.*?)"\)', Path("settings.gradle.kts").read_text("utf8")):
        main = Path(module.replace(":", "/")) / "src/main"
        res = main / "res"
        default = resources(res / "values")
        for lang in ("values-en", "values-zh-rTW", "values-ja"):
            translated = resources(res / lang)
            for kind, key in sorted(default ^ translated):
                missing = "values" if (kind, key) in translated else lang
                errors.append(f"{res / missing}: missing {kind} {key}")

        for file in main.rglob("*.kt"):
            source = file.read_text("utf8")
            if (module.startswith("feature:") or module in {"core:ui", "core:detail", "core:comment", "core:ranking"}):
                if re.search(r"\bandroidx\.work\.WorkManager\b", source):
                    errors.append(f"{file}: use the download coordinator")
            if base and "ViewModel" in file.stem:
                previous = subprocess.run(
                    ["git", "show", f"{base}:{file.as_posix()}"],
                    capture_output=True, encoding="utf8",
                )
                calls = re.compile(r"\bpixivRepository\s*\.\s*(?:api|webApi)\b")
                if len(calls.findall(source)) > len(calls.findall(previous.stdout)):
                    errors.append(f"{file}: move new API calls to a repository")
    return errors


if __name__ == "__main__":
    failures = check_sources()
    if failures:
        raise SystemExit("\n".join(failures))
    print("Android source checks passed")
