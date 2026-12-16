"""Archive the current CHANGELOG.md before tagging; Android builds just copy the assets."""
import argparse
import json
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
TAG = re.compile(
    r"v(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)"
    r"(?:-(alpha|beta|rc)\.([1-9][0-9]?))?"
)


def version_code(tag):
    match = TAG.fullmatch(tag)
    if not match:
        raise ValueError(f"无效的版本标签：{tag}")
    major, minor, patch, channel, number = match.groups()
    suffix = {None: 999, "alpha": 0, "beta": 100, "rc": 200}[channel] + int(number or 0)
    code = (int(major) * 10000 + int(minor) * 100 + int(patch)) * 1000 + suffix
    if code > 2_100_000_000:
        raise ValueError(f"超出 Android versionCode 上限：{tag}")
    return code


def index_markdown(entries):
    # GitHub 的 tag 页面也能选起点，不依赖 main 或 Pages 是否已部署。
    visible, closed, starts = [], [], []
    stable_seen = False
    for entry in entries:
        tag = entry["tag"]
        if visible:
            starts.append((tag, visible[-1]["tag"].replace(".", "-")))
        if "-" not in tag:
            stable_seen = True
        elif stable_seen:
            closed.append(tag)
            continue
        visible.append(entry)

    lines = [
        f"# 更新历史 · 截至 {entries[0]['tag']}",
        "",
        "点选你**当前安装的版本**，从跳转处向下阅读到末尾。点版本号可看完整说明。",
        "正式版包含该周期的预览改动；从预览版升级时，可能看到已体验过的功能。",
        "",
    ]
    for title, preview in (("正式版", False), ("预发布版", True)):
        links = [f"[{tag[1:]}](#{anchor})" for tag, anchor in starts if ("-" in tag) == preview]
        if links:
            lines += [f"**{title}起点**：" + " · ".join(links), ""]
    if closed:
        lines += [
            "<details><summary>已计入正式版的历史预览记录</summary>",
            "",
            " · ".join(f"[{tag}]({tag}.md)" for tag in closed),
            "",
            "</details>",
            "",
        ]
    for entry in reversed(visible):
        tag, notes = entry["tag"], entry["notes"]
        lines.append(f'<a name="{tag.replace(".", "-")}"></a>')
        if notes:
            first = re.search(r"^[-*+] +(.+)$", notes, re.MULTILINE)
            title = first[1].split("：", 1)[0].replace("**", "") if first else ""
            title = title if len(title) <= 48 else title[:47] + "…"
            lines.append(f"**[{tag}]({tag}.md)**　{title}".rstrip())
        else:
            lines.append(f"**{tag}**　该版未留存更新说明。")
        lines.append("")
    return "\n".join(lines)


def artifacts(tag, notes):
    if not notes.get(tag) or tag != max(notes, key=version_code):
        raise ValueError("目标版本须为最新版本，且更新日志不能为空")
    entries = []
    for key in sorted(notes, key=version_code, reverse=True):
        text = notes[key]
        if text and len(text.encode("utf8")) > 100 * 1024:
            raise ValueError(f"{key} 更新说明超过 100 KiB")
        entries.append({"tag": key, "notes": text})
    history = json.dumps({"schemaVersion": 1, "entries": entries}, ensure_ascii=False, indent=2) + "\n"
    if len(history.encode("utf8")) > 2 * 1024 * 1024:
        raise ValueError("history.json 超出客户端 2 MiB 限制")
    return {f"{tag}.md": notes[tag] + "\n", "README.md": index_markdown(entries), "history.json": history}


def archive(tag, check, root=ROOT):
    version_code(tag)
    directory = root / "changelogs"
    notes = {p.stem: p.read_text("utf-8-sig").strip() or None for p in directory.glob("v*.md")}
    current = (root / "CHANGELOG.md").read_text("utf-8-sig").strip()
    if not check and tag in notes and current != notes[tag]:
        if subprocess.check_output(["git", "tag", "-l", tag], cwd=root).strip():
            raise ValueError(f"不能覆盖已发布版本 {tag} 的日志")
    notes[tag] = current
    for name, text in artifacts(tag, notes).items():
        path = directory / name
        if path.exists() and path.read_text("utf8") == text:
            continue
        if check:
            raise ValueError(f"{name} 未同步，请在打标签前运行 python scripts/archive_changelog.py {tag}")
        directory.mkdir(exist_ok=True)
        path.write_bytes(text.encode("utf8"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    parser.add_argument("--check", action="store_true", help="只验证归档，不写文件")
    args = parser.parse_args()
    try:
        archive(args.tag, args.check)
    except ValueError as error:
        raise SystemExit(str(error))
