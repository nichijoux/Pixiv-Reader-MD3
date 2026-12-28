"""运行离线桌面基准。先用 JDK 21 构建 :desktopApp:createDistributable。"""

import argparse
from concurrent.futures import ThreadPoolExecutor
import ctypes
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import statistics
import subprocess
import tempfile
import threading
import time
import zipfile

BASE = Path(__file__).resolve().parents[1] / "desktopApp" / "build"
CASES = ("cache-100", "cache-1000", "cache-10000", "cache-full",
         "downloads-10", "downloads-100", "downloads-1000", "waterfall", "zoom", "animation", "series")
PROBES = ("hits", "startup", "batch-10", "batch-100", "loop")
COMPONENTS = ("skeleton", "hidden", "removed", "selection", "cards", "comments", "reply", "draft", "pill")
COMPOSE = COMPONENTS + ("animation", "downloads-100", "downloads-1000", "zoom")


def memory(process):
    """返回当前工作集和进程启动以来的高水位，单位为 MiB。"""
    if os.name == "nt":
        # 仅在 Windows x64 读取 PROCESS_MEMORY_COUNTERS 的前两个 SIZE_T。
        data = ctypes.create_string_buffer(72)
        if not ctypes.windll.kernel32.K32GetProcessMemoryInfo(
                ctypes.c_void_p(int(process._handle)), data, len(data)):
            raise ctypes.WinError()
        peak, current = (ctypes.c_size_t.from_buffer(data, pos).value for pos in (8, 16))
        return current / 2**20, peak / 2**20
    rows = Path(f"/proc/{process.pid}/status").read_text().splitlines()
    values = {row.split(":")[0]: int(row.split()[1]) / 1024 for row in rows if row.startswith(("VmRSS:", "VmHWM:"))}
    return values["VmRSS"], values["VmHWM"]


def check_series(assets, root):
    # 在被测进程退出后逐项核对，排除校验本身的内存及 ZIP 时间戳差异。
    files = list((root / "out").rglob("*.docx"))
    picture = (assets / "chapter.jpg").read_bytes()
    hashes = set()
    for file in files:
        digest = hashlib.sha256()
        with zipfile.ZipFile(file) as book:
            if len(book.namelist()) != 53:
                raise ValueError("DOCX 条目数不符")
            for name in sorted(book.namelist()):
                digest.update(name.encode())
                digest.update(book.read(name))
            xml = book.read("word/document.xml")
            pos = 0
            for i in range(1, 49):
                pos = xml.index(f"chapter-{i}<".encode(), pos) + 1
                if book.read(f"word/media/image{i}.jpeg") != picture:
                    raise ValueError(f"第 {i} 章插图改变")
        hashes.add(digest.hexdigest())
    if len(files) != 2 or len(hashes) != 1:
        raise ValueError("两次导出不一致")
    return hashes.pop()


def run(java, case, assets, root, launch=None, trace=False):
    history = case.split("-")[1] if case.startswith("downloads-") else "0"
    if launch != "repeat":
        shutil.copytree(assets / f"history-{history}", root, dirs_exist_ok=True)
    if case.startswith("cache-") or case in ("waterfall", "hits"):
        size = "1000" if case == "hits" else "10000" if case == "waterfall" else case.split("-")[1]
        shutil.copyfile(assets / f"preview-{size}.db", root / "accounts/37/previews.db")
    # 两个独立 JVM 共用本轮的临时数据目录，不能读到用户字体或上一轮的缓存。
    command = [java[0], f"-Duser.home={root}", *java[1:], case, str(assets), str(root)]
    env = dict(os.environ, LOCALAPPDATA=str(root), XDG_DATA_HOME=str(root), XDG_CACHE_HOME=str(root))
    sample_memory = not trace and not case.startswith("cache-") and case not in PROBES
    records = []
    with subprocess.Popen(command, cwd=root, stdout=subprocess.PIPE, text=True, encoding="utf8", env=env) as process:
        peak = 0
        stop = threading.Event()

        def observe():
            nonlocal peak
            while not stop.wait(0.01):
                try:
                    peak = max(peak, memory(process)[0])
                except (OSError, KeyError):
                    # 进程退出时 Linux 可能先移除 VmRSS，再让父进程收到退出状态。
                    if stop.wait(0.1) or process.poll() is not None:
                        return
                    raise

        pool = ThreadPoolExecutor(max_workers=1)
        sampler = pool.submit(observe) if sample_memory else None
        try:
            for line in process.stdout:
                if line.startswith("ENTER"):
                    if sample_memory:
                        start = memory(process)[0]
                elif line.startswith("LEFT"):
                    if sample_memory:
                        left, high = memory(process)
                        measured = max(peak, left)
                elif line.startswith("SAMPLE "):
                    _, phase, *fields = line.split()
                    row = dict(field.split("=") for field in fields)
                    metrics = {key: round(float(value), 4) for key, value in row.items()}
                    if trace:
                        metrics = {k: v for k, v in metrics.items() if k.startswith(("first.", "repeat."))}
                        if "repeat.changes" not in metrics:
                            raise ValueError(f"{case} 未记录组合提交")
                    if sample_memory:
                        metrics.update(startMiB=round(start, 1), peakMiB=round(measured, 1), highMiB=round(high, 1),
                                       leftMiB=round(left, 1), gcMiB=round(memory(process)[0], 1))
                        peak = 0
                    records.append(dict(case=case, phase=launch or phase, **metrics))
                    if phase == "warm":
                        stop.set()
                else:
                    print(line.rstrip())
        finally:
            stop.set()
            pool.shutdown()
            if sampler is not None:
                sampler.result()
        expected = [launch] if launch else ["cold", "warm"]
        if process.wait() or [r["phase"] for r in records] != expected:
            raise RuntimeError(f"测量失败 {case}")
    if case.startswith("cache-") and any(row["writeN"] != row["lockedN"] for row in records):
        raise ValueError(f"{case} 写入次数和持锁事务样本数不一致")
    if case == "series":
        digest = check_series(assets, root)
        for row in records:
            row["docx"] = digest
    return records


def summary(rows):
    for case in dict.fromkeys(r["case"] for r in rows):
        for phase in (("first", "repeat") if case == "startup" else ("cold", "warm")):
            group = [r for r in rows if r["case"] == case and r["phase"] == phase]
            parts = []
            for key in group[0]:
                if key == "docx":
                    if len({row[key] for row in group}) != 1:
                        raise ValueError("不同轮次的内容不一致")
                    parts.append("docx=" + group[0][key])
                    continue
                if key in ("case", "phase", "round"):
                    continue
                values = [row[key] for row in group]
                parts.append(f"{key}={statistics.median(values):.4g}[{min(values):.4g},{max(values):.4g}]")
            print(case, phase, f"n={len(group)}", *parts)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rounds", type=int, default=5)
    parser.add_argument("--cases", nargs="+", choices=CASES + PROBES + COMPONENTS)
    parser.add_argument("--compose", choices=("trace", "timing"), help="重组场景分别采集函数进入与提交，或耗时与内存")
    parser.add_argument("--name", default=time.strftime("%Y%m%d-%H%M%S"))
    parser.add_argument("--extra", help="当前平台对应的原生库 JAR 类路径")
    parser.add_argument("--fixed-scroll", action="store_true", help="瀑布流可点击满一秒再开始滚动")
    args = parser.parse_args()
    args.cases = args.cases or (COMPOSE if args.compose else CASES)
    if args.compose and not set(args.cases) <= set(COMPOSE):
        parser.error("--compose 仅支持 " + ", ".join(COMPOSE))
    if args.rounds < 1 or not args.name.replace("-", "").replace("_", "").isalnum():
        parser.error("请指定有效的轮次和报告名")
    image = BASE / "compose/binaries/main/app/PixivReader"
    app = image / ("app" if (image / "app").is_dir() else "lib/app")
    tests = BASE / "classes/kotlin/test"
    if not any(app.glob("desktopApp-*.jar")) or not tests.is_dir():
        parser.error("请先执行 :desktopApp:createDistributable")
    cp = os.pathsep.join(filter(None, [args.extra, str(app / "*"), str(tests)]))
    reports = BASE / "reports/performance"
    reports.mkdir(parents=True, exist_ok=True)
    report = reports / f"{args.name}.jsonl"
    rows = []
    print(platform.platform(), "1280x800 @1x", report)
    subprocess.run(["java", "-version"], check=True)
    with report.open("x", encoding="utf8") as out, tempfile.TemporaryDirectory(prefix="pixiv-perf-") as tmp:
        assets = Path(tmp)
        java = ["java", "-Xms128m", "-Xmx768m", "-XX:+UseG1GC", "-XX:ActiveProcessorCount=4",
                "-Djava.awt.headless=true", f"-Djava.io.tmpdir={tmp}",
                f"-Dcompose.application.resources.dir={app / 'resources'}"]
        if not args.extra:
            java.append(f"-Dskiko.library.path={app}")
        if args.fixed_scroll:
            java.append("-Dpixiv.perf.fixedScroll=true")
        if args.compose:
            java.append(f"-Dpixiv.perf.compose={args.compose}")
        java += ["-cp", cp, "com.pixiv.reader.desktop.DesktopPerformance"]
        subprocess.run([java[0], f"-Duser.home={tmp}", *java[1:], "prepare", tmp, *args.cases], cwd=tmp, check=True)
        for i in range(1, args.rounds + 1):
            for case in args.cases:
                print(f"{i}/{args.rounds} {case}", flush=True)
                with tempfile.TemporaryDirectory(dir=tmp, prefix="run-") as folder:
                    for launch in (("first", "repeat") if case == "startup" else (None,)):
                        for row in run(java, case, assets, Path(folder), launch, trace=args.compose == "trace"):
                            row["round"] = i
                            print(json.dumps(row), file=out, flush=True)
                            rows.append(row)
    summary(rows)


if __name__ == "__main__":
    main()
