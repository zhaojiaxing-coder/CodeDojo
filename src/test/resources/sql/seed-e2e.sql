-- 端到端手工验证的种子数据（跑在 codedojo_test 这类临时 schema 上，不要灌进有真实数据的库）。
--
-- 为什么需要它：集成测试各自建自己的数据且不留残余，手工走「注册 → 选题 → 运行 → 提交 →
-- 看结果」时库里是空的，什么都点不动。
--
-- **字符集两件事必须同时满足，否则中文会变成乱码**（本轮实测踩过：标题渲染成
-- `E2E ä¸šæ•°ä¹‹å'OE`）：
--   1. 目标库本身是 utf8mb4。MySQL 8.4 里 `CHARACTER SET utf8` 等于 utf8mb3，建库要用
--      `CREATE DATABASE codedojo_test DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;`
--   2. 连接字符集是 utf8mb4。`mysql < 本文件` 若不声明，UTF-8 字节会被按 latin1 二次编码写进去。
--      下面这句让脚本自带声明，不依赖调用方的默认值。
SET NAMES utf8mb4;
--
-- 故意埋了一条**期望值对不上**的隐藏用例（99102）：正确解会在它上面 WA，于是提交详情里
-- 会出现一条「失败用例」——它同时就是「隐藏用例的 input/expected 有没有泄露给提交者」的探针。

INSERT INTO question (id, frontend_id, slug, title, content_html, difficulty, frequency,
                      input_format, output_format, main_template, convert_status)
VALUES (99001, '99001', 'e2e-sum-two', 'E2E 两数之和',
        '<p>输入两个整数，输出它们的和。</p>', 1, 0,
        '一行，两个整数 a 与 b', '一行，一个整数',
        'import java.util.Scanner;\n\npublic class Main {\n    public static void main(String[] args) {\n        Scanner sc = new Scanner(System.in);\n        int a = sc.nextInt();\n        int b = sc.nextInt();\n        System.out.println(a + b);\n    }\n}\n',
        'ok')
ON DUPLICATE KEY UPDATE title = VALUES(title);

INSERT INTO judge_case (id, question_id, input_text, expected_output, source, confidence, enabled)
VALUES (99101, 99001, '1 2', '3', 'official', 'official', 1),
       -- 期望值故意写成 109（真实和是 108）：正确解也会在这一条上 WA，
       -- 用来制造一条「失败用例」，检验它的内容会不会被下发
       (99102, 99001, '9 99', '109', 'ai', 'consensus', 1)
ON DUPLICATE KEY UPDATE expected_output = VALUES(expected_output);
