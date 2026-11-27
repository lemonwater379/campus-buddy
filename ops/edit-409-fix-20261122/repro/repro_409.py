#!/usr/bin/env python3
"""复现：从详情页取到的版本值提交活动编辑（与 frontend/src/components/ActivityEditor.vue
versionOf() 完全同口径），现状应返回 409。用法：
  BASE_URL=http://127.0.0.1:8080 DEMO_PWD=... python3 -I repro_409.py --tag pg
证据写入本目录 <tag>-*.json 与 <tag>-summary.md。
"""
import argparse, json, os, re, sys, urllib.request, urllib.error
from datetime import datetime, timedelta

BASE = os.environ["BASE_URL"].rstrip("/") + "/api/v1"
PWD = os.environ["DEMO_PWD"]


def req(method, path, token=None, body=None):
    hdrs = {"Content-Type": "application/json"}
    if token:
        hdrs["Authorization"] = "Bearer " + token
    data = json.dumps(body, ensure_ascii=False).encode() if body is not None else None
    r = urllib.request.Request(BASE + path, method=method, data=data, headers=hdrs)
    try:
        with urllib.request.urlopen(r) as resp:
            return resp.status, json.loads(resp.read())
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw.decode(errors="replace")}


def version_of(a):
    """Copy of ActivityEditor.vue versionOf(): prefer activity_version, else normalize
    updated_at (strip offset, keep fraction, pad to ms multiples, drop :00 seconds)."""
    if a.get("activity_version"):
        return str(a["activity_version"])
    m = re.match(r"^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})(?::(\d{2}))?(?:\.(\d{1,9}))?(Z|[+-]\d{2}:?\d{2})?$",
                 str(a.get("updated_at") or ""))
    if not m:
        return ""
    wall = m.group(1) + "T" + m.group(2) + ":" + (m.group(3) or "00")
    if m.group(5):
        # JS: Date.parse(wall + offset) -> instant; new Date(instant + 8h) -> Shanghai wall clock
        off = "+00:00" if m.group(5) == "Z" else m.group(5)
        sign = 1 if off[0] == "+" else -1
        delta = timedelta(hours=int(off[1:3]), minutes=int(off[4:6])) * sign
        dt = datetime.strptime(wall, "%Y-%m-%dT%H:%M:%S") - delta + timedelta(hours=8)
        wall = dt.strftime("%Y-%m-%dT%H:%M:%S")
    fraction = re.sub(r"0+$", "", m.group(4) or "")
    nanos = ""
    if fraction:
        width = ((len(fraction) + 2) // 3) * 3
        nanos = "." + fraction.ljust(width, "0")
    tail = wall[16:]
    return wall[:16] + (tail + nanos if (wall[17:] != "00" or nanos) else "")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", required=True)
    ap.add_argument("--outdir", default=os.path.dirname(os.path.abspath(__file__)))
    args = ap.parse_args()
    out = {}

    st, env = req("POST", "/login", body={"account": "demo01", "password": PWD})
    out["login"] = {"status": st, "success": env.get("success"), "code": env.get("code")}
    assert env.get("success"), env
    tok = env["data"]["token"]

    now = datetime.now()
    body = {
        "title": "版本令牌复现-" + args.tag + "-" + now.strftime("%H%M%S"),
        "category": "学习组",
        "description": "复现详情页编辑 409 用的测试活动",
        "conditions": "无",
        "location": "复现测试地点-" + args.tag,
        "capacity": 6,
        "deadline": (now + timedelta(days=1)).strftime("%Y-%m-%dT20:00:00"),
        "start_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT19:00:00"),
        "end_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT21:00:00"),
    }
    st, env = req("POST", "/activities", tok, body)
    out["create"] = {"status": st, "envelope": env}
    assert env.get("success"), env
    aid = env["data"]["id"]
    out["activity_id"] = aid

    st, env = req("GET", f"/activities/{aid}", tok)
    detail = env["data"]
    out["detail"] = {"status": st, "envelope": env,
                     "updated_at": detail.get("updated_at"),
                     "activity_version_present": "activity_version" in detail,
                     "activity_version": detail.get("activity_version")}
    derived = version_of(detail)
    out["frontend_derived_version"] = derived

    # 真实编辑：改标题（与前端提交字段同形，expectedVersion 用详情派生值）
    edit = dict(body)
    edit["title"] = body["title"] + "（已编辑）"
    edit["expectedVersion"] = derived
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, edit)
    out["edit_with_detail_version"] = {"status": st, "request_expectedVersion": derived,
                                       "envelope": env}

    # 对照：把详情 updated_at 原样（带 +08:00）当令牌
    raw = str(detail.get("updated_at"))
    edit2 = dict(body)
    edit2["title"] = body["title"] + "（已编辑-raw）"
    edit2["expectedVersion"] = raw
    st2, env2 = req("PATCH", f"/activities/{aid}/edit", tok, edit2)
    out["edit_with_raw_updated_at"] = {"status": st2, "request_expectedVersion": raw,
                                       "envelope": env2}

    # 复核详情是否仍为未修改状态
    st3, env3 = req("GET", f"/activities/{aid}", tok)
    out["detail_after"] = {"status": st3, "updated_at": env3["data"].get("updated_at"),
                           "activity_version_present": "activity_version" in env3["data"],
                           "title": env3["data"].get("title")}

    tag = args.tag
    with open(os.path.join(args.outdir, f"{tag}-repro.json"), "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
    summary = [
        f"# 409 复现（{tag}）",
        "",
        f"- 活动 id：{aid}",
        f"- 详情 updated_at：`{detail.get('updated_at')}`；activity_version 字段：{'有' if 'activity_version' in detail else '无'}",
        f"- 前端派生版本（ActivityEditor.versionOf）：`{derived}`",
        f"- 提交编辑（详情派生版本）→ HTTP **{st}**，code=`{env.get('code')}`，message=`{env.get('message')}`，current_version=`{(env.get('data') or {}).get('current_version')}`",
        f"- 对照：原样 updated_at 当令牌 → HTTP **{st2}**，code=`{env2.get('code')}`",
        f"- 编辑后详情 title：`{env3['data'].get('title')}`，updated_at=`{env3['data'].get('updated_at')}`",
    ]
    with open(os.path.join(args.outdir, f"{tag}-summary.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(summary) + "\n")
    print("\n".join(summary))


if __name__ == "__main__":
    main()
