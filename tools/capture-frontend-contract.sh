#!/usr/bin/env bash
# 抓取后端真实契约响应，作为前端契约测试的 fixture。
#
# 为什么要有它：前端历史上的三个契约错位（Verdict 缺 'OK'、RunResult 幻影字段、
# SubmissionVO 三份手抄）全部是「前端以为自己收到什么」和「后端实际发了什么」不一致造成的，
# 而当时的单测只断言「我拼出了什么 URL/body」，一个都没抓到。
# 用真实抓包当 fixture，前端一旦理解错字段，测试就会红。
#
# 用法：后端在本机 8080 跑起来后执行 ./tools/capture-frontend-contract.sh
set -euo pipefail

API="http://localhost:8080/api"
OUT_DIR="$(cd "$(dirname "$0")/.." && pwd)/frontend/src/test/fixtures"
USER_NAME="contract_probe"
USER_PASS="Probe#20260910"
SLUG="longest-substring-without-repeating-characters"

mkdir -p "$OUT_DIR"

say() { printf '\033[36m▶ %s\033[0m\n' "$1"; }

# ---------- 登录（已存在则直接登录） ----------
say "auth"
REG=$(curl -s -X POST "$API/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$USER_NAME\",\"password\":\"$USER_PASS\"}" || true)
TOKEN=$(printf '%s' "$REG" | python3 -c 'import sys,json;d=json.load(sys.stdin);print((d.get("data") or {}).get("token",""))' 2>/dev/null || true)
if [ -z "$TOKEN" ]; then
  LOGIN=$(curl -s -X POST "$API/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$USER_NAME\",\"password\":\"$USER_PASS\"}")
  TOKEN=$(printf '%s' "$LOGIN" | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"]["token"])')
fi
AUTH="Authorization: Bearer $TOKEN"
JSON='Content-Type: application/json'

grab() { # grab <文件名> <curl 参数...>
  local name="$1"; shift
  curl -s "$@" | python3 -m json.tool --indent 2 --no-ensure-ascii > "$OUT_DIR/$name.json"
  printf '  %-28s %s bytes\n' "$name.json" "$(wc -c < "$OUT_DIR/$name.json" | tr -d ' ')"
}

say "只读接口"
grab questions-list   "$API/questions?page=1&size=3" -H "$AUTH"
grab question-detail  "$API/questions/$SLUG" -H "$AUTH"
grab question-neighbors "$API/questions/$SLUG/neighbors" -H "$AUTH"
grab question-draft   "$API/questions/$SLUG/draft?language=java" -H "$AUTH"
grab tags             "$API/tags" -H "$AUTH"
grab stats            "$API/stats" -H "$AUTH"
grab favorites        "$API/favorites" -H "$AUTH"
grab lists            "$API/lists" -H "$AUTH"
grab languages        "$API/languages" -H "$AUTH"

say "运行：单输入跑通（后端返回 OK 而非 AC）"
grab run-single-ok "$API/questions/$SLUG/run" -H "$AUTH" -H "$JSON" \
  -d '{"code":"import java.util.*;\npublic class Main{public static void main(String[] a){Scanner s=new Scanner(System.in);System.out.println(s.nextLine().length());}}","language":"java","mode":"single","input":"abcabcbb"}'

say "运行：单输入编译错误（CE 文本在 stderr 里）"
grab run-single-ce "$API/questions/$SLUG/run" -H "$AUTH" -H "$JSON" \
  -d '{"code":"public class Main{ this is not java }","language":"java","mode":"single","input":"abc"}'

say "运行：官方示例模式"
grab run-official "$API/questions/$SLUG/run" -H "$AUTH" -H "$JSON" \
  -d '{"code":"import java.util.*;\npublic class Main{public static void main(String[] a){Scanner s=new Scanner(System.in);System.out.println(s.nextLine().length());}}","language":"java","mode":"official"}'

say "运行：官方模式编译错误（验证 stderr 是否下发）"
grab run-official-ce "$API/questions/$SLUG/run" -H "$AUTH" -H "$JSON" \
  -d '{"code":"public class Main{ this is not java }","language":"java","mode":"official"}'

say "提交 + 轮询到终态"
SUB_ID=$(curl -s -X POST "$API/questions/$SLUG/submit" -H "$AUTH" -H "$JSON" \
  -d '{"code":"import java.util.*;\npublic class Main{public static void main(String[] a){Scanner s=new Scanner(System.in);System.out.println(s.nextLine().length());}}","language":"java"}' \
  | python3 -c 'import sys,json;print(json.load(sys.stdin)["data"])')
echo "  submission id = $SUB_ID"
for _ in $(seq 1 60); do
  curl -s "$API/submissions/$SUB_ID" -H "$AUTH" > "$OUT_DIR/submission-detail.json.tmp"
  STATUS=$(python3 -c 'import json;print(json.load(open("'"$OUT_DIR"'/submission-detail.json.tmp"))["data"]["status"])')
  [ "$STATUS" = "done" ] && break
  sleep 0.5
done
python3 -m json.tool --indent 2 --no-ensure-ascii < "$OUT_DIR/submission-detail.json.tmp" > "$OUT_DIR/submission-detail.json"
rm -f "$OUT_DIR/submission-detail.json.tmp"
printf '  %-28s status=%s\n' submission-detail.json "$STATUS"

grab submissions-by-question "$API/questions/$SLUG/submissions" -H "$AUTH"
grab submissions-all  "$API/submissions" -H "$AUTH"

say "错误形状（401 / 不存在）"
curl -s "$API/questions" | python3 -m json.tool --indent 2 --no-ensure-ascii > "$OUT_DIR/error-401.json" 2>/dev/null || echo '{}' > "$OUT_DIR/error-401.json"
curl -s "$API/questions/not-a-real-slug" -H "$AUTH" | python3 -m json.tool --indent 2 --no-ensure-ascii > "$OUT_DIR/error-404.json" 2>/dev/null || echo '{}' > "$OUT_DIR/error-404.json"
printf '  %-28s ok\n' error-401.json error-404.json

say "完成 → $OUT_DIR"
