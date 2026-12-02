#!/bin/bash
# 环境恢复（虚拟机重置后，2026-11-30 第 3 次重置）
# 顺序：时区 → PG 重建（从当日快照恢复）→ MySQL 启动+快照恢复 → 双后端（正常参数）→ 隧道 → magpie → Maven 设置
# 不含任何密钥；隧道 proxyauth 只从 $https_proxy 运行时提取，不写文件。
set -e
LOG=~/workspace/campus-buddy/daily-simulation/runs/2026-11-30/recover-20261130-3rd-reset.log
exec > >(tee -a "$LOG") 2>&1
echo "=== recover start $(date) ==="

echo "--- timezone ---"
ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime
echo "Asia/Shanghai" > /etc/timezone 2>/dev/null || echo "note: /etc/timezone not writable, localtime symlink governs date"
date

echo "--- PG rebuild ---"
id pgdemo >/dev/null 2>&1 || useradd -m pgdemo
# 先停上轮脚本中途退出可能残留的 postmaster（否则 rm -rf 后新实例抢不到 5433）
pkill -f "postgres -D /tmp/pgdata2" 2>/dev/null || true
sleep 3
rm -rf /tmp/pgsql /tmp/pgdata2
cp -r ~/workspace/.portable/pgsql /tmp/pgsql
chmod -R a+rX /tmp/pgsql
mkdir -p /tmp/pgrun
chown pgdemo:pgdemo /tmp/pgrun
export PGLIB=/tmp/pgsql/usr/lib/x86_64-linux-gnu:/tmp/pgsql/usr/lib/postgresql/16/lib
export PGBIN=/tmp/pgsql/usr/lib/postgresql/16/bin
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/initdb -D /tmp/pgdata2 -E UTF8 --locale=C.utf8"
cat >> /tmp/pgdata2/postgresql.conf <<'EOF'
port=5433
listen_addresses='127.0.0.1'
unix_socket_directories='/tmp/pgrun'
timezone='Asia/Shanghai'
EOF
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/pg_ctl -D /tmp/pgdata2 -l /tmp/pgdata2.log start"
sleep 3
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h /tmp/pgrun -p 5433 -d postgres -c \"CREATE USER postgres SUPERUSER LOGIN;\""
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/createdb -h 127.0.0.1 -p 5433 -U postgres campus_buddy"
cp ~/workspace/campus-buddy/daily-simulation/runs/2026-11-30/db-before.sql /tmp/db-before.sql
chown pgdemo /tmp/db-before.sql
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -v ON_ERROR_STOP=1 -f /tmp/db-before.sql"
echo "PG counts (expect 23/4/11/0/0):"
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -Atc \"SELECT (SELECT count(*) FROM app_user), (SELECT count(*) FROM activity), (SELECT count(*) FROM participation), (SELECT count(*) FROM invitation), (SELECT count(*) FROM notification);\""
su pgdemo -c "LD_LIBRARY_PATH=$PGLIB $PGBIN/psql -h 127.0.0.1 -p 5433 -U postgres -d campus_buddy -Atc 'SHOW timezone; SELECT now();'"

echo "--- MySQL start + snapshot restore ---"
~/workspace/.portable/mysql-8.0.28/bin/mysqld --defaults-file=/home/hatch/workspace/.portable/mysql-8.0.28/my.cnf --daemonize --user=root
sleep 5
~/workspace/.portable/mysql-8.0.28/bin/mysqladmin --defaults-file=/home/hatch/workspace/.portable/mysql-8.0.28/my.cnf ping
~/workspace/.portable/mysql-8.0.28/bin/mysql -S ~/workspace/.portable/mysql-data/mysql.sock -u root -e "SELECT @@global.time_zone, NOW();"
~/workspace/.portable/mysql-8.0.28/bin/mysql -S ~/workspace/.portable/mysql-data/mysql.sock -u root -e "DROP DATABASE IF EXISTS campus_buddy; CREATE DATABASE campus_buddy CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
~/workspace/.portable/mysql-8.0.28/bin/mysql -S ~/workspace/.portable/mysql-data/mysql.sock -u root campus_buddy < ~/workspace/campus-buddy/daily-simulation/runs/2026-11-30/db-before-mysql.sql
echo "MySQL counts (expect 23/4/11/0/0):"
~/workspace/.portable/mysql-8.0.28/bin/mysql -S ~/workspace/.portable/mysql-data/mysql.sock -u root -e "SELECT (SELECT count(*) FROM campus_buddy.app_user), (SELECT count(*) FROM campus_buddy.activity), (SELECT count(*) FROM campus_buddy.participation), (SELECT count(*) FROM campus_buddy.invitation), (SELECT count(*) FROM campus_buddy.notification);"

echo "--- backends (normal params, current jar) ---"
J=~/workspace/.portable/jdk-17.0.21+9/bin/java
JAR=~/workspace/campus-buddy/backend/target/campus-buddy-1.2.2.jar
md5sum "$JAR"
DB_URL=jdbc:postgresql://127.0.0.1:5433/campus_buddy DB_USER=postgres INVITE_TTL=120 SWEEP_SECONDS=10 PORT=8080 $J -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Duser.timezone=Asia/Shanghai -jar $JAR > ~/workspace/backend.log 2>&1 &
echo "A pid=$!"
NEWPW=$(openssl rand -hex 16)
~/workspace/.portable/mysql-8.0.28/bin/mysql -S ~/workspace/.portable/mysql-data/mysql.sock -u root -e "ALTER USER 'cb_app'@'127.0.0.1' IDENTIFIED BY '$NEWPW'; FLUSH PRIVILEGES;"
DB_URL='jdbc:mysql://127.0.0.1:3306/campus_buddy?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai' DB_USER=cb_app DB_PASSWORD="$NEWPW" DB_DRIVER=com.mysql.cj.jdbc.Driver DB_SCHEMA=classpath:schema-mysql.sql INVITE_TTL=120 SWEEP_SECONDS=10 PORT=8081 $J -Dfile.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Duser.timezone=Asia/Shanghai -jar $JAR > ~/workspace/backend-mysql.log 2>&1 &
echo "B pid=$!"
sleep 25
echo "health A:"; curl -s --max-time 10 http://127.0.0.1:8080/api/health; echo
echo "health B:"; curl -s --max-time 10 http://127.0.0.1:8081/api/health; echo

echo "--- tunnel ---"
PROXY_AUTH=$(python3 -c "import os;u=os.environ['https_proxy'];print(u.split('://',1)[1].split('@')[0])")
ssh -fN -o UserKnownHostsFile=/home/hatch/.ssh/known_hosts -o ProxyCommand="socat - PROXY:hatch-egress-proxy:%h:%p,proxyport=3128,proxyauth=$PROXY_AUTH" -i ~/.ssh/campusbuddy_key993.pem -L 18080:127.0.0.1:8080 azureuser@40.74.66.63 || echo "tunnel ssh exit=$? (may already be running)"
sleep 3
echo "health server via tunnel:"; curl -s --max-time 10 http://127.0.0.1:18080/api/health; echo

echo "--- magpie ---"
bash ~/workspace/magpie/ensure-magpie.sh
sleep 5
curl -s --max-time 10 http://127.0.0.1:3425/v1/models | head -c 300; echo

echo "--- maven settings ---"
bash ~/workspace/campus-buddy/daily-simulation/gen-maven-settings.sh
ls -la /tmp/maven-settings.xml /tmp/egress-truststore.jks

echo "=== recover done $(date) ==="
