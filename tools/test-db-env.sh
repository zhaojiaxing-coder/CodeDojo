#!/usr/bin/env bash
#
# 用容器跑后端测试（Testcontainers）——让 ./mvnw verify 不再依赖开发机上那个 MySQL。
#
#   tools/test-db-env.sh ./mvnw -B -ntp verify
#   tools/test-db-env.sh ./mvnw -B -ntp test -Dtest=ReAuditDryRunTest
#
# 为什么需要这个脚本：Testcontainers 只认环境变量（不认 -D 系统属性），而 colima 的
# docker socket 不在 /var/run/docker.sock，且 Ryuk 需要把 socket 挂进容器，因此 colima
# 用户必须同时设置下面两个变量，否则会报「Could not find a valid Docker environment」。
#
# 三种情况：
#   1. 已经设置了 DOCKER_HOST            → 原样使用
#   2. colima 在跑（~/.colima/default/docker.sock 存在）→ 自动设置 DOCKER_HOST + socket override
#   3. 本机 /var/run/docker.sock 存在（Docker Desktop）→ 无需设置
#
# 不想用容器也可以直接绕过：给 CODEDOJO_TEST_DB_URL 指向一个现成的库，
# 测试会跳过 Testcontainers（见 src/test/java/com/codedojo/support/TestDatabaseInitializer.java）。
set -euo pipefail

log() { printf '[test-db-env] %s\n' "$*" >&2; }

if [ "$#" -eq 0 ]; then
  log "用法: tools/test-db-env.sh <命令> [参数...]（例如：tools/test-db-env.sh ./mvnw -B -ntp verify）"
  exit 2
fi

if [ -n "${CODEDOJO_TEST_DB_URL:-}" ]; then
  log "检测到 CODEDOJO_TEST_DB_URL，测试将使用该库，不启动容器"
elif [ -z "${DOCKER_HOST:-}" ]; then
  colima_sock="${HOME}/.colima/default/docker.sock"
  if [ -S "$colima_sock" ]; then
    export DOCKER_HOST="unix://${colima_sock}"
    # Ryuk 需要把 docker socket 挂进容器；colima 的宿主路径在 VM 内不存在，必须覆盖
    export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="/var/run/docker.sock"
    log "使用 colima：DOCKER_HOST=${DOCKER_HOST}"
  elif [ -S /var/run/docker.sock ]; then
    log "使用本机 docker daemon（/var/run/docker.sock）"
  else
    log "找不到容器运行时。请先启动 colima 或 Docker Desktop，"
    log "或设置 CODEDOJO_TEST_DB_URL 指向一个现成的 MySQL。"
    exit 1
  fi
fi

exec "$@"
