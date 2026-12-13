#!/usr/bin/env python3
"""Fail-closed, candidate-only restore for trusted local Campus Buddy dumps.

No application lifecycle operation is implemented. `precheck` is offline.
Requires sibling safe-manifest.py; run with python3 -I -B. See README-safe-restore.md.
"""
import argparse
from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('restore_manifest', HERE / 'safe-manifest.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)


class ClientError(RuntimeError):
    def __init__(self, code, stage):
        self.code = code if code > 0 else 128 - code
        super().__init__(f'{stage}: native client exit={self.code}; candidate is NOT verified')


def require(condition, message):
    if not condition:
        raise m.SafetyError(message)


def regular(path, label):
    m.require_regular_file(str(path), label)
    require(path.resolve(strict=True) == path, f'{label} path contains a symlink')


def validate_endpoint(dialect, host, port, candidate, allow):
    require(host == '127.0.0.1', 'only literal 127.0.0.1 is allowed (no DNS/socket override)')
    require(port == (5545 if dialect == 'pg' else 3308), 'shared or non-reserved port refused offline')
    m.validate_candidate(candidate)
    require(bool(allow) and candidate in allow, 'candidate must be explicitly named in --allow-candidate')
    for name in allow:
        m.validate_candidate(name)
        require(dialect != 'pg' or len(name) <= 63, 'PostgreSQL candidate would exceed the 63-byte identifier limit')


def sql_screen(snapshot, dialect, tables):
    m.screen_sql(str(snapshot), dialect, tables)
    # Additional native-dump safety restrictions, NOT an untrusted-SQL sandbox.
    # In particular, explicit COMMIT must not defeat psql --single-transaction.
    in_copy = False
    for num, line in enumerate(snapshot.read_text(encoding='utf-8').splitlines(), 1):
        if dialect == 'pg' and in_copy:
            if line == r'\.':
                in_copy = False
            continue
        if dialect == 'pg' and re.match(r'(?i)^\s*COPY\b.*\bFROM\s+stdin;\s*$', line):
            in_copy = True
            continue
        if line.lstrip().startswith(('--', '#')):
            continue
        require(not re.search(r'(?i)^\s*(?:BEGIN|COMMIT|END|ROLLBACK|SAVEPOINT|RELEASE\s+SAVEPOINT|START\s+TRANSACTION)\b', line),
                f'explicit transaction control refused at line {num}')
        require(not re.search(r'(?i)\b(?:cb_fix_verify|campus_buddy|mysql|postgres)[`\"]?\s*\.', line),
                f'source/shared database qualification refused at line {num}')
        require(not re.search(r'(?i)^\s*(?:CREATE|ALTER|DROP)\s+(?:ROLE|USER|SERVER|EXTENSION|FUNCTION|PROCEDURE|TRIGGER)\b', line),
                f'non-table native-dump DDL refused at line {num}')


def mysql_import_sql(text):
    """Stage native named FKs after all rows, with FK enforcement always ON.

    mysql dumps are alphabetical; creating/importing them directly otherwise
    requires FOREIGN_KEY_CHECKS=0. Deferring ADD CONSTRAINT validates every row
    on addition and supports inter-table cycles without disabling enforcement.
    Only native one-line named FK definitions are accepted, never arbitrary SQL.
    """
    current = None
    constraints = []
    lines = []
    for line in text.splitlines():
        if 'FOREIGN_KEY_CHECKS' in line.upper():
            require(re.fullmatch(r'/\*!40014 SET (?:@OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0|FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS) \*/;', line) is not None,
                    'unrecognized FOREIGN_KEY_CHECKS modification refused')
            continue  # inherited native dump guard is replaced, not executed
        created = re.match(r'^CREATE TABLE `([a-z_]+)` \(', line)
        if created:
            current = created.group(1)
        if re.match(r'^\) ENGINE=', line):
            require(current is not None, 'unexpected native CREATE terminator')
            if lines:
                lines[-1] = lines[-1].rstrip().removesuffix(',')
            current = None
        if re.match(r'^\s*CONSTRAINT .*FOREIGN KEY', line):
            require(current is not None, 'FK outside native CREATE TABLE')
            definition = line.strip().removesuffix(',')
            require(re.fullmatch(r'CONSTRAINT `[A-Za-z0-9_]+` FOREIGN KEY \(`[a-z_]+`\) REFERENCES `[a-z_]+` \(`[a-z_]+`\)(?: ON (?:DELETE|UPDATE) (?:RESTRICT|CASCADE|SET NULL|NO ACTION)){0,2}', definition) is not None,
                    'unsupported native FK syntax; refuse to weaken constraints')
            constraints.append(f'ALTER TABLE `{current}` ADD {definition};')
            continue
        lines.append(line)
    require(current is None, 'unterminated native CREATE TABLE')
    # source FK clauses were removed only from CREATEs and are now validated as
    # named ALTERs in the new candidate; no FK bypass or orphan auto-repair.
    return 'SET SESSION foreign_key_checks=1;\n' + '\n'.join(lines) + '\n' + '\n'.join(constraints) + '\n'


def prepare(args):
    # These checks precede any client construction, process execution or DB access.
    validate_endpoint(args.dialect, args.host, args.port, args.candidate, args.allow_candidate)
    snapshot, manifest = Path(args.snapshot), Path(args.manifest)
    schema, schema_mysql = Path(args.schema), Path(args.schema_mysql)
    for path, label in ((snapshot, 'snapshot'), (manifest, 'manifest'),
                        (schema, 'schema'), (schema_mysql, 'schema-mysql')):
        regular(path, label)
    tables = m.derive_tables_pair(str(schema), str(schema_mysql))
    schema_sha = m.sha256_file(str(schema if args.dialect == 'pg' else schema_mysql))
    value = m.validate_manifest(str(manifest), args.dialect, tables, schema_sha, str(snapshot))
    sql_screen(snapshot, args.dialect, tables)
    if args.dialect == 'mysql':
        mysql_import_sql(snapshot.read_text(encoding='utf-8'))  # offline validation before any client
    return value, tables, schema_sha


def write_new(path, value):
    with path.open('x', encoding='utf-8') as f:
        json.dump(value, f, ensure_ascii=False, sort_keys=True, indent=2)
        f.write('\n')
        f.flush()
        os.fsync(f.fileno())


class Restore:
    def __init__(self, args, manifest, tables, schema_sha):
        self.a, self.manifest, self.tables, self.schema_sha = args, manifest, tables, schema_sha
        self.audit = Path(args.evidence_dir)
        require(self.audit.is_absolute() and self.audit.parent.resolve(strict=True) == self.audit.parent,
                'evidence-dir needs an absolute, existing, non-symlink parent')
        require(not self.audit.exists() and not self.audit.is_symlink(), 'refuse existing evidence-dir')
        root = Path(args.runtime_root)
        require(root.is_absolute() and root.resolve(strict=True) == root and root.is_dir(), 'unsafe runtime-root')
        regular(root / '.owner', 'runtime owner marker')
        require(root.stat().st_uid == os.getuid() and (root / '.owner').stat().st_uid == os.getuid(),
                'runtime/owner marker must belong to the current runner')
        marker = (root / '.owner').read_text().splitlines()
        require(len(marker) == 3 and marker[:2] == ['campus-buddy/shenmo/resume-4', str(root)],
                'not an owned resume-4 runtime')
        require(re.fullmatch(r'[a-zA-Z_][a-zA-Z0-9_]{0,62}', args.user) is not None, 'unsafe DB user identifier')
        tool = Path(args.psql if args.dialect == 'pg' else args.mysql)
        regular(tool, 'native client')
        require(os.access(tool, os.X_OK), 'native client is not executable')
        secret_name = 'PGPASSWORD' if args.dialect == 'pg' else 'MYSQL_PWD'
        self.secret = os.environ.get(secret_name, '')
        require(bool(self.secret), f'{secret_name} must be supplied in process memory (never a password argument/file)')
        self.audit.mkdir(mode=0o700)
        (self.audit / 'empty-home').mkdir(mode=0o700)
        self.environment = {'PATH': '/usr/bin:/bin', 'HOME': str(self.audit / 'empty-home'),
                            'TZ': 'Asia/Shanghai', 'LANG': 'C.UTF-8', 'LC_ALL': 'C.UTF-8', secret_name: self.secret}
        if args.dialect == 'pg':
            self.environment.update(PGPASSFILE='/dev/null', PGSERVICEFILE='/dev/null', PGCONNECT_TIMEOUT='4')
            if args.pg_lib_dir:
                require(all(Path(p).is_absolute() and Path(p).is_dir() for p in args.pg_lib_dir.split(':')),
                        'pg-lib-dir must contain existing absolute library directories')
                self.environment['LD_LIBRARY_PATH'] = args.pg_lib_dir
        else:
            # --no-defaults also needs an unused login-path file in 8.0.
            self.environment['MYSQL_TEST_LOGIN_FILE'] = str(self.audit / 'empty-home/no-login-paths')
        self.snapshot = self.audit / 'snapshot.sql'
        shutil.copyfile(args.snapshot, self.snapshot)
        shutil.copyfile(args.manifest, self.audit / 'manifest.json')
        # Execute the copied bytes only. A concurrent change in the originals
        # cannot make the import diverge from the checksum we actually validated.
        copied = m.validate_manifest(str(self.audit / 'manifest.json'), args.dialect, tables, schema_sha, str(self.snapshot))
        require(copied == manifest, 'manifest changed during copy')
        sql_screen(self.snapshot, args.dialect, tables)
        self.import_file = self.snapshot
        if args.dialect == 'mysql':
            self.import_file = self.audit / 'mysql-import-enforced.sql'
            with self.import_file.open('x') as f:
                f.write(mysql_import_sql(self.snapshot.read_text(encoding='utf-8')))
        self.sequence = 0
        self.created = False
        self.journal('validated', {'snapshot_sha256': copied['snapshot_sha256'],
                                  'import_sha256': m.sha256_file(str(self.import_file))})
        # Reuse existing deterministic 24-table observations with explicit,
        # sanitized native connection arguments and environment.
        m.RUNTIME_ROOT = str(root)
        m.pg_base_cmd = self.pg_cmd
        m.mysql_base_cmd = lambda _socket: self.mysql_cmd(None)
        m.pg_env = lambda: self.environment.copy()
        m.mysql_env = lambda: self.environment.copy()

    def journal(self, stage, details=None):
        value = {'at': datetime.now(timezone.utc).isoformat(), 'stage': stage,
                 'candidate': self.a.candidate, 'dialect': self.a.dialect, **(details or {})}
        with (self.audit / 'journal.jsonl').open('a') as f:
            f.write(json.dumps(value, ensure_ascii=False, sort_keys=True) + '\n')
            f.flush()
            os.fsync(f.fileno())

    def pg_cmd(self, database):
        return [self.a.psql, '-X', '-w', '-h', '127.0.0.1', '-p', '5545', '-U', self.a.user,
                '-d', database, '-v', 'ON_ERROR_STOP=on']

    def mysql_cmd(self, database):
        return [self.a.mysql, '--no-defaults', '--protocol=TCP', '-h', '127.0.0.1', '-P', '3308',
                '-u' + self.a.user, '--ssl-mode=REQUIRED', '--batch', '--raw', '--skip-column-names',
                '--default-character-set=utf8mb4', '--skip-force', '--binary-mode', '--local-infile=0',
                '--connect-timeout=4', *([database] if database else [])]

    def client(self, args, stage, data=None, timeout=150):
        self.sequence += 1
        # argv contains no password, secret environment is never serialized.
        with (self.audit / f'{self.sequence:02d}-{stage}.argv.json').open('x') as f:
            json.dump(args, f, ensure_ascii=False)
        result = subprocess.run(args, input=data, text=True, encoding='utf-8', capture_output=True,
                                cwd=self.audit / 'empty-home', env=self.environment, timeout=timeout)
        with (self.audit / f'{self.sequence:02d}-{stage}.log').open('x') as f:
            f.write(result.stdout.replace(self.secret, '[redacted]'))
            f.write(result.stderr.replace(self.secret, '[redacted]'))
            f.write(f'\nexit={result.returncode}\n')
        self.journal(stage, {'client_exit': result.returncode})
        if result.returncode:
            raise ClientError(result.returncode, stage)
        return result.stdout.strip()

    def scalar(self, sql, stage):
        if self.a.dialect == 'pg':
            return self.client(self.pg_cmd(m.PG_SOURCE_DB) + ['-qAt', '-c', sql], stage)
        return self.client(self.mysql_cmd(m.MYSQL_SOURCE_DB) + ['-e', sql], stage)

    def identity_and_create(self):
        candidate = self.a.candidate
        if self.a.dialect == 'pg':
            meta = m.pg_metadata(m.PG_SOURCE_DB)
            require(meta['server_version'] == self.manifest['server_version'], 'PG server version differs from snapshot')
            # A fixed port alone is insufficient: fail closed unless the native
            # server also identifies its private data directory under our root.
            datadir = self.scalar("SELECT current_setting('data_directory');", 'server-identity')
            require(Path(datadir).resolve(strict=True) == Path(self.a.runtime_root) / 'pg-data', 'PG datadir mismatch')
            exists = self.scalar(f"SELECT count(*) FROM pg_database WHERE datname='{candidate}';", 'candidate-exists')
            require(exists == '0', 'candidate already exists; never drop/overwrite/reuse')
            ddl = f'CREATE DATABASE "{candidate}" TEMPLATE template0 ENCODING \'UTF8\';'
        else:
            meta = m.mysql_metadata(m.MYSQL_SOURCE_DB, None)
            require(meta['server_version'] == self.manifest['server_version'], 'MySQL server version differs from snapshot')
            require(Path(meta['datadir']).resolve(strict=True) == Path(self.a.runtime_root) / 'mysql-data', 'MySQL datadir mismatch')
            exists = self.scalar('SELECT count(*) FROM information_schema.schemata '
                                 f"WHERE schema_name='{candidate}';", 'candidate-exists')
            require(exists == '0', 'candidate already exists; never drop/overwrite/reuse')
            ddl = f'CREATE DATABASE `{candidate}` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;'
        # No IF NOT EXISTS: a creation race fails rather than importing into an
        # existing DB. Failure candidates are quarantined, not auto-dropped.
        self.scalar(ddl, 'create-candidate')
        self.created = True
        self.journal('candidate-created-quarantined')

    def import_snapshot(self):
        if self.a.dialect == 'pg':
            return self.client(self.pg_cmd(self.a.candidate) + ['--single-transaction', '-f', str(self.snapshot)],
                               'restore', timeout=600)
        return self.client(self.mysql_cmd(self.a.candidate), 'restore', self.import_file.read_text(), timeout=600)

    def verify(self):
        namespace = 'public' if self.a.dialect == 'pg' else self.a.candidate
        sql = 'SELECT table_name FROM information_schema.tables '
        sql += f"WHERE table_schema='{namespace}' AND table_type='BASE TABLE' ORDER BY table_name;"
        if self.a.dialect == 'pg':
            rows = self.client(self.pg_cmd(self.a.candidate) + ['-qAt', '-c', sql], 'inventory')
        else:
            rows = self.client(self.mysql_cmd(self.a.candidate) + ['-e', sql], 'inventory')
        require(rows.splitlines() == self.tables, 'target inventory differs from exactly 24 manifest tables')
        observation = m.collect_observation(self.a.dialect, self.a.candidate, self.tables, str(self.snapshot), self.schema_sha, None)
        observation['_candidate'] = self.a.candidate
        write_new(self.audit / 'observation.json', observation)
        diffs = m.diff_observation(self.manifest, observation)
        require(not diffs, 'verification mismatch: ' + '; '.join(diffs))

    def run(self):
        try:
            self.identity_and_create()
            self.import_snapshot()
            self.verify()
            self.journal('verification-complete-no-application-started')
            # This is the ONLY success marker and the final write, after every
            # assertion and diagnostic journal write has succeeded.
            pending = self.audit / '.verified-pending.json'
            write_new(pending, {'candidate': self.a.candidate,
                      'dialect': self.a.dialect, 'snapshot_sha256': self.manifest['snapshot_sha256'],
                      'tables': 24, 'application_started': False})
            os.link(pending, self.audit / 'VERIFIED.json')
        except Exception as exc:
            self.journal('FAILED-NOT-VERIFIED', {'candidate_created': self.created,
                         'error': str(exc).replace(self.secret, '[redacted]')})
            raise


def parser():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('action', choices=['precheck', 'restore'])
    p.add_argument('--dialect', choices=['pg', 'mysql'], required=True)
    p.add_argument('--host', required=True)
    p.add_argument('--port', type=int, required=True)
    p.add_argument('--candidate', required=True)
    p.add_argument('--allow-candidate', action='append', required=True)
    p.add_argument('--snapshot', required=True)
    p.add_argument('--manifest', required=True)
    p.add_argument('--schema', required=True)
    p.add_argument('--schema-mysql', required=True)
    p.add_argument('--runtime-root')
    p.add_argument('--evidence-dir')
    p.add_argument('--user')
    p.add_argument('--psql')
    p.add_argument('--mysql')
    p.add_argument('--pg-lib-dir')
    return p


def main(argv=None):
    os.umask(0o077)
    args = parser().parse_args(argv)
    try:
        manifest, tables, schema_sha = prepare(args)
        if args.action == 'precheck':
            print(f'PRECHECK OK (OFFLINE ONLY) dialect={args.dialect} tables=24; no database contacted')
            return 0
        require(all([args.runtime_root, args.evidence_dir, args.user,
                     args.psql if args.dialect == 'pg' else args.mysql]),
                'restore requires runtime-root/evidence-dir/user and an absolute native client path')
        Restore(args, manifest, tables, schema_sha).run()
        print(f'SAFE-RESTORE VERIFIED candidate={args.candidate} dialect={args.dialect}; no application started')
        return 0
    except ClientError as exc:
        print(f'safe-restore.py: {exc}', file=sys.stderr)
        return exc.code
    except (m.SafetyError, OSError, ValueError, subprocess.TimeoutExpired, RuntimeError) as exc:
        # Observation helpers may include client stderr; redact any known
        # in-memory DB credential before emitting diagnostics.
        message = str(exc)
        for key in ('PGPASSWORD', 'MYSQL_PWD'):
            if os.environ.get(key):
                message = message.replace(os.environ[key], '[redacted]')
        print(f'safe-restore.py: NOT VERIFIED: {type(exc).__name__}: {message}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.dont_write_bytecode = True
    sys.exit(main())
