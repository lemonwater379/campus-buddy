#!/usr/bin/env python3
"""线上（部署后）真实往返实测：demo01 新建临时活动 → 取详情 → 编辑（改地点）→ 再取详情 → 改回原值。
断言：详情含 activity_version；两次编辑均 200；版本逐次变化；最终地点恢复；版本与详情一致。
测试活动由外层用 SQL 清理（脚本只输出 activity_id 与证据）。
用法：BASE=https://campusbuddy.abrdns.com DEMO_PWD=... python3 -I online_edit_roundtrip.py --out logs/azure-online-edit.json
"""
import argparse, json, os, re, sys, urllib.request, urllib.error
from datetime import datetime, timedelta

BASE = os.environ.get("BASE", "https://campusbuddy.abrdns.com").rstrip("/")
API = BASE + "/api/v1"
PWD = os.environ["DEMO_PWD"]
results = []


def check(name, cond, detail=""):
    results.append({"name": name, "pass": bool(cond), "detail": str(detail)[:500]})
    print(("PASS" if cond else "FAIL"), "-", name, "-", str(detail)[:300])


def req(method, path, token=None, body=None):
    hdrs = {"Content-Type": "application/json"}
    if token:
        hdrs["Authorization"] = "Bearer " + token
    data = json.dumps(body, ensure_ascii=False).encode() if body is not None else None
    r = urllib.request.Request(API + path, method=method, data=data, headers=hdrs)
    try:
        with urllib.request.urlopen(r, timeout=45) as resp:
            return resp.status, json.loads(resp.read())
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw.decode(errors="replace")}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    ev = {"base": BASE}

    st, env = req("POST", "/login", body={"account": "demo01", "password": PWD})
    check("线上登录 demo01", st == 200 and env.get("success"), f"{st} {env.get('code')}")
    tok = env["data"]["token"]

    now = datetime.now()
    loc0 = "部署验收临时点-" + now.strftime("%H%M%S")
    body = {
        "title": "部署验收-编辑往返-" + now.strftime("%m%d-%H%M%S"),
        "category": "学习组",
        "description": "v1.1.1 线上 409 修复部署验收（测试后删除）",
        "conditions": "无",
        "location": loc0,
        "capacity": 3,
        "deadline": (now + timedelta(days=1)).strftime("%Y-%m-%dT20:00:00"),
        "start_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT19:00:00"),
        "end_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT21:00:00"),
    }
    st, env = req("POST", "/activities", tok, body)
    check("线上发布临时活动", st == 200 and env.get("success") and env["data"].get("activity_version"),
          f"{st} {json.dumps(env, ensure_ascii=False)[:300]}")
    if not (st == 200 and env.get("success")):
        print(json.dumps(results, ensure_ascii=False))
        sys.exit(1)
    aid = env["data"]["id"]
    v_pub = env["data"]["activity_version"]
    ev["activity_id"] = aid
    ev["publish_version"] = v_pub

    st, env = req("GET", f"/activities/{aid}", tok)
    d1 = env["data"]
    v1 = d1.get("activity_version")
    ev["detail1"] = {"updated_at": d1.get("updated_at"), "activity_version": v1, "status": st}
    check("线上详情返回 activity_version", st == 200 and bool(v1), f"{st} {v1}")
    check("详情版本与发布版本一致", v1 == v_pub, f"{v1} vs {v_pub}")

    loc1 = loc0 + "-改一"
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, dict(body, location=loc1, expectedVersion=v1))
    ok1 = st == 200 and env.get("success")
    v2 = (env.get("data") or {}).get("activity_version")
    check("线上第一次详情→编辑成功（不再 409）", ok1, f"{st} {json.dumps(env, ensure_ascii=False)[:400]}")
    check("编辑回执版本已变化", bool(v2) and v2 != v1, f"{v1} -> {v2}")

    st, env = req("GET", f"/activities/{aid}", tok)
    check("编辑后详情版本 == 回执", env["data"].get("activity_version") == v2,
          f"{env['data'].get('activity_version')} vs {v2}")

    st, env = req("PATCH", f"/activities/{aid}/edit", tok, dict(body, location=loc0, expectedVersion=v2))
    ok2 = st == 200 and env.get("success")
    v3 = (env.get("data") or {}).get("activity_version")
    check("线上第二次详情→编辑（改回原值）成功", ok2, f"{st} {json.dumps(env, ensure_ascii=False)[:400]}")
    check("第二次回执版本再次变化", bool(v3) and v3 != v2, f"{v2} -> {v3}")

    st, env = req("GET", f"/activities/{aid}", tok)
    d3 = env["data"]
    check("最终地点已改回原值", d3.get("location") == loc0, d3.get("location"))
    check("最终详情版本 == 第二次回执", d3.get("activity_version") == v3,
          f"{d3.get('activity_version')} vs {v3}")
    ev["final"] = {"activity_version": d3.get("activity_version"), "updated_at": d3.get("updated_at"),
                   "location": d3.get("location")}

    # 旧版本（发布版本）现在提交必须 409——线上乐观锁未削弱
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, dict(body, location=loc0 + "-旧令牌", expectedVersion=v_pub))
    check("线上旧版本提交仍 409", st == 409 and env.get("code") == "CONFLICT",
          f"{st} {json.dumps(env, ensure_ascii=False)[:300]}")

    ev["results"] = results
    os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(ev, f, ensure_ascii=False, indent=2)
    failed = [r for r in results if not r["pass"]]
    print(f"\n共 {len(results)} 项，失败 {len(failed)} 项；activity_id={aid}")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
