#!/usr/bin/env bash
set -euo pipefail

ROOT=/home/hatch/workspace/campus-buddy
OUT=/tmp/campus-buddy-acceptance-mysql
MYSQL_HOME=/home/hatch/workspace/.portable/mysql-8.0.28
JAVA=/home/hatch/workspace/.portable/jdk-17.0.21+9/bin/java
JAVA_HOME=/home/hatch/workspace/.portable/jdk-17.0.21+9
export JAVA_HOME
export CREDIT_APPEAL_MINUTES="${CREDIT_APPEAL_MINUTES:-2}"
MVN=/home/hatch/workspace/.portable/apache-maven-3.9.16/bin/mvn
JAR="${ACCEPTANCE_JAR:-$ROOT/backend/target/campus-buddy-1.2.0.jar}"
LOG="$OUT/backend.log"
SOCKET="$OUT/mysql.sock"
EVIDENCE_DIR="${ACCEPTANCE_EVIDENCE_DIR:-}"

cd "$ROOT/backend"
if [[ -z "${ACCEPTANCE_JAR:-}" ]]; then
  "$MVN" -o -Dmaven.repo.local="$ROOT/.tmp-maven-repo" -DskipTests package
fi
test -f "$JAR"
BUILD_SHA=$(sha256sum "$JAR" | awk '{print $1}')

if [[ -e "$OUT" ]]; then
  echo "refusing to overwrite an existing acceptance directory"
  exit 1
fi
mkdir -p "$OUT/data" "$OUT/run"
APP_PID=''
RUN_SHA=''
cleanup() {
  if [[ -n "$APP_PID" ]]; then
    kill "$APP_PID" 2>/dev/null || true
    wait "$APP_PID" 2>/dev/null || true
  fi
  if [[ -S "$SOCKET" ]]; then
    "$MYSQL_HOME/bin/mysqladmin" --socket="$SOCKET" -u root shutdown >/dev/null 2>&1 || true
  fi
  if [[ -n "$EVIDENCE_DIR" ]]; then
    mkdir -p "$EVIDENCE_DIR"
    chmod 700 "$EVIDENCE_DIR"
    for artifact in "$OUT"/*.log "$OUT"/*.txt "$OUT"/before.sql "$OUT"/health.json; do
      [[ -f "$artifact" ]] || continue
      if [[ "$artifact" == *.log ]]; then
        python3 "$ROOT/ops/build-out-20261125/acceptance/redact_log.py" <"$artifact" >"$EVIDENCE_DIR/$(basename "$artifact")"
      else
        cp "$artifact" "$EVIDENCE_DIR/"
      fi
    done
    printf '%s\n' "$RUN_SHA" >"$EVIDENCE_DIR/jar.sha256"
  fi
  rm -rf "$OUT"
}
trap cleanup EXIT INT TERM
cat > "$OUT/my.cnf" <<'EOF'
[mysqld]
skip-networking=0
bind-address=127.0.0.1
port=3308
skip-name-resolve
mysqlx=0
socket=/tmp/campus-buddy-acceptance-mysql/mysql.sock
datadir=/tmp/campus-buddy-acceptance-mysql/data
pid-file=/tmp/campus-buddy-acceptance-mysql/mysqld.pid
log-error=/tmp/campus-buddy-acceptance-mysql/mysql.log
default-time-zone=+08:00
character-set-server=utf8mb4
collation-server=utf8mb4_unicode_ci
innodb_buffer_pool_size=64M
innodb_log_file_size=16M
max-allowed-packet=16M
EOF

"$MYSQL_HOME/bin/mysqld" --defaults-file="$OUT/my.cnf" --initialize-insecure --user=root
"$MYSQL_HOME/bin/mysqld" --defaults-file="$OUT/my.cnf" --daemonize --user=root
MYSQL_PID=$(cat "$OUT/mysqld.pid")
MYSQL_LIVENESS=0
for _ in $(seq 1 60); do
  "$MYSQL_HOME/bin/mysqladmin" --socket="$SOCKET" -u root ping >/dev/null 2>&1 && break
  if ! kill -0 "$MYSQL_PID" 2>/dev/null; then MYSQL_LIVENESS=1; break; fi
  sleep 0.5
done
if [[ "$MYSQL_LIVENESS" -ne 0 ]]; then
  cat "$OUT/mysql.log"
  exit 1
fi
"$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -e "SELECT VERSION();"
"$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -e "CREATE DATABASE campus_buddy CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

RUN_JAR="$OUT/$(basename "$JAR")"
cp "$JAR" "$RUN_JAR"
RUN_SHA=$(sha256sum "$RUN_JAR" | awk '{print $1}')
if [[ "$RUN_SHA" != "$BUILD_SHA" ]]; then
  echo "isolated jar copy mismatch: build=$BUILD_SHA run=$RUN_SHA"
  exit 1
fi
echo "acceptance jar sha256: $RUN_SHA"

NEWPW=$(openssl rand -hex 16)
"$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -e \
  "CREATE USER 'cb_app'@'127.0.0.1' IDENTIFIED BY '$NEWPW'; GRANT ALL PRIVILEGES ON campus_buddy.* TO 'cb_app'@'127.0.0.1'; FLUSH PRIVILEGES;"

DB_URL='jdbc:mysql://127.0.0.1:3308/campus_buddy?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai' \
DB_USER=cb_app DB_PASSWORD="$NEWPW" DB_DRIVER=com.mysql.cj.jdbc.Driver \
DB_SCHEMA=classpath:schema-mysql.sql INVITE_TTL=10 SWEEP_SECONDS=2 \
CHECKIN_WINDOW_SECONDS=60 ATTENDANCE_VERIFY_MINUTES=1 \
INVITE_DAY_START_HOUR=0 INVITE_DAY_END_HOUR=24 PORT=8082 \
"$JAVA" -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Duser.timezone=Asia/Shanghai -jar "$RUN_JAR" >"$LOG" 2>&1 &
APP_PID=$!

for _ in $(seq 1 60); do
  curl --noproxy '*' -fsS http://127.0.0.1:8082/api/health >"$OUT/health.json" 2>/dev/null \
    && grep -q '"users":23' "$OUT/health.json" && break
  sleep 0.5
done
kill -0 "$APP_PID" 2>/dev/null || { cat "$LOG"; exit 1; }
test -s "$OUT/health.json" || { cat "$LOG"; exit 1; }
grep -q '"users":23' "$OUT/health.json" || { cat "$LOG"; exit 1; }
cat "$OUT/health.json"; echo
EXPECTED_COUNTS='users 23
activities 4
participations 11
invitations 0
notifications 0
feedback 0'
seed_counts() {
  "$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -N -B -e \
    "SELECT 'users',COUNT(*) FROM campus_buddy.app_user UNION ALL SELECT 'activities',COUNT(*) FROM campus_buddy.activity UNION ALL SELECT 'participations',COUNT(*) FROM campus_buddy.participation UNION ALL SELECT 'invitations',COUNT(*) FROM campus_buddy.invitation UNION ALL SELECT 'notifications',COUNT(*) FROM campus_buddy.notification UNION ALL SELECT 'feedback',COUNT(*) FROM campus_buddy.feedback;" \
    | awk '{print $1, $2}'
}
for _ in $(seq 1 120); do
  seed_counts >"$OUT/baseline-counts.txt"
  [[ "$(cat "$OUT/baseline-counts.txt")" == "$EXPECTED_COUNTS" ]] && break
  sleep 0.5
done
if [[ "$(cat "$OUT/baseline-counts.txt")" != "$EXPECTED_COUNTS" ]]; then
  diff -u <(printf '%s\n' "$EXPECTED_COUNTS") "$OUT/baseline-counts.txt" | tee "$OUT/baseline-mismatch.txt"
  cat "$LOG"
  exit 1
fi

all_counts() {
  "$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -N -B campus_buddy -e \
    "SELECT CONCAT('SELECT ''',table_name,''' AS t, COUNT(*) AS n FROM \`',table_name,'\`;') FROM information_schema.tables WHERE table_schema='campus_buddy' ORDER BY table_name;" \
    | "$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -N -B campus_buddy
}
all_counts >"$OUT/all-before.txt"
"$MYSQL_HOME/bin/mysqldump" --socket="$SOCKET" -u root --single-transaction \
  --no-tablespaces --set-gtid-purged=OFF campus_buddy >"$OUT/before.sql"
echo "snapshot sha256 $(sha256sum "$OUT/before.sql" | cut -d' ' -f1)"

RESULT=0
for suite in ${ACCEPTANCE_SUITES:-test_api test_full_flow test_audit}; do
  [[ "$suite" =~ ^test_[a-z0-9_]+$ ]] || exit 2
  SUITE_STATUS=0
  BASE_URL=http://127.0.0.1:8082 MYSQL_SOCKET="$SOCKET" TZ=Asia/Shanghai \
    "${ACCEPTANCE_PYTHON:-python3}" -u "$ROOT/ops/build-out-20261125/acceptance/$suite.py" 2>&1 \
    | python3 "$ROOT/ops/build-out-20261125/acceptance/redact_log.py" >"$OUT/$suite.log" || SUITE_STATUS=$?
  echo "suite=$suite exit=$SUITE_STATUS"
  grep -E '^(PASS|FAIL|共 |SUMMARY|TOTAL|Traceback|AssertionError)' "$OUT/$suite.log" \
    | sed -E 's/(PASS|FAIL)(.*)/\1\2/; s/("?(token|query_token|reset_credential)"? *: *)[^,} ]+/\1[REDACTED]/g' \
    | cut -c1-240 || true
  [[ "$SUITE_STATUS" -eq 0 ]] || RESULT=1
done

kill "$APP_PID"
wait "$APP_PID" 2>/dev/null || true
APP_PID=''
"$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root -e \
  "DROP DATABASE campus_buddy; CREATE DATABASE campus_buddy CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
"$MYSQL_HOME/bin/mysql" --socket="$SOCKET" -u root campus_buddy <"$OUT/before.sql"
all_counts >"$OUT/all-restored.txt"
diff -u "$OUT/all-before.txt" "$OUT/all-restored.txt"
echo 'restore_all_table_counts=matched'
seed_counts
exit "$RESULT"
