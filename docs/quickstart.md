# 快速开始：从空库到一次 AC/WA

目标：在一台开发机上用 **本地模式** 跑通「建一道自编题 → 提交代码 → 看到 AC 与 WA」。所有命令与接口都来自仓库真实配置；需要联网的导入步骤单独标注。

> 只想先看界面：完成 Step 1–2 后打开 <http://localhost:8080/doc.html> 即可看到接口文档；前端另见 Step 7。

## 前置条件

- JDK 17+
- MySQL 8（本地模式只需要这一个中间件，不需要 Kafka / Redis）
- `curl` 与 `python3`（用于构造 JSON 与解析响应）
- Node 20+ / pnpm 9（可选，只有跑前端时需要）

## 本地模式与部署模式的区别

| 项 | 本地模式（`local`，默认） | 部署模式（`deploy`） |
| --- | --- | --- |
| 中间件 | 只需 MySQL；Kafka 与 Redis 自动排除 | MySQL + Kafka + Redis + Prometheus / Grafana |
| 提交处理 | 应用内 2 线程判题池（异步，保持与部署模式一致的接口） | Kafka `judge-jobs` + 2 个并发消费者 |
| JWT | `application-local.yaml` 提供固定开发密钥 | `JWT_SECRET` 必填且 ≥ 32 字节，否则拒绝启动 |
| 启动方式 | `./mvnw spring-boot:run` | `docker compose -f docker-compose.deploy.yml up -d` + `SPRING_PROFILES_ACTIVE=deploy` |
| 适用场景 | 开发、验证、单机刷题 | 可信内网或单机部署；**不得公网暴露** |

两种模式对外接口一致；本地模式只是把「队列 + 消费者」换成了进程内线程池。

## Step 1：准备 MySQL

```bash
mysql -uroot -e "CREATE DATABASE IF NOT EXISTS codedojo DEFAULT CHARACTER SET utf8mb4;"
```

表结构由 Flyway 在应用启动时执行 `src/main/resources/db/migration/V1__baseline.sql` 创建，不需要手工建表。

用 Docker 的 MySQL（映射到 3307，root / root）：

```bash
docker compose -f docker-compose.local.yml up -d
export CODEDOJO_DB_PORT=3307
export CODEDOJO_DB_PASSWORD=root
```

后面的 `mysql -uroot codedojo` 默认连本机 3306；如果用的是 Docker MySQL，把命令换成：

```bash
mysql -h127.0.0.1 -P3307 -uroot -proot codedojo
```

## Step 2：启动后端

```bash
cd CodeDojo
./mvnw spring-boot:run
```

成功判据（任选其一确认）：

```bash
curl -s http://localhost:8080/actuator/health
# 预期输出包含 {"status":"UP"}

curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/doc.html
# 预期 200
```

启动日志里应出现 `Started CodeDojoApplication`。数据源可用 `CODEDOJO_DB_HOST` / `CODEDOJO_DB_PORT` / `CODEDOJO_DB_NAME` / `CODEDOJO_DB_USERNAME` / `CODEDOJO_DB_PASSWORD` 覆盖。

## Step 3：造一道自编题

后端在提交前会检查两件事：`question.convert_status = 'ok'`，以及至少一条**可信用例**（`enabled=1` 且 `source='official'` 或 `confidence ∈ {consensus, approved}`，定义见 `JudgeCaseService.trustedCases`）。

正式题库由 `tools/import.py` 导入；下面这段 SQL 直接按真实表结构写一条，写入方式与 `tools/store.py` 一致，用于本地快速验证：

```bash
mysql -uroot codedojo <<'SQL'
INSERT INTO question (slug, title, content_html, difficulty, input_format, output_format, convert_status)
VALUES ('hello-sum', '两数之和（自编题）',
        '<p>输入两个整数，输出它们的和。</p>',
        1, '两个整数，空格分隔', '一个整数', 'ok')
ON DUPLICATE KEY UPDATE title = VALUES(title), convert_status = 'ok';

DELETE FROM judge_case WHERE question_id IN (SELECT id FROM question WHERE slug = 'hello-sum');

INSERT INTO judge_case (question_id, input_text, expected_output, source, confidence, enabled)
SELECT id, '1 2', '3', 'official', 'official', 1
FROM question WHERE slug = 'hello-sum';
SQL
```

检查造题结果：

```bash
mysql -uroot codedojo -e "
SELECT q.slug, q.convert_status, COUNT(c.id) AS trusted_cases
FROM question q
LEFT JOIN judge_case c ON c.question_id = q.id
  AND c.enabled = 1
  AND (c.source = 'official' OR c.confidence IN ('consensus', 'approved'))
WHERE q.slug = 'hello-sum'
GROUP BY q.slug, q.convert_status;"
```

预期：`convert_status = ok`，`trusted_cases = 1`。

> 输出比较会去掉每行行尾空白与末尾空行（`OutputNormalizer`），所以期望输出写 `3` 或 `3\n` 都可以。

## Step 4：注册并拿到 Token

```bash
curl -s -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","email":"alice@example.com","password":"secret123"}'
```

响应形如：

```json
{"code":0,"data":{"token":"...","id":1,"username":"alice","email":"alice@example.com","role":"USER"},"message":"ok"}
```

已注册过就改用登录，并把 token 存进环境变量：

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"secret123"}' \
  | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
```

后续请求都要带 `Authorization: Bearer $TOKEN`。Token 有效期由 `jwt.expiration-ms` 控制（默认 24 小时）。

## Step 5：提交一次 AC

写代码并用 `python3` 生成合法 JSON，避免手写转义：

```bash
cat > /tmp/hello-sum-ac.java <<'JAVA'
import java.util.*;
public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        int a = sc.nextInt();
        int b = sc.nextInt();
        System.out.println(a + b);
    }
}
JAVA

python3 - <<'PY'
import json
code = open('/tmp/hello-sum-ac.java', encoding='utf-8').read()
open('/tmp/hello-sum-ac.json', 'w', encoding='utf-8').write(
    json.dumps({"code": code, "language": "java"}, ensure_ascii=False)
)
PY

SUBMISSION_ID=$(curl -s -X POST "http://localhost:8080/api/questions/hello-sum/submit" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  --data-binary @/tmp/hello-sum-ac.json \
  | python3 -c "import sys,json;print(json.load(sys.stdin)['data'])")

echo "submission id: $SUBMISSION_ID"
```

轮询结果（本地模式是异步判题，通常 1–3 秒内完成）：

```bash
for i in $(seq 1 30); do
  RESP=$(curl -s -H "Authorization: Bearer $TOKEN" \
    "http://localhost:8080/api/submissions/$SUBMISSION_ID")
  echo "$RESP" | python3 -c "import sys,json;d=json.load(sys.stdin)['data'];print(d['status'], d.get('verdict'), d.get('passedCount'), '/', d.get('totalCount'))"
  STATUS=$(echo "$RESP" | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['status'])")
  [ "$STATUS" = "done" ] && break
  sleep 1
done
```

成功判据：

```text
done AC 1 / 1
```

即 `status=done`、`verdict=AC`、`passedCount=totalCount=1`。

## Step 6：复现一次 WA

把输出改成减法：

```bash
sed 's/a + b/a - b/' /tmp/hello-sum-ac.java > /tmp/hello-sum-wa.java

python3 - <<'PY'
import json
code = open('/tmp/hello-sum-wa.java', encoding='utf-8').read()
open('/tmp/hello-sum-wa.json', 'w', encoding='utf-8').write(
    json.dumps({"code": code, "language": "java"}, ensure_ascii=False)
)
PY

WA_ID=$(curl -s -X POST "http://localhost:8080/api/questions/hello-sum/submit" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  --data-binary @/tmp/hello-sum-wa.json \
  | python3 -c "import sys,json;print(json.load(sys.stdin)['data'])")

curl -s -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/submissions/$WA_ID" | python3 -m json.tool
```

成功判据：`status=done`、`verdict=WA`，且响应里的 `failedCase` 给出首个失败用例：

```json
{
  "input": "1 2",
  "expected": "3",
  "verdict": "WA",
  "actualOutput": "-1"
}
```

`failedCase` 的字段定义见 `SubmissionResultVO`（`input` / `expected` / `verdict` / `actualOutput` / `timeMs`）。

## Step 7：打开前端

```bash
cd frontend
pnpm install
pnpm dev        # http://localhost:5173，/api 自动代理到 8080
```

用 `alice / secret123` 登录，在题库里打开 `hello-sum`，写代码提交。页面上应看到 AC 或 WA，与 Step 5/6 的结果一致。

## 故障排查

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| HTTP 401 | 没带 `Authorization: Bearer` 或 token 过期 | 重新登录 |
| HTTP 400：题目转换校验未通过 | `question.convert_status != 'ok'` | 重跑 Step 3 的 SQL，或走导入 / 重审流程 |
| HTTP 400：题目暂无可用测试用例 | 没有 `enabled=1` 且官方 / 共识 / 审核通过的用例 | 补 `judge_case`，确认 `source` / `confidence` |
| `verdict=TLE` | 单用例超时默认 2 s | 优化算法；超时上界定义见 README |
| `verdict=CE` | 编译失败 | 看 `compileError` 字段 |
| `verdict=RE` | 运行期异常 | 看 `failedCase.actualOutput` / 服务端日志 |
| 连不上 MySQL | 端口或密码不对 | Docker 场景确认 3307 + root，或设置 `CODEDOJO_DB_*` |
| 题库为空 | 空库不会自带题目 | 执行 Step 3，或用下面的导入管线 |

## 可选：用导入管线灌真实题库

需要网络。先安装工具依赖，再导入（数字是题目数量）：

```bash
tools/.venv/bin/pip install -r tools/requirements.txt
tools/.venv/bin/python tools/import.py 10
```

导入后的题目是否可提交，取决于其 `convert_status` 与可信用例；未通过转换校验的题目会返回上面的 `题目转换校验未通过`。不配置 `LLM_API_KEY` 时只跳过 AI 用例生成，不影响已有用例判题。

## 部署模式（简版）

```bash
docker compose -f docker-compose.deploy.yml up -d
export CODEDOJO_DB_PASSWORD="<数据库密码>"
export JWT_SECRET="$(openssl rand -base64 48)"
SPRING_PROFILES_ACTIVE=deploy ./mvnw spring-boot:run
```

与本地模式的区别：提交走 Kafka，`/actuator/health` 正常的同时还应看到 2 个消费者在消费 `judge-jobs`。**不要暴露到公网**——判题没有容器或网络隔离，详见 [SECURITY.md](../SECURITY.md)。
