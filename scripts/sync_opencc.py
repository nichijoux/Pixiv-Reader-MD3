"""从 BYVoid 官方发布包生成离线简繁词典，普通构建不需要联网或运行本脚本。"""

import argparse
import hashlib
import io
import json
import struct
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZipFile


VERSION = "1.4.2"
SHA256 = "9ea0d303219b34d014d5c116677b5d325043beafb2c8a62ee889ca67f4d054a5"
SOURCE = "https://github.com/BYVoid/OpenCC"
URL = f"{SOURCE}/releases/download/ver.{VERSION}/opencc-v{VERSION}-resources.zip"
OUTPUT = Path(__file__).resolve().parents[1] / "core/novel/src/main/resources/opencc"


def load_entries(archive, names):
    entries = {}
    for name in names:
        for line in archive.read(name).decode("utf-8-sig").splitlines():
            if not line or line.startswith("#"):
                continue
            key, candidates = line.split("\t")
            entries.setdefault(key, candidates.split(" ", 1)[0])
    return entries


def encode_trie(entries):
    # 以 UTF-16 码元建树，Android 可直接按字符串下标匹配，不切子串。
    children = [{}]
    targets = [b""]
    for key, value in entries.items():
        node = 0
        for (unit,) in struct.iter_unpack(">H", key.encode("utf-16-be")):
            if unit not in children[node]:
                children[node][unit] = len(children)
                children.append({})
                targets.append(b"")
            node = children[node][unit]
        targets[node] = value.encode("utf-16-be")

    # 广度优先排列，兄弟节点按码元有序。子节点数和译文长度的前缀和即两张偏移表。
    data = bytearray(struct.pack(">4sI", b"PRD1", len(children)))
    values = bytearray()
    queue = [(0, 0)]
    for unit, node in queue:
        data.extend(struct.pack(">HHB", unit, len(children[node]), len(targets[node]) // 2))
        values.extend(targets[node])
        queue.extend(sorted(children[node].items()))
    return data + values


def compile_tables(archive):
    manifest = json.loads(archive.read("opencc-resource-manifest.json"))
    if manifest["source_url"] != SOURCE or manifest["source_dirty"]:
        raise ValueError("OpenCC 资源清单来源不符")
    for name, entry in manifest["entries"].items():
        if hashlib.sha256(archive.read(name)).hexdigest() != entry["sha256"]:
            raise ValueError(f"{name} 校验失败")

    tables = {}
    for mode in ("s2t", "t2s"):
        config = json.loads(archive.read(f"{mode}.json"))
        normalizer, = config["normalization"]
        step, = config["conversion_chain"]
        phrases, *characters = step["dict"]["dicts"]
        if (normalizer["dict"]["file"] != "CJK_Compatibility_Ideographs.txt"
                or "segmentation" in config or step["dict"]["match_policy"] != "short_circuit"):
            raise ValueError(f"{mode} 的转换流程已改变，请核对上游配置")
        if phrases["type"] == "group" and phrases["match_policy"] != "union":
            raise ValueError(f"{mode} 的词组匹配策略已改变")
        # 与官方 CLI 默认设置一致，跳过可能显示为缺字方框的扩展字表。
        words = load_entries(archive, [d["file"] for d in phrases.get("dicts", [phrases])])
        chars = load_entries(archive, [d["file"] for d in characters if not d.get("may_output_tofu")])
        if any(len(k) < 2 for k in words) or any(len(k) != 1 for k in chars):
            raise ValueError(f"{mode} 词组与单字表无法合并为最长前缀匹配")
        tables[mode] = encode_trie(words | chars)
    tables["normalize"] = encode_trie(load_entries(archive, ["CJK_Compatibility_Ideographs.txt"]))
    return tables


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, help="使用已下载的官方资源 ZIP")
    parser.add_argument("--check", action="store_true", help="只比对已提交的索引")
    args = parser.parse_args()
    if args.archive:
        data = args.archive.read_bytes()
    else:
        with urlopen(URL, timeout=60) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != SHA256:
        raise ValueError("OpenCC 资源包 SHA-256 不匹配")
    with ZipFile(io.BytesIO(data)) as archive:
        tables = compile_tables(archive)
    for name, table in tables.items():
        path = OUTPUT / f"{name}.bin"
        if args.check:
            if path.read_bytes() != table:
                raise ValueError(f"{path.name} 与官方词典不一致")
        else:
            path.write_bytes(table)
        print(f"OpenCC {VERSION} {path.name} {len(table)} bytes")


if __name__ == "__main__":
    main()
