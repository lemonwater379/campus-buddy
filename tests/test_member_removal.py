#!/usr/bin/env python3
"""Run directly: BASE_URL=http://127.0.0.1:8080 python3 tests/test_member_removal.py."""
import fcntl
import json
import os
import subprocess
import sys
import time
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

ROOT = Path("/home/hatch/workspace/campus-buddy")
DAY = ROOT / "daily-simulation/runs/2026-11-29"
CORE = "app_user activity participation invitation notification governance_decision".split()
ORDER = ("command_receipts notification participation_events activity_change_log "
         "governance_action activity_delist governance_decision invitation participation "
         "activity auth_session app_user").split()
KEY = {t: "id" for t in ORDER}
KEY.update(auth_session="token_hash", activity_delist="activity_id")
PASSWORD = "Task7case123"
TOKENS = {}
BJ = timezone(timedelta(hours=8))


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def quote(value):
    return "'" + str(value).replace("'", "''") + "'"


def values(keys):
    return ",".join(quote(k) for k in sorted(keys)) or "NULL"


def clean(value):
    text = str(value)
    for secret in (PASSWORD, *TOKENS.values()):
        if secret:
            text = text.replace(secret, "[REDACTED]")
    return text


def window():
    now = datetime.now(BJ)
    require(now.date().isoformat() == DAY.name and 8 <= now.hour < 22,
            "writes require 2026-11-29 Beijing 08:00-22:00")
    return now


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def main():
    base = os.environ.get("BASE_URL", "http://127.0.0.1:8080")
    require(base in ("http://127.0.0.1:8080", "http://127.0.0.1:8081"), "invalid local BASE_URL")
    port, env = int(base.rsplit(":", 1)[1]), os.environ.copy()
    if port == 8080:
        env["LD_LIBRARY_PATH"] = "/tmp/pgsql/usr/lib/x86_64-linux-gnu:/tmp/pgsql/usr/lib/postgresql/16/lib"
        command = ["/tmp/pgsql/usr/lib/postgresql/16/bin/psql", "-h127.0.0.1", "-p5433",
                   "-U", "postgres", "-d", "campus_buddy", "-X", "-q", "-A", "-t",
                   "-v", "ON_ERROR_STOP=1", "-c"]
    else:
        command = ["/home/hatch/workspace/.portable/mysql-8.0.28/bin/mysql", "-S",
                   "/home/hatch/workspace/.portable/mysql-data/mysql.sock",
                   "-u", "root", "-N", "-B", "campus_buddy", "-e"]
    opener = build_opener(ProxyHandler({}), NoRedirect())

    def sql(statement, write=False):
        if write:
            window()
        try:
            result = subprocess.run(command + [statement], env=env, capture_output=True,
                                    text=True, timeout=30)
        except subprocess.TimeoutExpired:
            raise AssertionError("SQL client timed out after 30 seconds") from None
        require(result.returncode == 0,
                f"SQL exit={result.returncode}: {clean(result.stderr.strip() or result.stdout.strip())}")
        return [r.split("|" if port == 8080 else "\t") for r in result.stdout.splitlines() if r.strip()]

    with (DAY / ".backend-db-mutation.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        now = window()
        snapshots = [DAY / "db-before.sql", DAY / "db-before-mysql.sql"]
        require(all(p.is_file() and p.stat().st_size > 0 for p in snapshots), "required snapshots missing/empty")
        directory = DAY / "backend-evidence/removal"
        directory.mkdir(parents=True, exist_ok=True)
        run_id = f"{now:%Y%m%dT%H%M%S%f}-{uuid.uuid4().hex[:12]}"
        stem = directory / f"{run_id}-{port}"
        manifest_path = Path(str(stem) + "-manifest.json")
        require(not manifest_path.exists(), "manifest collision")
        with Path(str(stem) + ".log").open("x", encoding="utf-8") as evidence:
            def log(message):
                message = clean(message)
                evidence.write(message + "\n")
                evidence.flush()
                print(message, flush=True)

            def counts(label):
                result = {t: int(n) for t, n in sql(" UNION ALL ".join(
                    f"SELECT {quote(t)},COUNT(*) FROM {t}" for t in CORE))}
                log(f"counts_{label}=" + json.dumps(result, sort_keys=True))
                return result

            def invariants(label):
                queries = {
                    "over_capacity": "SELECT COUNT(*) FROM activity a WHERE (SELECT COUNT(*) FROM participation p WHERE p.activity_id=a.id AND p.status='FORMAL')+(SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id=a.id AND i.status='PENDING' AND i.expires_at>CURRENT_TIMESTAMP)>a.capacity",
                    "duplicate_participation": "SELECT COUNT(*) FROM (SELECT activity_id,user_id FROM participation GROUP BY activity_id,user_id HAVING COUNT(*)>1) d",
                    "participation_user_orphan": "SELECT COUNT(*) FROM participation p LEFT JOIN app_user u ON u.id=p.user_id WHERE u.id IS NULL",
                    "participation_activity_orphan": "SELECT COUNT(*) FROM participation p LEFT JOIN activity a ON a.id=p.activity_id WHERE a.id IS NULL",
                    "invitation_participation_orphan": "SELECT COUNT(*) FROM invitation i LEFT JOIN participation p ON p.id=i.participation_id WHERE p.id IS NULL",
                    "notification_user_orphan": "SELECT COUNT(*) FROM notification n LEFT JOIN app_user u ON u.id=n.user_id WHERE n.user_id IS NOT NULL AND u.id IS NULL",
                    "notification_activity_orphan": "SELECT COUNT(*) FROM notification n LEFT JOIN activity a ON a.id=n.activity_id WHERE n.activity_id IS NOT NULL AND a.id IS NULL",
                    "notification_invitation_orphan": "SELECT COUNT(*) FROM notification n LEFT JOIN invitation i ON i.id=n.invitation_id WHERE n.invitation_id IS NOT NULL AND i.id IS NULL",
                    "notification_decision_orphan": "SELECT COUNT(*) FROM notification n LEFT JOIN governance_decision d ON d.id=n.decision_id WHERE n.decision_id IS NOT NULL AND d.id IS NULL",
                }
                result = {k: int(n) for k, n in sql(" UNION ALL ".join(
                    f"SELECT {quote(k)},({query})" for k, query in queries.items()))}
                log(f"invariants_{label}=" + json.dumps(result, sort_keys=True))
                require(not any(result.values()), f"global invariants failed: {label}")
                return result

            before = counts("before")
            expected = dict(zip(CORE, (23, 4, 11, 0, 8 if port == 8080 else 0, 0)))
            schema = "public" if port == 8080 else "campus_buddy"
            delist_exists = sql(f"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema={quote(schema)} AND table_name='activity_delist'") == [["1"]]
            active = [t for t in ORDER if t != "activity_delist" or delist_exists]
            before_keys = {t: {r[0] if t == "auth_session" else int(r[0])
                              for r in sql(f"SELECT {KEY[t]} FROM {t}")} if t in active else set()
                           for t in ORDER}
            keys, users, parts, scopes = {t: set() for t in ORDER}, {}, {}, {}
            nonce, aid = uuid.uuid4().hex[:16], None
            accounts = {tag: f"rm{nonce}{tag.lower()}" for tag in ("O", "M", "A", "B")}
            title = "removal-" + uuid.uuid4().hex
            manifest = {"run_id": run_id, "port": port, "accounts": accounts, "title": title,
                        "snapshots": list(map(str, snapshots)), "baseline": before, "expected": expected,
                        "before_keys": {t: sorted(v) for t, v in before_keys.items()},
                        "cleanup": {"result": "not_needed"}, "result": "PLANNED"}

            def save():
                manifest.update(keys={t: sorted(v) for t, v in keys.items()},
                                users=dict(users), participations=dict(parts), activity_id=aid)
                temporary = Path(str(manifest_path) + ".tmp")
                with temporary.open("w", encoding="utf-8") as output:
                    json.dump(manifest, output, ensure_ascii=False, indent=2)
                    output.flush()
                    os.fsync(output.fileno())
                temporary.replace(manifest_path)

            save()
            log("manifest=" + str(manifest_path))
            log("snapshots=" + json.dumps(manifest["snapshots"]))
            require(before == expected, "baseline differs from exact authorized six-table counts; refusing writes")
            manifest["invariants_before"] = invariants("before")
            save()

            def take(table, columns, scope, allowed):
                scopes[table] = scope
                rows = sql(f"SELECT {KEY[table]},{','.join(columns)} FROM {table} WHERE {scope}")
                for row in rows:
                    foreign = [None if v in ("", "NULL") else v if c == "account" else int(v)
                               for c, v in zip(columns, row[1:])]
                    require(all(v in choices for v, choices in zip(foreign, allowed)), f"ownership escape: {table}")
                    key = row[0] if table == "auth_session" else int(row[0])
                    require(key not in before_keys[table], f"candidate existed before run: {table}/{key}")
                    keys[table].add(key)
                return rows

            def reconcile():
                nonlocal aid
                try:
                    rows = take("app_user", ["account"], f"account IN ({values(accounts.values())})", [set(accounts.values())])
                    users.clear()
                    users.update({tag: int(r[0]) for r in rows for tag, account in accounts.items() if r[1] == account})
                    require(len(rows) == len(users) <= 4, "fixture users escaped four accounts")
                    u, o = set(users.values()), {users["O"]} if "O" in users else set()
                    rows = take("activity", ["organizer_id"], f"title={quote(title)} AND organizer_id IN ({values(o)})", [o])
                    require(len(rows) <= 1, "fixture activity is not unique")
                    aid = int(rows[0][0]) if rows else None
                    a = {aid} if aid is not None else set()
                    members = {users[t] for t in ("M", "A", "B") if t in users}
                    rows = take("participation", ["activity_id", "user_id"], f"activity_id IN ({values(a)}) OR user_id IN ({values(u)})", [a, members])
                    parts.clear()
                    parts.update({tag: int(r[0]) for r in rows for tag in ("M", "A", "B") if users.get(tag) == int(r[2])})
                    require(len(rows) == len(parts) <= 3, "fixture participation scope escaped")
                    p = set(parts.values())
                    rows = take("invitation", ["participation_id"], f"participation_id IN ({values(p)})", [p])
                    i = {int(r[0]) for r in rows}
                    rows = take("governance_decision", ["actor_id", "subject_user_id", "activity_id", "participation_id"],
                                f"actor_id IN ({values(u)}) OR subject_user_id IN ({values(u)}) OR activity_id IN ({values(a)}) OR participation_id IN ({values(p)})", [o, members, a, p])
                    d = {int(r[0]) for r in rows}
                    take("command_receipts", ["user_id"], f"user_id IN ({values(u)})", [u])
                    take("auth_session", ["user_id"], f"user_id IN ({values(u)})", [u])
                    take("participation_events", ["participation_id", "activity_id", "user_id"],
                         f"participation_id IN ({values(p)}) OR activity_id IN ({values(a)}) OR user_id IN ({values(u)})", [p, a, members])
                    take("activity_change_log", ["activity_id", "actor_id"],
                         f"activity_id IN ({values(a)}) OR actor_id IN ({values(u)})", [a, u | {None}])
                    take("governance_action", ["actor_id", "decision_id"],
                         f"actor_id IN ({values(u)}) OR decision_id IN ({values(d)})", [u, d | {None}])
                    take("notification", ["user_id", "activity_id", "invitation_id", "decision_id", "sender_id"],
                         f"user_id IN ({values(u)}) OR activity_id IN ({values(a)}) OR invitation_id IN ({values(i)}) OR decision_id IN ({values(d)}) OR sender_id IN ({values(u)})",
                         [u, a | {None}, i | {None}, d | {None}, u | {None}])
                    if delist_exists:
                        take("activity_delist", ["decision_id", "updated_by"],
                             f"activity_id IN ({values(a)})", [d | {None}, u | {None}])
                        require(keys["activity_delist"] <= a, "activity_delist scope escaped")
                finally:
                    save()

            def api(method, path, payload=None, tag=None, timeout=10):
                window()
                headers = {"Content-Type": "application/json", "Accept": "application/json"}
                if tag:
                    headers["Authorization"] = "Bearer " + TOKENS[tag]
                outcome = {"method": method, "path": "/api/v1" + path, "status": None}
                try:
                    request = Request(base + "/api/v1" + path, headers=headers, method=method,
                                      data=None if payload is None else json.dumps(payload).encode())
                    try:
                        with opener.open(request, timeout=timeout) as response:
                            status, raw = response.status, response.read()
                    except HTTPError as error:
                        with error:
                            status, raw = error.code, error.read()
                    stamp = time.monotonic()
                    outcome["status"] = status
                    try:
                        body = json.loads(raw)
                    except (ValueError, UnicodeError):
                        raise AssertionError(f"non-JSON API response: HTTP {status}") from None
                    require(isinstance(body, dict), "invalid API envelope")
                    outcome.update({k: body.get(k) if isinstance(body.get(k), (str, int)) else None
                                    for k in ("code", "traceId")})
                    outcome["success"] = body.get("success") is True
                    require(status == 200 and outcome["success"], f"HTTP assertion failed: {method} {path} HTTP {status}")
                    return body.get("data"), stamp
                except (URLError, OSError) as error:
                    raise AssertionError(f"HTTP transport failure: {type(error).__name__}") from None
                finally:
                    log("http=" + json.dumps(outcome, ensure_ascii=False))
                    reconcile()

            def states(expected_states):
                rows = sql(f"SELECT p.id,p.user_id,p.status,u.id,a.id,a.capacity FROM participation p LEFT JOIN app_user u ON u.id=p.user_id LEFT JOIN activity a ON a.id=p.activity_id WHERE p.activity_id={aid} ORDER BY p.id")
                log("states=" + json.dumps(rows))
                expected_users = {users[t]: status for t, status in expected_states.items()}
                require(len(rows) == 3 and len({r[0] for r in rows}) == 3 and
                        {int(r[1]): r[2] for r in rows} == expected_users, "three participation states differ")
                require(all(r[3] == r[1] and r[4] == str(aid) and r[5] == "1" for r in rows),
                        "fixture participation orphan or capacity mismatch")
                pending = sql(f"SELECT i.id,p.user_id,i.issued_at,i.expires_at,CASE WHEN i.expires_at>CURRENT_TIMESTAMP THEN 1 ELSE 0 END FROM invitation i JOIN participation p ON p.id=i.participation_id WHERE p.activity_id={aid} AND i.status='PENDING'")
                invited = {users[t] for t, status in expected_states.items() if status == "INVITED"}
                require(len(pending) == len(invited) and {int(r[1]) for r in pending} == invited
                        and all(r[4] == "1" for r in pending), "pending invitation missing, duplicated or expired")
                require(sum(r[2] == "FORMAL" for r in rows) + len(pending) <= 1, "reserved occupancy exceeds capacity")
                for iid, uid, issued, expires, _ in pending:
                    ttl = datetime.fromisoformat(expires) - datetime.fromisoformat(issued)
                    log(json.dumps({"invitation_id": int(iid), "user_id": int(uid), "issued_at": issued,
                                    "expires_at": expires, "ttl_seconds": ttl.total_seconds()}))
                    require(ttl == timedelta(seconds=120), "invite TTL must be exactly 120 seconds")
                return {int(r[1]): int(r[0]) for r in pending}

            def notices(removed, waiter, reason, invitation_id, until):
                todo = {removed: ("变更", None), waiter: ("邀请", invitation_id)}
                while todo and time.monotonic() < until:
                    for tag, (kind, iid) in list(todo.items()):
                        remaining = until - time.monotonic()
                        if remaining <= 0:
                            break
                        data, stamp = api("GET", "/notifications?pageSize=50", tag=tag, timeout=min(2, remaining))
                        require(isinstance(data, dict) and isinstance(data.get("items"), list), "notifications data.items missing")
                        items = data["items"]
                        nids = {int(n["id"]) for n in items}
                        owners = sql(f"SELECT id,user_id FROM notification WHERE id IN ({values(nids)})")
                        require(len(owners) == len(nids) and all(int(r[1]) == users[tag] for r in owners),
                                "notifications exposed another recipient")
                        for n in items:
                            match = reason in str(n.get("content", "")) if iid is None else str(n.get("invitation_id")) == str(iid)
                            if n.get("type") == kind and str(n.get("activity_id")) == str(aid) and match and stamp <= until:
                                log(json.dumps({"notice_id": int(n["id"]), "type": kind, "user_id": users[tag],
                                                "activity_id": aid, "invitation_id": n.get("invitation_id"),
                                                "after_remove_seconds": round(stamp - (until - 5), 3)}, ensure_ascii=False))
                                todo.pop(tag)
                                break
                    if todo:
                        time.sleep(min(0.2, max(0, until - time.monotonic())))
                require(not todo, "required own removal/invitation notifications missing within five seconds")

            def audit(tag, reason):
                rows = sql(f"SELECT id,actor_id,subject_user_id,activity_id,participation_id,reason FROM governance_decision WHERE decision_type='REMOVAL' AND participation_id={parts[tag]}")
                require(len(rows) == 1 and rows[0][1:] == list(map(str, (users["O"], users[tag], aid, parts[tag], reason))),
                        "REMOVAL decision fields differ")
                did = int(rows[0][0])
                actions = sql(f"SELECT id,actor_id,decision_id,reason FROM governance_action WHERE action='MEMBER_REMOVED' AND decision_id={did}")
                require(len(actions) == 1 and actions[0][1:] == [str(users["O"]), str(did), reason],
                        "MEMBER_REMOVED action is not linked to the exact decision")
                events = sql(f"SELECT id,event_type,detail FROM participation_events WHERE participation_id={parts[tag]} AND activity_id={aid} AND user_id={users[tag]} AND from_status='FORMAL' AND to_status='WITHDRAWN'")
                require(len(events) == 1 and reason in events[0][2], "removal event detail lacks its reason")
                log(json.dumps({"REMOVAL": rows[0], "MEMBER_REMOVED": actions[0],
                                "event_id": int(events[0][0]), "event_type": events[0][1]}, ensure_ascii=False))

            def cleanup():
                reconcile()
                frozen = {t: sorted(keys[t]) for t in ORDER}
                manifest["cleanup"] = {"result": "pending", "delete_keys": frozen, "deleted": {}, "residual": {}}
                save()
                statements = []
                for table in active:
                    delete = f"DELETE FROM {table} WHERE {KEY[table]} IN ({values(frozen[table])})"
                    statements.append(f"WITH deleted AS ({delete} RETURNING 1) SELECT {quote(table)},COUNT(*) FROM deleted;"
                                      if port == 8080 else f"{delete};SELECT {quote(table)},ROW_COUNT();")
                deleted = {t: 0 for t in ORDER}
                deleted.update({t: int(n) for t, n in sql("BEGIN;" + "".join(statements) + "COMMIT;", write=True)})
                manifest["cleanup"]["deleted"] = deleted
                log("cleanup_deleted=" + json.dumps(deleted, sort_keys=True))
                save()
                require(all(deleted[t] == len(frozen[t]) for t in ORDER), "cleanup deleted count differs from whitelist")
                residual = {t: 0 for t in ORDER}
                residual.update({t: int(n) for t, n in sql(" UNION ALL ".join(
                    f"SELECT {quote(t)},COUNT(*) FROM {t} WHERE {KEY[t]} IN ({values(frozen[t])}) OR ({scopes[t]})"
                    for t in active))})
                manifest["cleanup"]["residual"] = residual
                log("cleanup_residual=" + json.dumps(residual, sort_keys=True))
                save()
                require(not any(residual.values()), "fixture residual rows remain")
                manifest["cleanup"]["result"] = "ok"
                save()

            failed = False
            try:
                reconcile()
                require(not users and sql(f"SELECT COUNT(*) FROM activity WHERE title={quote(title)}") == [["0"]],
                        "preplanned fixture collision")
                for tag, account in accounts.items():
                    data, _ = api("POST", "/register", {"account": account, "password": PASSWORD, "nickname": "removal-" + tag})
                    require(tag in users, "registered user missing")
                    data, _ = api("POST", "/login", {"account": account, "password": PASSWORD})
                    require(isinstance(data, dict) and isinstance(data.get("user"), dict)
                            and str(data["user"].get("id")) == str(users[tag]), "login user mismatch")
                    token = data.get("token")
                    require(isinstance(token, str) and token, "registration/login token missing")
                    TOKENS[tag] = token
                deadline = (datetime.now(BJ) + timedelta(days=30)).replace(hour=8, minute=0, second=0, microsecond=0, tzinfo=None)
                payload = {"title": title, "category": "其他", "description": "member removal regression",
                           "conditions": "", "location": "线上", "capacity": 1, "deadline": deadline.isoformat(),
                           "start_time": (deadline + timedelta(hours=2)).isoformat(),
                           "end_time": (deadline + timedelta(hours=4)).isoformat()}
                api("POST", "/activities", payload, "O")
                require(aid is not None, "fixture activity missing")
                for tag in ("M", "A", "B"):
                    api("POST", f"/activities/{aid}/signup", {}, tag)
                states({"M": "FORMAL", "A": "WAITING", "B": "WAITING"})
                require(parts["A"] < parts["B"], "A participation id must precede B")
                queue_ids = values({parts["A"], parts["B"]})
                queued = (datetime.now(BJ) - timedelta(days=1)).replace(tzinfo=None, microsecond=0).isoformat(sep=" ")
                update = f"UPDATE participation SET queued_at={quote(queued)} WHERE id IN ({queue_ids})"
                affected = (f"WITH changed AS ({update} RETURNING id) SELECT COUNT(*) FROM changed;"
                            if port == 8080 else f"{update};SELECT ROW_COUNT();")
                rows = sql(f"BEGIN;{affected}SELECT id,queued_at FROM participation WHERE id IN ({queue_ids}) ORDER BY id;COMMIT;", write=True)
                require(len(rows) == 3 and rows[0] == ["2"] and [int(r[0]) for r in rows[1:]] == [parts["A"], parts["B"]],
                        "queue update must affect exactly the two known participation ids")
                timestamps = [datetime.fromisoformat(r[1]) for r in rows[1:]]
                require(timestamps[0] == timestamps[1] and timestamps[0].microsecond == 0, "queue timestamps are not the same second")
                log("queue_tie=" + json.dumps(rows[1:]))
                for index, tag in enumerate(("M", "A")):
                    reason = f"removal-{tag}-" + uuid.uuid4().hex
                    _, removed_at = api("POST", f"/activities/{aid}/members/{users[tag]}/remove", {"reason": reason}, "O")
                    pending = states({"M": "WITHDRAWN", "A": "INVITED" if index == 0 else "WITHDRAWN",
                                      "B": "WAITING" if index == 0 else "INVITED"})
                    waiter = "A" if index == 0 else "B"
                    iid = pending[users[waiter]]
                    notices(tag, waiter, reason, iid, removed_at + 5)
                    audit(tag, reason)
                    if index == 0:
                        api("POST", f"/invitations/{iid}/accept", {}, "A")
                        require(sql(f"SELECT status FROM invitation WHERE id={iid}") == [["ACCEPTED"]], "invite not ACCEPTED")
                        states({"M": "WITHDRAWN", "A": "FORMAL", "B": "WAITING"})
            except Exception as error:
                failed = True
                manifest["primary_error"] = clean(f"{type(error).__name__}: {error}")
                log("PRIMARY FAILURE: " + manifest["primary_error"])
            finally:
                try:
                    cleanup()
                except Exception as error:
                    failed = True
                    manifest["cleanup"].update(result="failed", error=clean(f"{type(error).__name__}: {error}"))
                    log("CLEANUP FAILED: " + manifest["cleanup"]["error"])
                try:
                    after = counts("after")
                    manifest["counts_after"] = after
                    require(after == before == expected, "cleanup did not restore exact six-table baseline counts")
                except Exception as error:
                    failed = True
                    log(f"FINAL COUNTS FAILED: {type(error).__name__}: {error}")
                try:
                    manifest["invariants_after"] = invariants("after")
                except Exception as error:
                    failed = True
                    log(f"FINAL INVARIANTS FAILED: {type(error).__name__}: {error}")
                manifest["result"] = "FAIL" if failed else "PASS"
                save()
            log("FAIL member removal regression" if failed else
                "PASS member removal: HTTP behavior, cleanup, baseline counts and global invariants verified")
            return 1 if failed else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as error:
        print(f"FAIL: {type(error).__name__}: {clean(error)}", file=sys.stderr)
        sys.exit(1)
