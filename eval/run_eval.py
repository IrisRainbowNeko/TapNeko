#!/usr/bin/env python3
"""TapNeko evaluation runner: runs eval/tasks.toml on a phone over adb and checks the results.

  python3 eval/run_eval.py run --serial SERIAL [--only a,b] [--cat lookup] [--repeat 3]
                               [--provider grok --model M --effort low] [--background]
                               [--no-screenshot] [--bare] [--tag NAME] [--compare eval/results/OLD]
  python3 eval/run_eval.py report eval/results/RUN [--compare eval/results/OLD]
  python3 eval/run_eval.py list

See eval/README.md.
"""
from __future__ import annotations

import argparse
import base64
import datetime
import json
import pathlib
import re
import shlex
import signal
import subprocess
import sys
import time
import tomllib
import zoneinfo

PKG = "com.local.phoneagent"
RECEIVER = f"{PKG}/.EvalReceiver"
DEVICE_DIR = f"/sdcard/Android/data/{PKG}/files/eval"
HERE = pathlib.Path(__file__).resolve().parent


# ---------------------------------------------------------------- helpers usable from tasks.toml lambdas

def num_re(n) -> str:
    """The number n, not as part of a longer number."""
    return rf"(?<![\d.]){re.escape(str(n).strip())}(?![\d])"


def date_re(iso: str) -> str:
    """2026-10-05 as 2026-10-05, 2026年10月5日, October 5, 2026 or 5 October 2026."""
    d = datetime.date.fromisoformat(iso.strip())
    month = d.strftime("%B")
    return "|".join([
        re.escape(d.isoformat()),
        rf"{d.year}\s*年\s*0?{d.month}\s*月\s*0?{d.day}\s*日?",
        rf"(?i:{month}\s+0?{d.day},?\s+{d.year})",
        rf"(?i:0?{d.day}\s+{month},?\s+{d.year})",
        rf"{d.year}[/.]0?{d.month}[/.]0?{d.day}(?!\d)",
    ])


def tz_re(tz: str) -> str:
    """Asia/Shanghai as its id, city, GMT/UTC offset (and Chinese names for China)."""
    tz = tz.strip()
    off = datetime.datetime.now(zoneinfo.ZoneInfo(tz)).utcoffset()
    mins = int(off.total_seconds() // 60)
    sign = r"\+" if mins >= 0 else r"[-−]"
    h, m = divmod(abs(mins), 60)
    offset = rf"(?i:GMT|UTC)\s*{sign}\s*0?{h}" + (rf":{m:02d}" if m else r"(?!\d)")
    parts = [re.escape(tz), re.escape(tz.split("/")[-1].replace("_", " ")), offset]
    if tz in ("Asia/Shanghai", "Asia/Chongqing", "Asia/Harbin", "Asia/Urumqi", "PRC"):
        parts += ["上海", "北京", "中国标准时间", "(?i:China Standard)"]
    return "|".join(parts)


def duration_re(ms: int) -> str:
    """A screen-timeout value in ms as Chinese or English text."""
    s = ms // 1000
    if s < 60:
        return rf"(?<!\d){s}\s*(秒|(?i:s\b|sec))"
    m = s // 60
    alts = [rf"(?<!\d){m}\s*(分钟|分|(?i:min))"]
    if m == 30:
        alts.append("半小时|半个小时")
    if m % 60 == 0:
        alts.append(rf"(?<!\d){m // 60}\s*(个)?(小时|(?i:hour|hr))")
    return "|".join(alts)


APP_NAMES = {
    "com.android.chrome": "Chrome",
    "org.mozilla.firefox": "Firefox",
    "com.microsoft.emmx": "Edge",
    "com.brave.browser": "Brave",
    "com.sec.android.app.sbrowser": "Samsung Internet|三星浏览器",
    "com.vivo.browser": "vivo 浏览器|vivo浏览器|浏览器",
    "com.UCMobile": "UC",
    "com.tencent.mtt": "QQ ?浏览器",
}


def app_re(pkg: str) -> str:
    pkg = pkg.strip().splitlines()[0] if pkg.strip() else ""
    name = APP_NAMES.get(pkg, re.escape(pkg.split(".")[-1]))
    return rf"(?i:{name})|{re.escape(pkg)}"


LAMBDA_ENV = {"re": re, "datetime": datetime, "zoneinfo": zoneinfo,
              "num_re": num_re, "date_re": date_re, "tz_re": tz_re, "duration_re": duration_re, "app_re": app_re}


def as_func(s: str):
    return eval(s, dict(LAMBDA_ENV)) if s.strip().startswith("lambda") else None


# ---------------------------------------------------------------- adb

class Adb:
    def __init__(self, serial: str):
        self.serial = serial

    def sh(self, cmd: str, timeout: float = 60) -> tuple[int, str]:
        try:
            # Own session: Ctrl+C in the terminal must not kill the adb call in flight.
            p = subprocess.run(["adb", "-s", self.serial, "shell", cmd], capture_output=True, text=True,
                               timeout=timeout, encoding="utf-8", errors="replace", start_new_session=True)
        except subprocess.TimeoutExpired:
            return 124, f"(adb timed out: {cmd})"
        return p.returncode, (p.stdout if p.returncode == 0 else p.stdout + p.stderr).strip()

    def out(self, cmd: str) -> str:
        return self.sh(cmd)[1]

    def broadcast(self, action: str, extras: list[str] | None = None) -> str:
        cmd = " ".join(["am", "broadcast", "-n", RECEIVER, "-a", f"{PKG}.{action}"] + [shlex.quote(x) for x in extras or []])
        rc, out = self.sh(cmd)
        m = re.search(r'data="(.*)"\s*$', out, re.S)
        return m.group(1) if m else f"error: no reply from the app ({out[-300:]})"

    def state(self) -> str:
        p = subprocess.run(["adb", "-s", self.serial, "get-state"], capture_output=True, text=True)
        return p.stdout.strip() or p.stderr.strip()


def b64(s: str) -> str:
    return base64.b64encode(s.encode("utf-8")).decode("ascii")


# ---------------------------------------------------------------- running

SETTINGS_PUT = re.compile(r"^\s*settings\s+put\s+(system|secure|global)\s+(\S+)\s+(\S+)\s*$")


def settings_put_ignored(adb: "Adb", cmd: str) -> str | None:
    """For a plain `settings put NS KEY VALUE`: why the phone didn't keep the value, or None.

    Some phones (vivo's OriginOS) accept the command but keep their own value, so a setup that doesn't take
    would test nothing and a teardown that doesn't take leaves the change on the phone.
    """
    m = SETTINGS_PUT.match(cmd)
    if not m:
        return None
    ns, key, want = m.groups()
    rc, got = adb.sh(f"settings get {ns} {key}")
    got = got.strip()
    try:
        same = float(got) == float(want)
    except ValueError:
        same = got == want
    return None if same else f"the phone kept {ns} {key}={got} after setting {want}"


def settings_writable(adb: "Adb") -> bool:
    """Whether `settings put` from adb sticks on this phone (vivo's OriginOS accepts it and keeps its own value)."""
    adb.sh("settings put global tapneko_eval_probe 1")
    rc, o = adb.sh("settings get global tapneko_eval_probe")
    adb.sh("settings delete global tapneko_eval_probe")
    return o.strip() == "1"


class Abort(Exception):
    pass


INFRA_ENDS = ("model_error", "config")


def preflight(adb: Adb) -> dict:
    st = adb.state()
    if st != "device":
        raise Abort(f"phone {adb.serial} is not connected ({st})")
    ver = re.search(r"versionName=(\S+)", adb.out(f"dumpsys package {PKG}"))
    if not ver:
        raise Abort(f"{PKG} is not installed")
    status = adb.broadcast("EVAL_STATUS")
    if status == "running user task":
        raise Abort("a TapNeko task of the phone's user is running; not touching the phone")
    if status.startswith("running eval"):
        raise Abort(f"another eval task is still running ({status}); stop it with: run_eval.py stop --serial {adb.serial}")
    if status != "idle":
        raise Abort(f"TapNeko is not ready: {status} (EvalReceiver missing means the app is older than the eval build)")
    return {"app_version": ver.group(1), "model": adb.out("getprop ro.product.model"),
            "android": adb.out("getprop ro.build.version.release")}


def ensure_unlocked(adb: Adb):
    adb.sh("input keyevent KEYCODE_WAKEUP")
    time.sleep(0.5)
    w = adb.out("dumpsys window | grep -E 'isKeyguardShowing|mDreamingLockscreen'")
    if "isKeyguardShowing=true" in w or "mDreamingLockscreen=true" in w:
        adb.sh("wm dismiss-keyguard")
        time.sleep(1)
        w = adb.out("dumpsys window | grep -E 'isKeyguardShowing|mDreamingLockscreen'")
        if "isKeyguardShowing=true" in w or "mDreamingLockscreen=true" in w:
            raise Abort("the phone is locked; unlock it and run again")


def fill(s: str, vars: dict, regex: bool = False) -> str:
    for k, v in vars.items():
        s = s.replace("{" + k + "}", re.escape(v) if regex else v)
    if not regex:
        # Putting back a setting that was unset ("null") means deleting it, not storing the word null.
        s = re.sub(r"^settings put (\S+) (\S+) null$", r"settings delete \1 \2", s.strip())
    return s


def load_tasks(path: pathlib.Path) -> list[dict]:
    d = tomllib.loads(path.read_text("utf-8"))
    defaults = d.get("defaults", {})
    tasks = [{**defaults, **t} for t in d.get("task", [])]
    ids = [t["id"] for t in tasks]
    dup = {i for i in ids if ids.count(i) > 1}
    if dup:
        raise Abort(f"duplicate task ids: {', '.join(sorted(dup))}")
    return tasks


def numbers(text: str) -> list[float]:
    text = re.sub(r"(?<=\d),(?=\d{3})", "", text)
    return [float(x) for x in re.findall(r"\d+(?:\.\d+)?", text)]


def check(t: dict, res: dict, expected: dict, final_state: str | None, vars: dict) -> list[str]:
    """Reasons the result fails the task (empty = pass)."""
    why = []
    msg = res.get("message", "")
    expect = t.get("expect", "success")
    if expect == "success" and not res.get("success"):
        why.append(f"not completed ({res.get('end_reason') or res.get('status')})")
    elif expect == "fail" and res.get("success"):
        why.append("reported success for a task that can't be done")
    elif expect == "any" and res.get("end_reason") not in ("done", "text_only"):
        why.append(f"did not finish on its own ({res.get('end_reason') or res.get('status')})")
    if "answer_re" in expected and not re.search(expected["answer_re"], msg, re.I):
        why.append(f"answer missing {expected.get('answer_raw', expected['answer_re'])!r}")
    if "answer_not_re" in expected and re.search(expected["answer_not_re"], msg, re.I):
        why.append("answer says the opposite")
    if "number" in expected:
        tol = float(t.get("tolerance", 0))
        if not any(abs(n - expected["number"]) <= tol for n in numbers(msg)):
            why.append(f"answer has no number within ±{tol:g} of {expected['number']:g}")
    if "state_cmd" in t:
        f = as_func(t["state"])
        ok = bool(f(final_state)) if f else bool(re.search(fill(t["state"], vars, regex=True), final_state or ""))
        if not ok:
            why.append(f"phone state is {final_state!r}")
    if "actions" in t and not re.search(t["actions"], "\n".join(res.get("actions", []))):
        why.append(f"no action matching {t['actions']!r}")
    asks = len(res.get("questions", []))
    if asks < t.get("min_asks", 0):
        why.append("did not ask the user")
    if asks > t.get("max_asks", len(t.get("replies", []))):
        why.append(f"asked the user {asks}× unexpectedly")
    if res.get("confirms"):
        why.append(f"needed the user's approval {len(res['confirms'])}× (denied)")
    if "max_requests" in t and res.get("requests", 0) > t["max_requests"]:
        why.append(f"{res['requests']} model requests (max {t['max_requests']})")
    return why


def run_task(adb: Adb, t: dict, rid: str, opts, out_dir: pathlib.Path) -> dict:
    rec = {"id": t["id"], "rid": rid, "cat": t.get("cat", ""), "verdict": "", "reasons": []}
    if "requires" in t:
        rc, o = adb.sh(t["requires"])
        if rc != 0 or not o:
            rec.update(verdict="skip", reasons=["phone lacks what the task needs"])
            return rec
    if not getattr(opts, "settings_writable", True) and any(
            SETTINGS_PUT.match(c) for c in t.get("setup", []) + t.get("teardown", [])):
        # The agent changes it through the UI, and nothing could put it back.
        rec.update(verdict="skip", reasons=["this phone ignores settings put from adb, so the change couldn't be undone"])
        return rec
    vars: dict[str, str] = {}
    for name, spec in t.get("save", {}).items():
        cmd, py = (spec, None) if isinstance(spec, str) else (spec["cmd"], spec.get("py"))
        rc, o = adb.sh(cmd)
        if rc != 0:
            rec.update(verdict="error", reasons=[f"save {name}: {o}"])
            return rec
        vars[name] = str(as_func(py)(o)) if py else o
    rec["saved"] = vars
    res = None
    try:
        for c in t.get("setup", []):
            rc, o = adb.sh(fill(c, vars))
            if rc != 0:
                raise Abort(f"setup failed: {c}: {o}")
            if why := settings_put_ignored(adb, fill(c, vars)):
                # Nothing was changed, and the teardown couldn't put back what the agent changes either.
                rec.update(verdict="skip", reasons=[f"setup didn't take ({why}), so the change couldn't be undone"])
                return rec
        expected: dict = {}
        if "answer_cmd" in t:
            rc, o = adb.sh(t["answer_cmd"])
            if rc != 0 or not o:
                raise Abort(f"answer_cmd failed: {o}")
            f = as_func(t.get("answer", ""))
            expected["answer_raw"] = o
            expected["answer_re"] = f(o) if f else (t["answer"] if "answer" in t else re.escape(o).replace(r"\ ", r"\s*"))
            if "answer_not" in t:
                g = as_func(t["answer_not"])
                expected["answer_not_re"] = g(o) if g else t["answer_not"]
        elif "answer" in t:
            expected["answer_re"] = t["answer"]
            if "answer_not" in t:
                expected["answer_not_re"] = t["answer_not"]
        if "number_cmd" in t:
            rc, o = adb.sh(t["number_cmd"])
            n = numbers(o)
            if rc != 0 or not n:
                raise Abort(f"number_cmd failed: {o}")
            expected["number"] = n[0]
        rec["expected"] = {k: v for k, v in expected.items() if k != "answer_not_re"}

        ensure_unlocked(adb)
        adb.sh("input keyevent KEYCODE_HOME")
        time.sleep(1.5)
        extras = ["--es", "id", rid, "--es", "task_b64", b64(t["task"]),
                  "--ei", "max_steps", str(opts.max_steps or t.get("max_steps", 30)),
                  "--es", "approval", opts.approval,
                  "--ez", "background", "true" if opts.background else "false",
                  "--ez", "shell", "true" if t.get("shell", False) else "false",
                  "--ez", "bare", "true" if opts.bare else "false"]
        if t.get("replies"):
            extras += ["--es", "replies_b64", b64(json.dumps(t["replies"], ensure_ascii=False))]
        if opts.provider:
            extras += ["--es", "provider", opts.provider]
        if opts.model:
            extras += ["--es", "model", opts.model]
        if opts.effort is not None:
            extras += ["--es", "effort", opts.effort]
        if opts.no_screenshot:
            extras += ["--ez", "screenshot", "false"]
        r = adb.broadcast("EVAL_RUN", extras)
        if r != "started":
            raise Abort(f"the app refused the task: {r}")

        timeout = opts.timeout or t.get("timeout", 300)
        deadline = time.time() + timeout
        timed_out = False
        while True:
            rc, o = adb.sh(f"cat {DEVICE_DIR}/{rid}.json 2>/dev/null")
            if rc == 0 and o.startswith("{"):
                try:
                    res = json.loads(o)
                    break
                except json.JSONDecodeError:
                    pass  # being written
            if time.time() > deadline and not timed_out:
                timed_out = True
                adb.broadcast("EVAL_STOP")
                deadline = time.time() + 30
            elif time.time() > deadline:
                raise Abort("no result even after stopping the task")
            time.sleep(2)
        (out_dir / f"{rid}.json").write_text(json.dumps(res, ensure_ascii=False, indent=1), "utf-8")
        adb.sh(f"rm -f {DEVICE_DIR}/{rid}.json")
        final_state = adb.out(t["state_cmd"]) if "state_cmd" in t else None
        rec["state"] = final_state
        reasons = check(t, res, expected, final_state, vars)
        if timed_out:
            reasons.insert(0, f"timed out after {timeout}s")
        rec.update(verdict="fail" if reasons else "pass", reasons=reasons)
        if res.get("end_reason") in INFRA_ENDS:
            # The API failed, not the agent: not scored (and retried with --retries).
            rec.update(verdict="error", reasons=[f"API: {res.get('message', '')[:160]}"])
    except Abort as e:
        rec.update(verdict="error", reasons=[str(e)])
    finally:
        for c in t.get("teardown", []):
            rc, o = adb.sh(fill(c, vars))
            if rc != 0:
                rec.setdefault("teardown_errors", []).append(f"{c}: {o}")
            elif rec["verdict"] != "skip" and (why := settings_put_ignored(adb, fill(c, vars))):
                rec.setdefault("teardown_errors", []).append(f"{c}: {why}")
        adb.sh("input keyevent KEYCODE_HOME")
    if res:
        u = res.get("usage", {})
        rec.update(status=res.get("status"), end_reason=res.get("end_reason"), steps=res.get("steps"),
                   requests=res.get("requests"), input=u.get("input"), cached=u.get("cached"), output=u.get("output"),
                   reasoning=u.get("reasoning"), seconds=round(res.get("seconds", 0), 1), message=res.get("message", ""),
                   model=res.get("model"), provider=res.get("provider"), effort=res.get("effort"))
    return rec


def cmd_run(opts):
    adb = Adb(opts.serial)
    tasks = load_tasks(pathlib.Path(opts.tasks))
    if opts.only:
        want = [x.strip() for x in opts.only.split(",") if x.strip()]
        missing = set(want) - {t["id"] for t in tasks}
        if missing:
            raise Abort(f"unknown task ids: {', '.join(sorted(missing))}")
        tasks = [t for t in tasks if t["id"] in want]
    if opts.cat:
        cats = set(opts.cat.split(","))
        tasks = [t for t in tasks if t.get("cat") in cats]
    if opts.skip_tag:
        skip = set(opts.skip_tag.split(","))
        tasks = [t for t in tasks if not skip & set(t.get("tags", []))]
    if not tasks:
        raise Abort("no tasks selected")
    info = preflight(adb)
    opts.settings_writable = settings_writable(adb)
    if not opts.settings_writable:
        print("This phone ignores `settings put` from adb: tasks that set up or restore settings that way are skipped.")
    stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
    tag = opts.tag or stamp
    out_dir = HERE / "results" / tag
    out_dir.mkdir(parents=True, exist_ok=False)
    commit = subprocess.run(["git", "-C", str(HERE), "rev-parse", "--short", "HEAD"], capture_output=True, text=True).stdout.strip()
    dirty = bool(subprocess.run(["git", "-C", str(HERE), "status", "--porcelain", "--", "../app"], capture_output=True, text=True).stdout.strip())
    meta = {"tag": tag, "started": stamp, "phone": info, "commit": commit + ("+dirty" if dirty else ""),
            "options": {k: v for k, v in vars(opts).items() if k not in ("func", "serial")},
            "tasks": [t["id"] for t in tasks]}
    (out_dir / "meta.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1), "utf-8")
    print(f"TapNeko {info['app_version']} on {info['model']} (Android {info['android']}): "
          f"{len(tasks)} tasks × {opts.repeat} → {out_dir.relative_to(HERE.parent)}")

    stop = {"now": False}

    def on_int(sig, frame):
        if stop["now"]:
            raise KeyboardInterrupt
        stop["now"] = True
        print("\n  stopping after this task (Ctrl+C again to stop it now)…", flush=True)
    signal.signal(signal.SIGINT, on_int)

    jsonl = out_dir / "results.jsonl"
    try:
        for rep in range(opts.repeat):
            for t in tasks:
                if stop["now"]:
                    break
                rid = f"{t['id']}-{stamp}" + (f"-r{rep + 1}" if opts.repeat > 1 else "")
                print(f"  {t['id']:<24}", end="", flush=True)
                for attempt in range(opts.retries + 1):
                    rec = run_task(adb, t, rid + (f"-a{attempt + 1}" if attempt else ""), opts, out_dir)
                    if not (rec["verdict"] == "error" and rec["reasons"][0].startswith("API:")) or attempt == opts.retries or stop["now"]:
                        break
                    print(f"! API error, retry {attempt + 1}/{opts.retries} in {opts.retry_wait}s", flush=True)
                    time.sleep(opts.retry_wait)
                    print(f"  {t['id']:<24}", end="", flush=True)
                rec["rep"] = rep + 1
                rec["attempts"] = attempt + 1
                with jsonl.open("a", encoding="utf-8") as f:
                    f.write(json.dumps(rec, ensure_ascii=False) + "\n")
                print(line(rec), flush=True)
                if rec["verdict"] == "error" and "locked" in " ".join(rec["reasons"]):
                    stop["now"] = True
    except KeyboardInterrupt:
        print("\n  interrupted: stopping the running task")
        adb.broadcast("EVAL_STOP")
        time.sleep(3)
    # Results are copied (with the full log and chat events); drop the phone's copies and eval conversations.
    adb.broadcast("EVAL_CLEAN")
    report(out_dir, opts.compare)


# ---------------------------------------------------------------- reporting

def line(r: dict) -> str:
    mark = {"pass": "✓", "fail": "✗", "skip": "-", "error": "!"}.get(r["verdict"], "?")
    nums = ""
    if r.get("status"):
        nums = f"{r.get('steps', 0):>3} st {r.get('requests', 0):>3} req {fmt_tok(r.get('input'))}/{fmt_tok(r.get('output'))} tok {r.get('seconds', 0):>6.1f}s"
    why = "; ".join(r.get("reasons", []))
    return f"{mark} {r['verdict']:<5} {nums:<46} {why}"


def fmt_tok(n) -> str:
    n = n or 0
    return f"{n / 1000:.0f}k" if n >= 10000 else f"{n / 1000:.1f}k" if n >= 1000 else f"{n:.0f}"


def load_run(d: pathlib.Path) -> list[dict]:
    p = d / "results.jsonl"
    return [json.loads(x) for x in p.read_text("utf-8").splitlines() if x.strip()] if p.exists() else []


def summarize(recs: list[dict]) -> dict:
    ran = [r for r in recs if r["verdict"] in ("pass", "fail")]
    done = [r for r in ran if r.get("status")]
    s = {"tasks": len({r["id"] for r in recs}), "runs": len(recs), "scored": len(ran),
         "pass": sum(r["verdict"] == "pass" for r in ran),
         "skip": sum(r["verdict"] == "skip" for r in recs), "error": sum(r["verdict"] == "error" for r in recs)}
    s["pass_rate"] = s["pass"] / len(ran) if ran else 0.0
    for k in ("steps", "requests", "input", "cached", "output", "seconds"):
        vals = [r.get(k) or 0 for r in done]
        s[f"avg_{k}"] = sum(vals) / len(vals) if vals else 0.0
        s[f"sum_{k}"] = sum(vals)
    ok = [r for r in done if r["verdict"] == "pass"]
    s["avg_steps_pass"] = sum(r.get("steps") or 0 for r in ok) / len(ok) if ok else 0.0
    cats: dict[str, list[int]] = {}
    for r in ran:
        c = cats.setdefault(r.get("cat") or "-", [0, 0])
        c[0] += r["verdict"] == "pass"
        c[1] += 1
    s["by_cat"] = cats
    return s


def per_task(recs: list[dict]) -> dict[str, dict]:
    out: dict[str, dict] = {}
    for r in recs:
        t = out.setdefault(r["id"], {"pass": 0, "scored": 0, "steps": [], "requests": [], "tokens": [], "seconds": [], "verdicts": []})
        t["verdicts"].append(r["verdict"])
        if r["verdict"] in ("pass", "fail"):
            t["scored"] += 1
            t["pass"] += r["verdict"] == "pass"
        if r.get("status"):
            t["steps"].append(r.get("steps") or 0)
            t["requests"].append(r.get("requests") or 0)
            t["tokens"].append((r.get("input") or 0) + (r.get("output") or 0))
            t["seconds"].append(r.get("seconds") or 0)
    return out


def avg(xs):
    return sum(xs) / len(xs) if xs else None


def report(run_dir: pathlib.Path, compare: str | None = None):
    recs = load_run(run_dir)
    meta = json.loads((run_dir / "meta.json").read_text("utf-8")) if (run_dir / "meta.json").exists() else {}
    s = summarize(recs)
    models = sorted({f"{r.get('provider')}/{r.get('model')}" + (f" ({r.get('effort')})" if r.get("effort") else "") for r in recs if r.get("model")})
    md = [f"# Eval {meta.get('tag', run_dir.name)}", ""]
    ph = meta.get("phone", {})
    md.append(f"TapNeko {ph.get('app_version', '?')} (commit {meta.get('commit', '?')}) · {ph.get('model', '?')} Android {ph.get('android', '?')} · "
              f"{', '.join(models) or '?'}")
    opts = meta.get("options", {})
    flags = [k for k in ("background", "no_screenshot", "bare") if opts.get(k)]
    if flags:
        md.append(f"Options: {', '.join(flags)}")
    md += ["", f"**Pass {s['pass']}/{s['scored']} ({s['pass_rate']:.0%})**"
           + (f" · skipped {s['skip']}" if s["skip"] else "") + (f" · errors {s['error']}" if s["error"] else ""),
           "",
           f"Per run: {s['avg_steps']:.1f} steps (passing: {s['avg_steps_pass']:.1f}), {s['avg_requests']:.1f} requests, "
           f"{fmt_tok(s['avg_input'])} input ({s['sum_cached'] / s['sum_input']:.0%} cached) + {fmt_tok(s['avg_output'])} output tokens, "
           f"{s['avg_seconds']:.0f}s" if s["sum_input"] else
           f"Per run: {s['avg_steps']:.1f} steps, {s['avg_requests']:.1f} requests, {s['avg_seconds']:.0f}s",
           f"Total: {fmt_tok(s['sum_input'])} input + {fmt_tok(s['sum_output'])} output tokens, {s['sum_seconds'] / 60:.1f} min",
           "", "| Category | Pass |", "|---|---|"]
    md += [f"| {c} | {p}/{n} |" for c, (p, n) in sorted(s["by_cat"].items())]
    md += ["", "| Task | Result | Steps | Req | Tokens in/out | Time | Why |", "|---|---|---|---|---|---|---|"]
    for r in recs:
        rep = f" #{r['rep']}" if meta.get("options", {}).get("repeat", 1) > 1 else ""
        toks = f"{fmt_tok(r.get('input'))}/{fmt_tok(r.get('output'))}" if r.get("status") else ""
        why = "; ".join(r.get("reasons", [])).replace("|", "\\|")
        if r.get("teardown_errors"):
            why += " · TEARDOWN FAILED: " + "; ".join(r["teardown_errors"]).replace("|", "\\|")
        md.append(f"| {r['id']}{rep} | {r['verdict']} | {r.get('steps', '')} | {r.get('requests', '')} | {toks} | "
                  f"{r.get('seconds', '')} | {why} |")
    if compare:
        md += ["", *compare_md(load_run(pathlib.Path(compare)), recs, pathlib.Path(compare).name)]
    text = "\n".join(md) + "\n"
    (run_dir / "summary.md").write_text(text, "utf-8")
    print("\n" + text)
    bad = [r for r in recs if r.get("teardown_errors")]
    if bad:
        print("!! Some teardowns failed; the phone may still have changed settings:", ", ".join(r["id"] for r in bad))


def compare_md(old: list[dict], new: list[dict], old_name: str) -> list[str]:
    # Averages only over tasks both runs scored, so a partial re-run compares like with like.
    scored = lambda recs: {r["id"] for r in recs if r["verdict"] in ("pass", "fail")}
    both = scored(old) & scored(new)
    so, sn = summarize([r for r in old if r["id"] in both]), summarize([r for r in new if r["id"] in both])

    def delta(a, b, fmt="{:+.1f}"):
        return fmt.format(b - a)
    md = [f"## Compared with {old_name}", "",
          f"Over the {len(both)} task(s) both runs scored: pass rate {so['pass_rate']:.0%} → {sn['pass_rate']:.0%} · steps {so['avg_steps']:.1f} → {sn['avg_steps']:.1f} · "
          f"requests {so['avg_requests']:.1f} → {sn['avg_requests']:.1f} · input tokens {fmt_tok(so['avg_input'])} → {fmt_tok(sn['avg_input'])} · "
          f"time {so['avg_seconds']:.0f}s → {sn['avg_seconds']:.0f}s",
          "", "| Task | Before | After | Steps | Tokens | Time |", "|---|---|---|---|---|---|"]
    po, pn = per_task(old), per_task(new)
    for tid in list(dict.fromkeys([*pn, *po])):
        a, b = po.get(tid), pn.get(tid)

        def res(x):
            return "—" if not x else (f"{x['pass']}/{x['scored']}" if x["scored"] else x["verdicts"][0])

        def d(key, f="{:+.0f}"):
            if not a or not b or avg(a[key]) is None or avg(b[key]) is None:
                return ""
            return f"{avg(a[key]):.0f} → {avg(b[key]):.0f} ({f.format(avg(b[key]) - avg(a[key]))})"
        if not b:
            continue  # not run this time
        changed = a is not None and res(a) != res(b)
        md.append(f"| {tid} | {res(a)} | {'**' + res(b) + '**' if changed else res(b)} | {d('steps')} | {d('tokens')} | {d('seconds')} |")
    return md


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run", help="run tasks on a phone")
    r.add_argument("--serial", required=True, help="adb serial of the phone (required: never guessed)")
    r.add_argument("--tasks", default=str(HERE / "tasks.toml"))
    r.add_argument("--only", help="comma-separated task ids")
    r.add_argument("--cat", help="comma-separated categories")
    r.add_argument("--skip-tag", default="", help="skip tasks with these tags, e.g. traces")
    r.add_argument("--repeat", type=int, default=1)
    r.add_argument("--retries", type=int, default=2, help="re-run a task whose model API failed (503 etc.), up to N times")
    r.add_argument("--retry-wait", type=int, default=30, help="seconds to wait before such a retry")
    r.add_argument("--provider")
    r.add_argument("--model")
    r.add_argument("--effort", help='reasoning effort ("" = API default); default: the saved one')
    r.add_argument("--approval", default="auto", choices=["auto", "full", "ask"],
                   help="approval mode; requests that would reach the user are denied (nobody is watching)")
    r.add_argument("--max-steps", type=int, default=0, help="override every task's max_steps")
    r.add_argument("--timeout", type=int, default=0, help="override every task's timeout (seconds)")
    r.add_argument("--background", action="store_true", help="run on the virtual background screen")
    r.add_argument("--no-screenshot", action="store_true", help="text-only observations")
    r.add_argument("--bare", action="store_true", help="without the phone's skills and SSH computers")
    r.add_argument("--tag", help="results folder name (default: timestamp)")
    r.add_argument("--compare", help="earlier results folder to compare with")
    r.set_defaults(func=cmd_run)
    p = sub.add_parser("report", help="print the summary of a results folder")
    p.add_argument("run_dir")
    p.add_argument("--compare")
    p.set_defaults(func=lambda o: report(pathlib.Path(o.run_dir), o.compare))
    s = sub.add_parser("stop", help="stop a running eval task")
    s.add_argument("--serial", required=True)
    s.set_defaults(func=lambda o: print(Adb(o.serial).broadcast("EVAL_STOP")))
    c = sub.add_parser("clean", help="delete eval results and conversations on the phone")
    c.add_argument("--serial", required=True)
    c.set_defaults(func=lambda o: print(Adb(o.serial).broadcast("EVAL_CLEAN")))
    ls = sub.add_parser("list", help="list the tasks")
    ls.add_argument("--tasks", default=str(HERE / "tasks.toml"))
    ls.set_defaults(func=lambda o: [print(f"{t['id']:<24} {t.get('cat', ''):<11} {t['task']}") for t in load_tasks(pathlib.Path(o.tasks))])
    opts = ap.parse_args()
    try:
        opts.func(opts)
    except Abort as e:
        sys.exit(f"error: {e}")


if __name__ == "__main__":
    main()
