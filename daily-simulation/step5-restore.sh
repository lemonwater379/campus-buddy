#!/bin/bash
# 第 5 步：用当日快照恢复本地双库 + 服务器库（2026-11-30）
# 本地：PG dropdb+createdb+psql；MySQL DROP/CREATE+mysql。服务器：停服 → DROP/CREATE → psql 恢复 → 启服 → 验健康与 demo01 登录。
# 绝不用 /demo/reset。日志：runs/2026-11-30/restore-20261130.log
set -e
LOG=~/workspace/campus-buddy/daily-simulation/runs/2026-11-30/restore-20261130.log
exec > >(tee -a "$LOG") 2>&1
echo "=== step5 restore start $(date) ==="
RUN=~/workspace/campus-buddy/daily-simulation/runs/2026-11-30
export PGLIB=/tmp/pgsql/usr/lib/x86_64-linux-gnu:/tmp/pgsql/usr/lib/postgresql/16/lib
export PGBIN=/tmp/pgsql/usr/lib/postgresql/16/bin
MYSQL=~/workspace/.portable/mysql-8.0.28/bin/mysql
MSOCK="-S $HOME/workspace/.portable/mysql-data/mysql.sock -u root"

echo "--- stop host backends ---"
for PORT in 8080 8081; do
  PID=$(ss -tlnp 2>/dev/null | grep ":$PORT " | grep -o 'pid=[0-9]*' | cut -d= -f2 | head -1)
  if [ -n "$PID" ]; then echo "kill $PORT pid=$PID"; kill $PID; else echo "$PORT no pid"; fi
done
sleep 5

echo "--- restore local PG from db-before.sql ---"
cp "$RUN/db-before.sql" /tmp/db-before-restore.sql
chown pgdemo /tmp/db-before-restore.sql
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/dropdb -h 127.0.0.1 -p 5433 -U postgres --if-exists campus_buddy"
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/createdb -h 127.0.0.1 -p 5433 -U postgres campus_buddy"
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -v ON_ERROR_STOP=1 -q -f /tmp/db-before-restore.sql"
echo "PG counts (expect 23/4/11/0/0/0):"
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -Atc \"SELECT (SELECT count(*) FROM app_user), (SELECT count(*) FROM activity), (SELECT count(*) FROM participation), (SELECT count(*) FROM invitation), (SELECT count(*) FROM notification), (SELECT count(*) FROM feedback);\""
echo "PG invariants (expect all 0):"
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -Atc \"SELECT (SELECT count(*) FROM (SELECT activity_id FROM participation WHERE status='FORMAL' GROUP BY activity_id HAVING count(*) > (SELECT capacity FROM activity a WHERE a.id=participation.activity_id)) s), (SELECT count(*) FROM (SELECT user_id, activity_id FROM participation GROUP BY 1,2 HAVING count(*)>1) s), (SELECT count(*) FROM participation p LEFT JOIN app_user u ON u.id=p.user_id WHERE u.id IS NULL), (SELECT count(*) FROM participation p LEFT JOIN activity a ON a.id=p.activity_id WHERE a.id IS NULL);\""

echo "--- restore local MySQL from db-before-mysql.sql ---"
$MYSQL $MSOCK -e "DROP DATABASE IF EXISTS campus_buddy; CREATE DATABASE campus_buddy CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
$MYSQL $MSOCK campus_buddy < "$RUN/db-before-mysql.sql"
echo "MySQL counts (expect 23/4/11/0/0/0):"
$MYSQL $MSOCK -e "SELECT (SELECT count(*) FROM campus_buddy.app_user), (SELECT count(*) FROM campus_buddy.activity), (SELECT count(*) FROM campus_buddy.participation), (SELECT count(*) FROM campus_buddy.invitation), (SELECT count(*) FROM campus_buddy.notification), (SELECT count(*) FROM campus_buddy.feedback);"
echo "MySQL invariants (expect all 0):"
$MYSQL $MSOCK -e "SELECT (SELECT count(*) FROM (SELECT activity_id FROM campus_buddy.participation WHERE status='FORMAL' GROUP BY activity_id HAVING count(*) > (SELECT capacity FROM campus_buddy.activity a WHERE a.id=participation.activity_id)) s), (SELECT count(*) FROM (SELECT user_id, activity_id FROM campus_buddy.participation GROUP BY 1,2 HAVING count(*)>1) s), (SELECT count(*) FROM campus_buddy.participation p LEFT JOIN campus_buddy.app_user u ON u.id=p.user_id WHERE u.id IS NULL), (SELECT count(*) FROM campus_buddy.participation p LEFT JOIN campus_buddy.activity a ON a.id=p.activity_id WHERE a.id IS NULL);"

echo "--- restart host backends (normal params, final jar) ---"
J=~/workspace/.portable/jdk-17.0.21+9/bin/java
JAR=~/workspace/campus-buddy/backend/target/campus-buddy-1.2.2.jar
md5sum "$JAR"
DB_URL=jdbc:postgresql://127.0.0.1:5433/campus_buddy DB_USER=postgres INVITE_TTL=120 SWEEP_SECONDS=10 PORT=8080 $J -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Duser.timezone=Asia/Shanghai -jar $JAR > ~/workspace/backend.log 2>&1 &
echo "A pid=$!"
NEWPW=$(openssl rand -hex 16)
$MYSQL $MSOCK -e "ALTER USER 'cb_app'@'127.0.0.1' IDENTIFIED BY '$NEWPW'; FLUSH PRIVILEGES;"
DB_URL='jdbc:mysql://127.0.0.1:3306/campus_buddy?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai' DB_USER=cb_app DB_PASSWORD="$NEWPW" DB_DRIVER=com.mysql.cj.jdbc.Driver DB_SCHEMA=classpath:schema-mysql.sql INVITE_TTL=120 SWEEP_SECONDS=10 PORT=8081 $J -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Duser.timezone=Asia/Shanghai -jar $JAR > ~/workspace/backend-mysql.log 2>&1 &
echo "B pid=$!"
sleep 25
echo "health A:"; curl -s --max-time 10 http://127.0.0.1:8080/api/health; echo
echo "health B:"; curl -s --max-time 10 http://127.0.0.1:8081/api/health; echo

echo "--- restore server DB ---"
bash ~/workspace/scripts/azure-ssh.sh "sudo systemctl stop campus-buddy; sudo -u postgres dropdb --if-exists campus_buddy; sudo -u postgres createdb campus_buddy; sudo -u postgres psql -q -v ON_ERROR_STOP=1 campus_buddy < /home/azureuser/snapshots/db-before-2026-11-30.sql; sudo systemctl start campus-buddy; sleep 3; sudo systemctl is-active campus-buddy"
sleep 15
echo "server counts via DB (expect 24/5/14/0/14/0):"
bash ~/workspace/scripts/azure-ssh.sh "sudo -u postgres psql campus_buddy -Atc \"SELECT (SELECT count(*) FROM app_user), (SELECT count(*) FROM activity), (SELECT count(*) FROM participation), (SELECT count(*) FROM invitation), (SELECT count(*) FROM notification), (SELECT count(*) FROM feedback);\""
echo "server health via tunnel:"
curl -s --max-time 10 http://127.0.0.1:18080/api/health; echo
echo "demo01 login via tunnel:"
curl -s --max-time 10 -X POST http://127.0.0.1:18080/api/v1/login -H 'Content-Type: application/json' -d '{"account":"demo01","password":"Dazi@2026!"}' | head -c 300; echo

echo "=== step5 restore done $(date) ==="
