#!/usr/bin/env python3
"""Manifests and fail-closed comparisons for the isolated R2 snapshot/restore tools.

This is deliberately small and stdlib-only. It never talks to an endpoint chosen
by the caller: PostgreSQL is always 127.0.0.1:5545, MySQL is always the isolated
socket / 127.0.0.1:3308, and both source databases are cb_fix_verify.

Exit codes: 0 success, 2 safety/verification failure, 2 also for argparse usage.
Real database access happens only when probe/snapshot/compare are invoked; the
precheck command performs no database access at all.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timezone

MANIFEST_VERSION = 1
TOOL_NAME = "safe-manifest.py"

PG_HOST = "127.0.0.1"
PG_PORT = 5545
PG_USER = "postgres"
PG_SOURCE_DB = "cb_fix_verify"
MYSQL_HOST = "127.0.0.1"
MYSQL_PORT = 3308
MYSQL_SOURCE_DB = "cb_fix_verify"

RUNTIME_ROOT = "/home/hatch/workspace/.backend-fix-runtime"
SHARED_MYSQL_DATA = "/home/hatch/workspace/.portable/mysql-data"
PG_BIN_DIR = "/tmp/pgsql/usr/lib/postgresql/16/bin"
MYSQL_BIN_DIR = "/home/hatch/workspace/.portable/mysql-8.0.28/bin"
PG_LIB_DIRS = (
    "/tmp/pgsql/usr/lib/x86_64-linux-gnu:"
    "/tmp/pgsql/usr/lib/postgresql/16/lib"
)

CANDIDATE_PREFIX = "cb_fix_restore_"
CANDIDATE_RE = re.compile(r"^cb_fix_restore_[a-z0-9]+(?:_[a-z0-9]+)*$")
RESERVED_DATABASES = {"cb_fix_verify", "campus_buddy", "postgres", "mysql"}
TABLE_RE = re.compile(r"^[a-z][a-z0-9_]{0,62}$")
ANCHOR_TABLES = (
    "app_user",
    "activity",
    "participation",
    "invitation",
    "notification",
    "feedback",
)
INVARIANT_KEYS = (
    "capacity_overflow",
    "duplicate_participation",
    "orphan_participation",
    "orphan_invitation",
    "orphan_notification",
)
# Stable ordering key for content digests. Every table has one of these.
PK_COLUMNS = {
    "app_user": "id",
    "activity": "id",
    "participation": "id",
    "invitation": "id",
    "notification": "id",
    "feedback": "id",
    "command_receipts": "id",
    "participation_events": "id",
    "checkin": "id",
    "checkin_attempt": "id",
    "attendance": "id",
    "attendance_revision": "id",
    "evaluation": "id",
    "credit_entry": "id",
    "credit_recalc_history": "id",
    "credit_review": "id",
    "administrator": "user_id",
    "governance_decision": "id",
    "user_ban": "user_id",
    "activity_delist": "activity_id",
    "complaint": "id",
    "appeal": "id",
    "recovery_request": "id",
    "governance_action": "id",
}

MANIFEST_KEYS = {
    "manifest_version",
    "tool",
    "created_at_utc",
    "dialect",
    "source_host",
    "source_port",
    "source_database",
    "server_version",
    "schema_sha256",
    "snapshot_sha256",
    "snapshot_bytes",
    "tables",
    "business_anchors",
    "timezone",
    "invariants",
}
OBSERVATION_SCALARS = (
    "dialect",
    "source_host",
    "source_port",
    "server_version",
    "schema_sha256",
    "snapshot_sha256",
    "snapshot_bytes",
)
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
SQL_IDENT_RE = re.compile(r"^[a-z][a-z0-9_]{0,62}$")


class SafetyError(RuntimeError):
    """A fail-closed check did not pass."""


def fail(message):
    raise SafetyError(message)


def log(message):
    print(message, flush=True)


def is_int(value):
    return isinstance(value, int) and not isinstance(value, bool)


def require_int(value, label, minimum=0):
    if not is_int(value) or value < minimum:
        fail(f"{label} must be an integer >= {minimum}")
    return value


def sha256_file(path):
    digest = hashlib.sha256()
    try:
        with open(path, "rb") as handle:
            for chunk in iter(lambda: handle.read(1024 * 1024), b""):
                digest.update(chunk)
    except OSError as exc:
        fail(f"cannot read {path}: {exc}")
    return digest.hexdigest()


def read_text(path, label):
    try:
        with open(path, "r", encoding="utf-8", errors="strict") as handle:
            return handle.read()
    except (OSError, UnicodeError) as exc:
        fail(f"cannot read {label} {path}: {exc}")


def require_regular_file(path, label):
    if not isinstance(path, str) or not os.path.isabs(path):
        fail(f"{label} must be an absolute path")
    if os.path.islink(path):
        fail(f"{label} must not be a symlink: {path}")
    if not os.path.isfile(path):
        fail(f"{label} is not a regular file: {path}")


def derive_tables(schema_path, label="schema"):
    require_regular_file(schema_path, label)
    text = read_text(schema_path, label)
    names = re.findall(
        r"(?im)^\s*CREATE\s+TABLE\s+IF\s+NOT\s+EXISTS\s+([A-Za-z_][A-Za-z0-9_]*)",
        text,
    )
    if len(names) != len(set(names)):
        fail(f"{label} contains duplicate CREATE TABLE names")
    for name in names:
        if not TABLE_RE.fullmatch(name):
            fail(f"{label} contains an unsafe table identifier: {name!r}")
    if len(names) != 24:
        fail(f"{label} must define exactly 24 tables, found {len(names)}")
    return sorted(names)


def derive_tables_pair(schema_path, schema_mysql_path):
    pg_tables = derive_tables(schema_path, "PostgreSQL schema")
    mysql_tables = derive_tables(schema_mysql_path, "MySQL schema")
    if pg_tables != mysql_tables:
        fail("PostgreSQL and MySQL schemas define different table sets")
    if len(pg_tables) != 24:
        fail("table set must contain exactly 24 tables")
    missing_pk = [name for name in pg_tables if name not in PK_COLUMNS]
    if missing_pk:
        fail(f"no stable ordering key configured for: {', '.join(missing_pk)}")
    return pg_tables


def validate_candidate(candidate):
    if not isinstance(candidate, str):
        fail("candidate database name must be a string")
    if len(candidate) > 64:
        fail("candidate database name must be at most 64 characters")
    if not CANDIDATE_RE.fullmatch(candidate):
        fail(
            "candidate must match cb_fix_restore_<lower_snake_suffix> "
            "(letters/digits, single underscores)"
        )
    if candidate in RESERVED_DATABASES or candidate == PG_SOURCE_DB:
        fail(f"candidate name is reserved: {candidate}")
    return candidate


def expected_source_port(dialect):
    return PG_PORT if dialect == "pg" else MYSQL_PORT


def expected_timezone(dialect):
    if dialect == "pg":
        return {"name": "Asia/Shanghai"}
    return {"global": "+08:00", "session": "+08:00"}


def validate_timezone(value, dialect):
    if value != expected_timezone(dialect):
        fail(f"{dialect} timezone must be exactly {expected_timezone(dialect)}")


def validate_invariants(value, require_zero=True):
    if not isinstance(value, dict) or set(value) != set(INVARIANT_KEYS):
        fail("invariants must contain exactly: " + ", ".join(INVARIANT_KEYS))
    for key in INVARIANT_KEYS:
        require_int(value[key], f"invariant {key}")
        if require_zero and value[key] != 0:
            fail(f"invariant {key} must be 0, got {value[key]}")


def validate_counts(mapping, label, allowed_tables):
    if not isinstance(mapping, dict):
        fail(f"{label} must be an object")
    if set(mapping) != set(allowed_tables):
        missing = sorted(set(allowed_tables) - set(mapping))
        extra = sorted(set(mapping) - set(allowed_tables))
        fail(f"{label} table set mismatch (missing={missing}, extra={extra})")
    for name, count in mapping.items():
        require_int(count, f"{label}.{name}")


def load_json(path, label, max_bytes=1024 * 1024):
    require_regular_file(path, label)
    try:
        size = os.path.getsize(path)
        if size > max_bytes:
            fail(f"{label} is unexpectedly large ({size} bytes)")
        with open(path, "r", encoding="utf-8", errors="strict") as handle:
            return json.load(handle)
    except SafetyError:
        raise
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        fail(f"cannot parse {label} {path}: {exc}")


def validate_manifest(path, dialect, tables, schema_sha, snapshot_path):
    manifest = load_json(path, "manifest")
    if not isinstance(manifest, dict):
        fail("manifest root must be an object")
    if set(manifest) != MANIFEST_KEYS:
        missing = sorted(MANIFEST_KEYS - set(manifest))
        extra = sorted(set(manifest) - MANIFEST_KEYS)
        fail(f"manifest keys mismatch (missing={missing}, extra={extra})")
    if require_int(manifest["manifest_version"], "manifest_version") != MANIFEST_VERSION:
        fail(f"unsupported manifest_version: {manifest['manifest_version']}")
    if manifest["tool"] != TOOL_NAME:
        fail("manifest was not produced by " + TOOL_NAME)
    if not isinstance(manifest["created_at_utc"], str):
        fail("created_at_utc must be a string")
    try:
        datetime.fromisoformat(manifest["created_at_utc"].replace("Z", "+00:00"))
    except ValueError:
        fail("created_at_utc is not an ISO-8601 timestamp")
    if manifest["dialect"] != dialect:
        fail(f"manifest dialect {manifest['dialect']!r} != requested {dialect!r}")
    if manifest["source_host"] != "127.0.0.1":
        fail("manifest source_host must be 127.0.0.1")
    if require_int(manifest["source_port"], "source_port") != expected_source_port(dialect):
        fail(
            f"manifest source_port {manifest['source_port']} is not the fixed "
            f"isolated port {expected_source_port(dialect)}"
        )
    if manifest["source_database"] != PG_SOURCE_DB:
        fail("manifest source_database must be cb_fix_verify")
    version = manifest["server_version"]
    if not isinstance(version, str) or not version or len(version) > 300:
        fail("server_version must be a non-empty string of at most 300 chars")
    if "\n" in version or "\r" in version or "\x00" in version:
        fail("server_version contains control characters")
    if manifest["schema_sha256"] != schema_sha:
        fail("manifest schema_sha256 does not match the current schema file")
    validate_timezone(manifest["timezone"], dialect)
    validate_invariants(manifest["invariants"], require_zero=True)

    table_map = manifest["tables"]
    if not isinstance(table_map, dict):
        fail("manifest tables must be an object")
    if set(table_map) != set(tables):
        missing = sorted(set(tables) - set(table_map))
        extra = sorted(set(table_map) - set(tables))
        fail(f"manifest table list mismatch (missing={missing}, extra={extra})")
    if len(table_map) != 24:
        fail("manifest must contain exactly 24 tables")
    for name, entry in table_map.items():
        if not isinstance(entry, dict) or set(entry) != {"count", "sha256"}:
            fail(f"manifest tables.{name} must contain only count and sha256")
        require_int(entry["count"], f"manifest tables.{name}.count")
        if not isinstance(entry["sha256"], str) or not HEX64_RE.fullmatch(entry["sha256"]):
            fail(f"manifest tables.{name}.sha256 is not a lowercase SHA-256")

    anchors = manifest["business_anchors"]
    if not isinstance(anchors, dict) or set(anchors) != set(ANCHOR_TABLES):
        fail("manifest business_anchors must contain exactly: " + ", ".join(ANCHOR_TABLES))
    for name in ANCHOR_TABLES:
        require_int(anchors[name], f"manifest business_anchors.{name}")
        if anchors[name] != table_map[name]["count"]:
            fail(f"business anchor {name} does not equal its table count")

    snapshot_sha = sha256_file(snapshot_path)
    if manifest["snapshot_sha256"] != snapshot_sha:
        fail("snapshot SHA256 does not match the manifest")
    size = os.path.getsize(snapshot_path)
    if require_int(manifest["snapshot_bytes"], "snapshot_bytes") != size:
        fail(f"snapshot size {size} does not match the manifest")
    if size == 0:
        fail("snapshot is empty")
    return manifest


def _screen_fail(path, lineno, reason):
    fail(f"unsafe SQL in {path}:{lineno}: {reason}")


def screen_sql(path, dialect, expected_tables):
    """Reject database-level DDL, client meta/program commands, redirection.

    This is a safety screen for locally produced trusted dumps, not a sandbox.
    """
    require_regular_file(path, "snapshot")
    table_names = []
    in_copy = False
    pg_create = re.compile(
        r"(?i)^\s*CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?"
        r"(?:[a-z_][a-z0-9_]*\.)?\"?([a-z_][a-z0-9_]*)\"?\s*\("
    )
    my_create = re.compile(
        r"(?i)^\s*CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?"
        r"`?([a-z_][a-z0-9_]*)`?\s*\("
    )
    copy_stdin = re.compile(r"(?i)^\s*COPY\s+.*\bFROM\s+stdin;\s*$")
    dangerous_pg = (
        (re.compile(r"(?i)^\s*(?:CREATE|DROP|ALTER)\s+DATABASE\b"), "database-level DDL"),
        (re.compile(r"(?i)^\s*USE\s+"), "USE statement"),
        (re.compile(r"(?i)\bCOPY\b[^\n;]*\b(?:FROM|TO)\s+PROGRAM\b"), "COPY PROGRAM"),
        (re.compile(r"(?i)\blo_(?:import|export)\s*\("), "large-object file access"),
    )
    dangerous_mysql = (
        (re.compile(r"(?i)^\s*(?:CREATE|DROP|ALTER)\s+DATABASE\b"), "database-level DDL"),
        (re.compile(r"(?i)^\s*USE\s+"), "USE statement"),
        (re.compile(r"(?i)^\s*SOURCE\b"), "SOURCE command"),
        (re.compile(r"(?i)^\s*SYSTEM\s+"), "SYSTEM command"),
        (re.compile(r"(?i)\bLOAD\s+DATA\s+LOCAL\b"), "LOAD DATA LOCAL"),
        (re.compile(r"(?i)\bINTO\s+(?:OUTFILE|DUMPFILE)\b"), "file write clause"),
    )
    try:
        handle = open(path, "r", encoding="utf-8", errors="strict")
    except (OSError, UnicodeError) as exc:
        fail(f"cannot read snapshot {path}: {exc}")
    with handle:
        try:
            for lineno, raw in enumerate(handle, 1):
                line = raw.rstrip("\r\n")
                if dialect == "pg" and in_copy:
                    if line == r"\.":
                        in_copy = False
                    continue
                if dialect == "pg" and copy_stdin.match(line):
                    in_copy = True
                    continue
                stripped = line.lstrip()
                if stripped.startswith("--") or (dialect == "mysql" and stripped.startswith("#")):
                    continue
                if stripped.startswith("\\"):
                    if dialect == "mysql":
                        _screen_fail(path, lineno, "client meta-command")
                    token = stripped.split(None, 1)[0]
                    if token not in (r"\restrict", r"\unrestrict", r"\."):
                        _screen_fail(path, lineno, f"psql meta-command {token}")
                if dialect == "pg" and "\\" in line:
                    _screen_fail(path, lineno, "backslash outside a COPY data block")
                checks = dangerous_pg if dialect == "pg" else dangerous_mysql
                for pattern, reason in checks:
                    if pattern.search(line):
                        _screen_fail(path, lineno, reason)
                match = (pg_create if dialect == "pg" else my_create).match(line)
                if match:
                    name = match.group(1)
                    table_names.append(name)
        except UnicodeError as exc:
            fail(f"snapshot {path} is not valid UTF-8: {exc}")
    if in_copy:
        fail(f"snapshot {path} has an unterminated COPY block")
    if len(table_names) != len(set(table_names)):
        fail("snapshot contains duplicate CREATE TABLE statements")
    if len(table_names) != 24 or set(table_names) != set(expected_tables):
        missing = sorted(set(expected_tables) - set(table_names))
        extra = sorted(set(table_names) - set(expected_tables))
        fail(
            "snapshot CREATE TABLE set must equal the manifest's 24 tables "
            f"(missing={missing}, extra={extra})"
        )
    return table_names


def validate_snapshot_pair(snapshot, manifest_path, dialect, schema, schema_mysql, candidate):
    tables = derive_tables_pair(schema, schema_mysql)
    schema_sha = sha256_file(schema if dialect == "pg" else schema_mysql)
    validate_candidate(candidate)
    manifest = validate_manifest(manifest_path, dialect, tables, schema_sha, snapshot)
    screen_sql(snapshot, dialect, tables)
    return manifest, tables


# ---------------------------------------------------------------------------
# client execution

def resolve_tool(name, fallback_dir):
    found = shutil.which(name)
    if found:
        return found
    candidate = os.path.join(fallback_dir, name)
    if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
        return candidate
    fail(f"required client not found: {name}")


def base_env():
    env = {
        "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
        "HOME": os.environ.get("HOME", "/home/hatch"),
        "LANG": "C.UTF-8",
        "LC_ALL": "C.UTF-8",
        "TZ": "Asia/Shanghai",
    }
    return env


def pg_env():
    env = base_env()
    libs = os.environ.get("LD_LIBRARY_PATH", "")
    if not libs and os.path.isdir("/tmp/pgsql/usr/lib/postgresql/16/lib"):
        libs = PG_LIB_DIRS
    if libs:
        env["LD_LIBRARY_PATH"] = libs
    return env


def mysql_env():
    return base_env()


def validate_mysql_socket_path(socket_path):
    if socket_path is None:
        return None
    if not os.path.isabs(socket_path):
        fail("--mysql-socket must be an absolute path")
    real = os.path.realpath(socket_path)
    root = os.path.realpath(RUNTIME_ROOT)
    shared = os.path.realpath(SHARED_MYSQL_DATA)
    if not (real == root or real.startswith(root + os.sep)):
        fail(f"MySQL socket must be under {RUNTIME_ROOT}")
    if real == shared or real.startswith(shared + os.sep):
        fail("shared .portable/mysql-data socket is refused")
    return socket_path


def run_capture(cmd, env, timeout):
    try:
        proc = subprocess.run(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            env=env,
            timeout=timeout,
            check=False,
        )
    except (OSError, subprocess.TimeoutExpired) as exc:
        fail(f"client execution failed ({cmd[0]}): {exc}")
    if proc.returncode != 0:
        tail = proc.stderr.decode("utf-8", "replace")[-2000:].strip()
        fail(f"client {os.path.basename(cmd[0])} exited {proc.returncode}: {tail}")
    try:
        return proc.stdout.decode("utf-8", "strict")
    except UnicodeError as exc:
        fail(f"client output is not UTF-8: {exc}")


def run_json(cmd, env, timeout=120):
    output = run_capture(cmd, env, timeout)
    lines = [line for line in output.splitlines() if line.strip()]
    if not lines:
        fail("client returned no JSON output")
    try:
        return json.loads(lines[-1])
    except json.JSONDecodeError as exc:
        fail(f"client returned invalid JSON: {exc}")


def run_digest(cmd, env, timeout=600):
    digest = hashlib.sha256()
    try:
        with tempfile.TemporaryFile() as errfile:
            proc = subprocess.Popen(
                cmd,
                stdout=subprocess.PIPE,
                stderr=errfile,
                env=env,
            )
            try:
                assert proc.stdout is not None
                for chunk in iter(lambda: proc.stdout.read(1024 * 1024), b""):
                    digest.update(chunk)
                returncode = proc.wait(timeout=timeout)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                fail(f"client {os.path.basename(cmd[0])} timed out")
            errfile.seek(0)
            tail = errfile.read()[-2000:].decode("utf-8", "replace").strip()
    except OSError as exc:
        fail(f"client execution failed ({cmd[0]}): {exc}")
    if returncode != 0:
        fail(f"client {os.path.basename(cmd[0])} exited {returncode}: {tail}")
    return digest.hexdigest()


def pg_base_cmd(database):
    psql = resolve_tool("psql", PG_BIN_DIR)
    return [
        psql,
        "-X",
        "-w",
        "-h",
        PG_HOST,
        "-p",
        str(PG_PORT),
        "-U",
        PG_USER,
        "-d",
        database,
        "-v",
        "ON_ERROR_STOP=1",
    ]


def mysql_base_cmd(socket_path):
    mysql = resolve_tool("mysql", MYSQL_BIN_DIR)
    cmd = [mysql, "--no-defaults"]
    if socket_path:
        cmd.append(f"--socket={socket_path}")
    else:
        cmd.extend(["--protocol=TCP", "-h", MYSQL_HOST, "-P", str(MYSQL_PORT)])
    cmd.extend(
        [
            "-uroot",
            "--batch",
            "--raw",
            "--skip-column-names",
            "--default-character-set=utf8mb4",
        ]
    )
    return cmd


def pg_metadata(database):
    sql = (
        "SELECT json_build_object("
        "'port', current_setting('port'),"
        "'database', current_database(),"
        "'server_addr', host(inet_server_addr()),"
        "'server_version', version(),"
        "'timezone', current_setting('TimeZone'))"
    )
    cmd = pg_base_cmd(database) + ["-A", "-t", "-q", "-c", sql]
    meta = run_json(cmd, pg_env())
    required = {"port", "database", "server_addr", "server_version", "timezone"}
    if not isinstance(meta, dict) or set(meta) != required:
        fail("PostgreSQL metadata has an unexpected shape")
    if meta["port"] != str(PG_PORT):
        fail(f"connected PostgreSQL server port is {meta['port']}, expected {PG_PORT}")
    if meta["server_addr"] != PG_HOST:
        fail(f"PostgreSQL server address is {meta['server_addr']}, expected {PG_HOST}")
    if meta["database"] != database:
        fail(f"connected PostgreSQL database is {meta['database']}, expected {database}")
    if meta["timezone"] != "Asia/Shanghai":
        fail(f"PostgreSQL timezone is {meta['timezone']}, expected Asia/Shanghai")
    return meta


def mysql_metadata(database, socket_path):
    db_expr = "DATABASE()"
    sql = (
        "SELECT JSON_OBJECT("
        "'port', @@port,"
        f"'database', {db_expr},"
        "'server_version', VERSION(),"
        "'datadir', @@datadir,"
        "'timezone_global', @@global.time_zone,"
        "'timezone_session', @@session.time_zone)"
    )
    cmd = mysql_base_cmd(socket_path) + ["-e", sql]
    if database:
        cmd.append(database)
    meta = run_json(cmd, mysql_env())
    required = {
        "port",
        "database",
        "server_version",
        "datadir",
        "timezone_global",
        "timezone_session",
    }
    if not isinstance(meta, dict) or set(meta) != required:
        fail("MySQL metadata has an unexpected shape")
    if require_int(meta["port"], "MySQL @@port") != MYSQL_PORT:
        fail(f"connected MySQL server port is {meta['port']}, expected {MYSQL_PORT}")
    if database is not None and meta["database"] != database:
        fail(f"connected MySQL database is {meta['database']}, expected {database}")
    datadir = meta["datadir"]
    if not isinstance(datadir, str) or not os.path.isabs(datadir):
        fail("MySQL @@datadir is not an absolute path")
    real_dir = os.path.realpath(datadir)
    real_root = os.path.realpath(RUNTIME_ROOT)
    if not (real_dir == real_root or real_dir.startswith(real_root + os.sep)):
        fail(f"MySQL datadir {datadir} is outside {RUNTIME_ROOT}")
    if meta["timezone_global"] != "+08:00" or meta["timezone_session"] != "+08:00":
        fail(
            "MySQL timezone must be +08:00 for global and session, got "
            f"{meta['timezone_global']}/{meta['timezone_session']}"
        )
    return meta


def pg_counts_and_invariants(database, tables):
    count_selects = " UNION ALL ".join(
        f"SELECT '{name}' AS t, count(*) AS c FROM \"{name}\"" for name in tables
    )
    invariant_sql = (
        "json_build_object("
        "'capacity_overflow', (SELECT count(*) FROM activity a WHERE "
        "(SELECT count(*) FROM participation p WHERE p.activity_id=a.id AND p.status='FORMAL')"
        " + (SELECT count(*) FROM invitation i JOIN participation p ON p.id=i.participation_id"
        " WHERE p.activity_id=a.id AND i.status='PENDING' AND i.expires_at > now())"
        " > a.capacity),"
        "'duplicate_participation', (SELECT count(*) FROM (SELECT activity_id,user_id"
        " FROM participation GROUP BY activity_id,user_id HAVING count(*)>1) d),"
        "'orphan_participation', (SELECT count(*) FROM participation p"
        " LEFT JOIN activity a ON a.id=p.activity_id"
        " LEFT JOIN app_user u ON u.id=p.user_id WHERE a.id IS NULL OR u.id IS NULL),"
        "'orphan_invitation', (SELECT count(*) FROM invitation i"
        " LEFT JOIN participation p ON p.id=i.participation_id WHERE p.id IS NULL),"
        "'orphan_notification', (SELECT count(*) FROM notification n"
        " LEFT JOIN app_user u ON u.id=n.user_id WHERE u.id IS NULL))"
    )
    sql = (
        "SELECT json_build_object("
        "'counts', (SELECT json_object_agg(t,c) FROM ("
        + count_selects
        + ") s),"
        "'invariants', "
        + invariant_sql
        + ")"
    )
    cmd = pg_base_cmd(database) + ["-A", "-t", "-q", "-c", sql]
    data = run_json(cmd, pg_env())
    if not isinstance(data, dict) or set(data) != {"counts", "invariants"}:
        fail("PostgreSQL count/invariant result has an unexpected shape")
    validate_counts(data["counts"], "counts", tables)
    validate_invariants(data["invariants"], require_zero=True)
    return data["counts"], data["invariants"]


def mysql_counts_and_invariants(database, tables, socket_path):
    count_selects = " UNION ALL ".join(
        f"SELECT '{name}' AS t, COUNT(*) AS c FROM `{name}`" for name in tables
    )
    invariant_sql = (
        "JSON_OBJECT("
        "'capacity_overflow', (SELECT COUNT(*) FROM activity a WHERE "
        "(SELECT COUNT(*) FROM participation p WHERE p.activity_id=a.id AND p.status='FORMAL')"
        " + (SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id"
        " WHERE p.activity_id=a.id AND i.status='PENDING' AND i.expires_at > NOW())"
        " > a.capacity),"
        "'duplicate_participation', (SELECT COUNT(*) FROM (SELECT activity_id,user_id"
        " FROM participation GROUP BY activity_id,user_id HAVING COUNT(*)>1) d),"
        "'orphan_participation', (SELECT COUNT(*) FROM participation p"
        " LEFT JOIN activity a ON a.id=p.activity_id"
        " LEFT JOIN app_user u ON u.id=p.user_id WHERE a.id IS NULL OR u.id IS NULL),"
        "'orphan_invitation', (SELECT COUNT(*) FROM invitation i"
        " LEFT JOIN participation p ON p.id=i.participation_id WHERE p.id IS NULL),"
        "'orphan_notification', (SELECT COUNT(*) FROM notification n"
        " LEFT JOIN app_user u ON u.id=n.user_id WHERE u.id IS NULL))"
    )
    sql = (
        "SELECT JSON_OBJECT("
        "'counts', (SELECT JSON_OBJECTAGG(t,c) FROM ("
        + count_selects
        + ") s),"
        "'invariants', "
        + invariant_sql
        + ")"
    )
    cmd = mysql_base_cmd(socket_path) + ["-e", sql, database]
    data = run_json(cmd, mysql_env())
    if not isinstance(data, dict) or set(data) != {"counts", "invariants"}:
        fail("MySQL count/invariant result has an unexpected shape")
    validate_counts(data["counts"], "counts", tables)
    validate_invariants(data["invariants"], require_zero=True)
    return data["counts"], data["invariants"]


def pg_digest(table, primary_key):
    sql = (
        "SET TimeZone='Asia/Shanghai';"
        "SET DateStyle='ISO, YMD';"
        "SET IntervalStyle='postgres';"
        "SET extra_float_digits=3;"
        f'COPY (SELECT * FROM "{table}" ORDER BY "{primary_key}") TO STDOUT'
    )
    cmd = pg_base_cmd(PG_SOURCE_DB if False else None) if False else None
    raise AssertionError("unreachable")


def pg_table_digest(database, table, primary_key):
    sql = (
        "SET TimeZone='Asia/Shanghai';"
        "SET DateStyle='ISO, YMD';"
        "SET IntervalStyle='postgres';"
        "SET extra_float_digits=3;"
        f'COPY (SELECT * FROM "{table}" ORDER BY "{primary_key}") TO STDOUT'
    )
    cmd = pg_base_cmd(database) + ["-q", "-A", "-t", "-c", sql]
    return run_digest(cmd, pg_env())


def mysql_columns(database, tables, socket_path):
    sql = (
        "SELECT table_name, column_name FROM information_schema.columns "
        f"WHERE table_schema = '{database}' "
        "ORDER BY table_name, ordinal_position"
    )
    cmd = mysql_base_cmd(socket_path) + ["-e", sql]
    output = run_capture(cmd, mysql_env(), 120)
    columns = {name: [] for name in tables}
    for line in output.splitlines():
        if not line:
            continue
        parts = line.split("\t")
        if len(parts) != 2:
            fail("unexpected information_schema.columns output")
        table, column = parts
        if table not in columns:
            fail(f"information_schema returned unexpected table {table!r}")
        if not SQL_IDENT_RE.fullmatch(column):
            fail(f"unsafe column identifier {column!r} from information_schema")
        columns[table].append(column)
    for table in tables:
        if not columns[table]:
            fail(f"table {table} has no columns in information_schema")
        if PK_COLUMNS[table] not in columns[table]:
            fail(f"ordering key {PK_COLUMNS[table]} is missing from table {table}")
    return columns


def mysql_table_digest(database, table, columns, primary_key, socket_path):
    hex_columns = ",".join(
        f"IFNULL(HEX(`{column}`),'NULL')" for column in columns
    )
    sql = (
        "SET time_zone='+08:00';"
        f"SELECT CONCAT_WS(CHAR(9),{hex_columns}) FROM `{table}` "
        f"ORDER BY `{primary_key}`"
    )
    cmd = mysql_base_cmd(socket_path) + ["-e", sql, database]
    return run_digest(cmd, mysql_env())


def collect_observation(dialect, database, tables, snapshot_path, schema_sha, mysql_socket):
    if dialect == "pg":
        meta = pg_metadata(database)
        counts, invariants = pg_counts_and_invariants(database, tables)
        table_map = {}
        for name in tables:
            table_map[name] = {
                "count": counts[name],
                "sha256": pg_table_digest(database, name, PK_COLUMNS[name]),
            }
    else:
        meta = mysql_metadata(database, mysql_socket)
        counts, invariants = mysql_counts_and_invariants(database, tables, mysql_socket)
        columns = mysql_columns(database, tables, mysql_socket)
        table_map = {}
        for name in tables:
            table_map[name] = {
                "count": counts[name],
                "sha256": mysql_table_digest(
                    database, name, columns[name], PK_COLUMNS[name], mysql_socket
                ),
            }
    anchors = {name: table_map[name]["count"] for name in ANCHOR_TABLES}
    return {
        "dialect": dialect,
        "source_host": "127.0.0.1",
        "source_port": expected_source_port(dialect),
        "source_database": database,
        "server_version": meta["server_version"],
        "schema_sha256": schema_sha,
        "snapshot_sha256": sha256_file(snapshot_path),
        "snapshot_bytes": os.path.getsize(snapshot_path),
        "tables": table_map,
        "business_anchors": anchors,
        "timezone": (
            {"name": meta["timezone"]}
            if dialect == "pg"
            else {
                "global": meta["timezone_global"],
                "session": meta["timezone_session"],
            }
        ),
        "invariants": invariants,
    }


def write_manifest(path, manifest):
    if os.path.lexists(path):
        fail(f"refusing to overwrite existing manifest: {path}")
    payload = (json.dumps(manifest, indent=2, sort_keys=True) + "\n").encode("utf-8")
    try:
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        try:
            os.write(fd, payload)
            os.fsync(fd)
        finally:
            os.close(fd)
        os.chmod(path, 0o600)
    except OSError as exc:
        fail(f"cannot write manifest {path}: {exc}")


def diff_observation(manifest, observation):
    diffs = []
    for key in OBSERVATION_SCALARS:
        if manifest[key] != observation[key]:
            diffs.append(f"{key}: manifest={manifest[key]!r} target={observation[key]!r}")
    if manifest["source_database"] != PG_SOURCE_DB:
        diffs.append("manifest source_database is not cb_fix_verify")
    # The only allowed manifest/target difference: source is renamed to candidate.
    if observation["source_database"] != observation.get("_candidate"):
        diffs.append(
            "target source_database: "
            f"{observation['source_database']!r} != candidate {observation.get('_candidate')!r}"
        )
    manifest_tables = manifest["tables"]
    target_tables = observation["tables"]
    for name in sorted(set(manifest_tables) | set(target_tables)):
        left = manifest_tables.get(name)
        right = target_tables.get(name)
        if left is None or right is None:
            diffs.append(f"tables.{name}: missing on one side")
            continue
        if left["count"] != right["count"]:
            diffs.append(
                f"tables.{name}.count: manifest={left['count']} target={right['count']}"
            )
        if left["sha256"] != right["sha256"]:
            diffs.append(f"tables.{name}.sha256 mismatch")
    for key in ("business_anchors", "timezone", "invariants"):
        if manifest[key] != observation[key]:
            diffs.append(f"{key}: manifest={manifest[key]!r} target={observation[key]!r}")
    return diffs


# ---------------------------------------------------------------------------
# commands

def cmd_probe(args):
    if args.dialect == "pg":
        pg_metadata(args.database or PG_SOURCE_DB)
        database = args.database or PG_SOURCE_DB
        log(
            f"PROBE OK dialect=pg host={PG_HOST} port={PG_PORT} "
            f"database={database} timezone=Asia/Shanghai"
        )
    else:
        socket_path = validate_mysql_socket_path(args.mysql_socket)
        mysql_metadata(args.database, socket_path)
        log(
            f"PROBE OK dialect=mysql port={MYSQL_PORT} "
            f"database={args.database or '(server)'} timezone=+08:00"
        )
    return 0


def cmd_snapshot(args):
    if not os.path.isabs(args.out):
        fail("--out must be an absolute path")
    if os.path.lexists(args.out):
        fail(f"refusing to overwrite existing --out: {args.out}")
    tables = derive_tables_pair(args.schema, args.schema_mysql)
    schema_sha = sha256_file(args.schema if args.dialect == "pg" else args.schema_mysql)
    require_regular_file(args.snapshot, "snapshot")
    screen_sql(args.snapshot, args.dialect, tables)
    socket_path = validate_mysql_socket_path(args.mysql_socket)
    database = PG_SOURCE_DB
    if args.dialect == "pg":
        pg_metadata(database)
    else:
        mysql_metadata(database, socket_path)
    observation = collect_observation(
        args.dialect, database, tables, args.snapshot, schema_sha, socket_path
    )
    if observation["source_database"] != database:
        fail("unexpected source database")
    manifest = {
        "manifest_version": MANIFEST_VERSION,
        "tool": TOOL_NAME,
        "created_at_utc": datetime.now(timezone.utc).isoformat(),
        "dialect": args.dialect,
        "source_host": observation["source_host"],
        "source_port": observation["source_port"],
        "source_database": observation["source_database"],
        "server_version": observation["server_version"],
        "schema_sha256": schema_sha,
        "snapshot_sha256": observation["snapshot_sha256"],
        "snapshot_bytes": observation["snapshot_bytes"],
        "tables": observation["tables"],
        "business_anchors": observation["business_anchors"],
        "timezone": observation["timezone"],
        "invariants": observation["invariants"],
    }
    validate_manifest(args.out if False else args.manifest, args.dialect, tables, schema_sha, args.snapshot) if False else None
    write_manifest(args.out, manifest)
    log(
        f"SNAPSHOT MANIFEST OK dialect={args.dialect} tables=24 "
        f"anchors=" + ",".join(f"{k}={manifest['business_anchors'][k]}" for k in ANCHOR_TABLES)
    )
    return 0


def cmd_precheck(args):
    manifest, tables = validate_snapshot_pair(
        args.snapshot, args.manifest, args.dialect, args.schema, args.schema_mysql, args.candidate
    )
    log(
        f"PRECHECK OK dialect={args.dialect} tables=24 candidate={args.candidate} "
        f"snapshot_sha256={manifest['snapshot_sha256'][:12]}…"
    )
    return 0


def cmd_compare(args):
    if args.target_database != args.candidate:
        fail("--target-database must equal --candidate")
    manifest, tables = validate_snapshot_pair(
        args.snapshot, args.manifest, args.dialect, args.schema, args.schema_mysql, args.candidate
    )
    socket_path = validate_mysql_socket_path(args.mysql_socket)
    schema_sha = sha256_file(args.schema if args.dialect == "pg" else args.schema_mysql)
    observation = collect_observation(
        args.dialect,
        args.candidate,
        tables,
        args.snapshot,
        schema_sha,
        socket_path,
    )
    observation["_candidate"] = args.candidate
    diffs = diff_observation(manifest, observation)
    if diffs:
        print("SAFE-RESTORE VERIFICATION FAILED", file=sys.stderr)
        for line in diffs:
            print(f"  mismatch: {line}", file=sys.stderr)
        return 2
    count_total = sum(entry["count"] for entry in observation["tables"].values())
    log(
        f"SAFE-RESTORE VERIFIED dialect={args.dialect} candidate={args.candidate} "
        f"tables=24 rows={count_total} invariants=0/0/0/0/0 "
        f"content_sha256=per-table"
    )
    return 0


def build_parser():
    parser = argparse.ArgumentParser(
        prog=TOOL_NAME,
        description="Manifest and fail-closed comparison helper for isolated R2 restore.",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    probe = sub.add_parser("probe", help="assert the fixed isolated server identity")
    probe.add_argument("--dialect", choices=("pg", "mysql"), required=True)
    probe.add_argument("--database", default=None)
    probe.add_argument("--mysql-socket", default=None)
    probe.set_defaults(func=cmd_probe)

    snapshot = sub.add_parser("snapshot", help="collect counts/digests and write a manifest")
    snapshot.add_argument("--dialect", choices=("pg", "mysql"), required=True)
    snapshot.add_argument("--schema", required=True)
    snapshot.add_argument("--schema-mysql", required=True)
    snapshot.add_argument("--snapshot", required=True)
    snapshot.add_argument("--out", required=True)
    snapshot.add_argument("--mysql-socket", default=None)
    snapshot.set_defaults(func=cmd_snapshot)

    precheck = sub.add_parser("precheck", help="verify artifacts without any DB access")
    precheck.add_argument("--dialect", choices=("pg", "mysql"), required=True)
    precheck.add_argument("--schema", required=True)
    precheck.add_argument("--schema-mysql", required=True)
    precheck.add_argument("--snapshot", required=True)
    precheck.add_argument("--manifest", required=True)
    precheck.add_argument("--candidate", required=True)
    precheck.set_defaults(func=cmd_precheck)

    compare = sub.add_parser("compare", help="recompute the candidate and assert equality")
    compare.add_argument("--dialect", choices=("pg", "mysql"), required=True)
    compare.add_argument("--schema", required=True)
    compare.add_argument("--schema-mysql", required=True)
    compare.add_argument("--snapshot", required=True)
    compare.add_argument("--manifest", required=True)
    compare.add_argument("--candidate", required=True)
    compare.add_argument("--target-database", required=True)
    compare.add_argument("--mysql-socket", default=None)
    compare.set_defaults(func=cmd_compare)
    return parser


def main(argv):
    parser = build_parser()
    args = parser.parse_args(argv)
    try:
        return args.func(args)
    except SafetyError as exc:
        print(f"{TOOL_NAME}: SAFETY FAILURE: {exc}", file=sys.stderr)
        return 2
    except KeyboardInterrupt:
        print(f"{TOOL_NAME}: interrupted", file=sys.stderr)
        return 130


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
