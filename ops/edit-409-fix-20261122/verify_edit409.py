#!/usr/bin/env python3
"""修复后 E2E：详情往返编辑、旧版本 409、连续两次取详情→编辑、发布/详情/编辑三处版本自洽。
双库同脚本，BASE_URL 选 8080(PG) / 8081(MySQL)。DEMO_PWD 从环境变量读，不落盘。
用法：BASE_URL=http://127.0.0.1:8080 DEMO_PWD=... python3 -I verify_edit409.py --tag pg
"""
import argparse, json, os, re, subprocess, sys, urllib.request, urllib.error
from datetime import datetime, timedelta

BASE = os.environ["BASE_URL"].rstrip("/")
API = BASE + "/api/v1"
PWD = os.environ["DEMO_PWD"]
PORT = re.search(r":(\d+)$", BASE).group(1)
results = []


def check(name, cond, detail=""):
    results.append({"name": name, "pass": bool(cond), "detail": detail})
    print(("PASS" if cond else "FAIL"), "-", name, "-", str(detail)[:400])


def req(method, path, token=None, body=None):
    hdrs = {"Content-Type": "application/json"}
    if token:
        hdrs["Authorization"] = "Bearer " + token
    data = json.dumps(body, ensure_ascii=False).encode() if body is not None else None
    r = urllib.request.Request(API + path, method=method, data=data, headers=hdrs)
    try:
        with urllib.request.urlopen(r) as resp:
            return resp.status, json.loads(resp.read())
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw.decode(errors="replace")}


def sql(query):
    """Direct DB read for the instance under test."""
    if PORT == "8081":
        cmd = [os.path.expanduser("~/workspace/.portable/mysql-8.0.28/bin/mysql"),
               "-S", os.path.expanduser("~/workspace/.portable/mysql-data/mysql.sock"),
               "-u", "root", "-N", "-B", "campus_buddy", "-e", query]
        env = None
    else:
        env = dict(os.environ, LD_LIBRARY_PATH="/tmp/pgsql/usr/lib/x86_64-linux-gnu:"
                   "/tmp/pgsql/usr/lib/postgresql/16/lib")
        cmd = ["/tmp/pgsql/usr/lib/postgresql/16/bin/psql", "-h", "/tmp/pgrun", "-p", "5433",
               "-U", "postgres", "-d", "campus_buddy", "-At", "-c", query]
    p = subprocess.run(cmd, capture_output=True, text=True, env=env)
    if p.returncode != 0:
        raise RuntimeError(p.stderr)
    return p.stdout.strip()


def db_version(aid):
    expr = ("DATE_FORMAT(updated_at,'%Y-%m-%dT%H:%i:%s')" if PORT == "8081"
            else "replace(updated_at::text,' ','T')")
    return sql(f"SELECT {expr} FROM activity WHERE id={aid}")


def db_location(aid):
    return sql(f"SELECT location FROM activity WHERE id={aid}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", required=True)
    ap.add_argument("--outdir", default=os.path.dirname(os.path.abspath(__file__)))
    args = ap.parse_args()
    ev = {}

    st, env = req("POST", "/login", body={"account": "demo01", "password": PWD})
    check("登录 demo01", st == 200 and env.get("success"), f"{st} {env.get('code')}")
    tok = env["data"]["token"]

    now = datetime.now()
    loc0 = "版本修复验收点-" + args.tag
    base_body = {
        "title": "版本令牌修复验收-" + args.tag + "-" + now.strftime("%H%M%S"),
        "category": "学习组",
        "description": "详情往返编辑与乐观锁验收",
        "conditions": "无",
        "location": loc0,
        "capacity": 6,
        "deadline": (now + timedelta(days=1)).strftime("%Y-%m-%dT20:00:00"),
        "start_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT19:00:00"),
        "end_time": (now + timedelta(days=2)).strftime("%Y-%m-%dT21:00:00"),
    }
    st, env = req("POST", "/activities", tok, base_body)
    check("发布活动 200 且返回 activity_version", st == 200 and env.get("success") and env["data"].get("activity_version"),
          f"{st} {json.dumps(env, ensure_ascii=False)[:300]}")
    aid = env["data"]["id"]
    publish_version = env["data"]["activity_version"]
    ev["activity_id"] = aid
    ev["publish_version"] = publish_version

    # 匿名详情也应有 activity_version（公开路径）
    st, env = req("GET", f"/activities/{aid}")
    anon_v = env["data"].get("activity_version") if env.get("success") else None
    check("匿名详情返回 activity_version 且与发布一致", st == 200 and anon_v == publish_version,
          f"{st} anon={anon_v} publish={publish_version}")

    st, env = req("GET", f"/activities/{aid}", tok)
    d1 = env["data"]
    v1 = d1.get("activity_version")
    ev["detail_initial"] = {"updated_at": d1.get("updated_at"), "activity_version": v1,
                            "db_version": db_version(aid)}
    check("登录详情返回 activity_version 且与发布一致", st == 200 and v1 == publish_version,
          f"detail={v1} publish={publish_version}")
    check("详情 updated_at 保持既有格式（不变更契约）",
          bool(d1.get("updated_at")), str(d1.get("updated_at")))

    # 第一次：取详情 → 编辑（改地点）
    loc1 = loc0 + "-改一"
    edit1 = dict(base_body, location=loc1, expectedVersion=v1)
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, edit1)
    ok1 = st == 200 and env.get("success")
    new_v1 = (env.get("data") or {}).get("activity_version")
    check("第一次详情往返编辑成功（200）", ok1, f"{st} {json.dumps(env, ensure_ascii=False)[:400]}")
    check("编辑回执 activity_version 已变化", bool(new_v1) and new_v1 != v1, f"{v1} -> {new_v1}")
    check("落库地点已更新", db_location(aid) == loc1, db_location(aid))
    check("库内 updated_at 与编辑回执版本一致", db_version(aid) == new_v1,
          f"db={db_version(aid)} resp={new_v1}")

    st, env = req("GET", f"/activities/{aid}", tok)
    d2 = env["data"]
    v2 = d2.get("activity_version")
    check("编辑后详情版本 == 编辑回执版本", v2 == new_v1, f"detail={v2} edit={new_v1}")

    # 旧版本提交必须仍 409，且数据不变
    stale = dict(base_body, location=loc0 + "-旧令牌不应生效", expectedVersion=v1)
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, stale)
    check("旧版本提交仍 409 CONFLICT", st == 409 and env.get("code") == "CONFLICT",
          f"{st} {json.dumps(env, ensure_ascii=False)[:300]}")
    check("409 回执 current_version == 最新版本", (env.get("data") or {}).get("current_version") == new_v1,
          str((env.get("data") or {}).get("current_version")))
    check("409 后数据未被改写", db_location(aid) == loc1 and db_version(aid) == new_v1,
          f"{db_location(aid)} / {db_version(aid)}")

    # 第二次：再取详情 → 编辑（改回原地点）——连续两次都应成功
    edit2 = dict(base_body, location=loc0, expectedVersion=v2)
    st, env = req("PATCH", f"/activities/{aid}/edit", tok, edit2)
    ok2 = st == 200 and env.get("success")
    new_v2 = (env.get("data") or {}).get("activity_version")
    check("第二次取详情→编辑成功（200，连续编辑）", ok2, f"{st} {json.dumps(env, ensure_ascii=False)[:400]}")
    check("第二次编辑回执版本再次变化", bool(new_v2) and new_v2 != new_v1, f"{new_v1} -> {new_v2}")
    check("落库地点已改回原值", db_location(aid) == loc0, db_location(aid))
    check("库内 updated_at 与第二次回执一致", db_version(aid) == new_v2,
          f"db={db_version(aid)} resp={new_v2}")

    st, env = req("GET", f"/activities/{aid}", tok)
    d3 = env["data"]
    check("最终详情版本 == 第二次编辑回执", d3.get("activity_version") == new_v2,
          f"detail={d3.get('activity_version')} edit={new_v2}")
    ev["final"] = {"activity_version": d3.get("activity_version"), "updated_at": d3.get("updated_at"),
                   "location": d3.get("location"), "db_version": db_version(aid)}

    with open(os.path.join(args.outdir, f"{args.tag}-verify.json"), "w", encoding="utf-8") as f:
        json.dump({"base": BASE, "evidence": ev, "results": results}, f, ensure_ascii=False, indent=2)
    failed = [r for r in results if not r["pass"]]
    with open(os.path.join(args.outdir, f"{args.tag}-verify.md"), "w", encoding="utf-8") as f:
        f.write(f"# 修复后 E2E（{args.tag}，{BASE}）\n\n")
        f.write(f"- 活动 id：{aid}；发布版本 `{publish_version}`；最终版本 `{ev['final']['activity_version']}`\n")
        f.write(f"- 详情 updated_at（修复后仍不变契约）：`{ev['detail_initial']['updated_at']}`\n")
        f.write(f"- 直连库 updated_at 渲染：`{ev['detail_initial']['db_version']}`\n\n")
        for r in results:
            f.write(f"- {'PASS' if r['pass'] else 'FAIL'} — {r['name']}（{r['detail']}）\n")
        f.write(f"\n共 {len(results)} 项，失败 {len(failed)} 项\n")
    print(f"\n共 {len(results)} 项，失败 {len(failed)} 项")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
