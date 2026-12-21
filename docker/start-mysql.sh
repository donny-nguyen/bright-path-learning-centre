#!/usr/bin/env bash
# Starts a throwaway MySQL 8 for Bright Path on port 3307 (so it never collides with a MySQL on 3306).
# Binary logging is off: MySQL refuses CREATE TRIGGER without SUPER when it is on (see README).
# Creates the `brightpath` database for the app and `brightpath_test` for the tests.
set -euo pipefail
cd "$(dirname "$0")"
docker run -d --name bright-path-mysql -p 3307:3306 \
  -e MYSQL_ROOT_PASSWORD=brightpath -e MYSQL_DATABASE=brightpath \
  -e MYSQL_USER=brightpath -e MYSQL_PASSWORD=brightpath \
  -v "$PWD/init.sql:/docker-entrypoint-initdb.d/init.sql:ro" \
  mysql:8.0 --default-time-zone=+00:00 --skip-log-bin
echo -n "waiting for MySQL"
until docker exec bright-path-mysql mysqladmin ping -h 127.0.0.1 -pbrightpath --silent 2>/dev/null; do echo -n .; sleep 2; done
echo " ready on localhost:3307"
