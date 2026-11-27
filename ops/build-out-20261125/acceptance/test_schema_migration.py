from pathlib import Path
import os
import subprocess

from http_contract import check

ROOT = Path(__file__).resolve().parents[3]
MYSQL = '/home/hatch/workspace/.portable/mysql-8.0.28/bin/'
DATABASE = 'campus_acceptance_migration'


def mysql(statement=None, source=None):
    command = [MYSQL + 'mysql', '--socket=' + os.environ['MYSQL_SOCKET'], '-u', 'root', '-N', '-B']
    if statement and statement.startswith(('CREATE DATABASE', 'DROP DATABASE')):
        command += ['-e', statement]
    else:
        command += [DATABASE]
        if statement:
            command += ['-e', statement]
    return subprocess.run(command, input=source, text=True, capture_output=True, check=True).stdout.strip()


def main():
    mysql('CREATE DATABASE ' + DATABASE)
    try:
        mysql(source=(ROOT / 'backend/src/main/resources/schema-mysql.sql').read_text())
        snapshot = subprocess.run([MYSQL + 'mysqldump', '--socket=' + os.environ['MYSQL_SOCKET'],
            '-u', 'root', '--no-tablespaces', '--set-gtid-purged=OFF', DATABASE],
            capture_output=True, text=True, check=True).stdout
        snapshot_path = Path('/tmp/campus-buildout-migration-before.sql')
        snapshot_path.write_text(snapshot)
        mysql('ALTER TABLE notification DROP COLUMN retry_count,DROP COLUMN next_retry_at,'
              'DROP COLUMN available_at,DROP COLUMN decision_id,DROP COLUMN attendance_revision_id')
        migration = (ROOT / 'ops/build-out-20261125/migrations/002-outbox-reliability-mysql.sql').read_text()
        mysql(source=migration)
        mysql(source=migration)
        check('MySQL 存量 schema 迁移连续执行两次保持幂等', mysql(
            "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
            "AND table_name='notification' AND column_name IN "
            "('retry_count','next_retry_at','available_at','decision_id','attendance_revision_id')") == '5')
        mysql('DROP DATABASE ' + DATABASE)
        mysql('CREATE DATABASE ' + DATABASE)
        mysql(source=snapshot)
        queries = mysql("SELECT CONCAT('SELECT COUNT(*) FROM `',table_name,'`;') FROM information_schema.tables "
                        "WHERE table_schema=DATABASE() ORDER BY table_name")
        counts = mysql(source=queries).splitlines()
        check('迁移探针恢复原快照后所有表计数一致', bool(counts) and all(count == '0' for count in counts))
        print('SUMMARY schema migration passed')
    finally:
        mysql('DROP DATABASE IF EXISTS ' + DATABASE)


if __name__ == '__main__':
    main()
