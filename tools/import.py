"""一次性导入入口：抓 codetop Top N + 力扣详情 → 转换 → 写 MySQL。"""
import json
import os
import re
import sys

import fetch
import llm
import parse
import store
import convert

CHECKPOINT = os.path.join(os.path.dirname(__file__), "checkpoint.json")


def clean_title(title: str) -> str:
    """去掉标题里的【补充题】【原创题】等【】前缀，保留题目原名。"""
    return re.sub(r"^【[^】]*】\s*", "", title or "").strip()


def load_checkpoint() -> dict:
    if os.path.exists(CHECKPOINT):
        with open(CHECKPOINT, "r", encoding="utf-8") as file:
            return json.load(file)
    return {}


def save_checkpoint(state: dict):
    with open(CHECKPOINT, "w", encoding="utf-8") as file:
        json.dump(state, file, ensure_ascii=False, indent=2)


def main(top: int = 300):
    conn = store.connect()
    state = load_checkpoint()
    done = set(state.get("done", []))
    imported = 0

    try:
        page = 1
        while imported < top:
            data = fetch.fetch_codetop(page)
            items = fetch.parse_codetop_page(data)
            if not items:
                break
            for item in items:
                if imported >= top:
                    break
                if item["slug"] in done:
                    continue
                try:
                    import_one(conn, item)
                    done.add(item["slug"])
                    imported += 1
                    save_checkpoint({"done": sorted(done)})
                    print(f"[{imported}/{top}] {item['slug']}")
                except Exception as e:
                    print(f"FAILED {item['slug']}: {e}", file=sys.stderr)
            page += 1
    finally:
        conn.close()
    print(f"done: {imported} questions imported")


def import_one(conn, item):
    leetcode = fetch.fetch_leetcode(item["slug"])
    metadata = leetcode["metaData"]
    types = parse.param_types(metadata)
    input_format = convert.input_format(types)
    output_format = "按题目要求输出。"
    template = convert.main_template(types)

    # 补充题/原创题等文字题号：优先用力扣真实数字题号，没有则不显示题号；
    # 剑指 Offer/面试题 等合法系列题号保留
    raw_id = str(item.get("frontend_id") or "")
    if "补充" in raw_id or "原创" in raw_id:
        real_id = str(leetcode.get("frontend_id") or "")
        frontend_id = real_id if real_id.isdigit() else None
    else:
        frontend_id = raw_id

    question_id = store.upsert_question(conn, {
        "slug": item["slug"],
        "frontend_id": frontend_id,
        "title": clean_title(item["title"]),
        "content_html": item.get("content", ""),
        "difficulty": item.get("level"),
        "frequency": item.get("frequency", 0),
        "input_format": input_format,
        "output_format": output_format,
        "main_template": template,
    })

    # 官方示例（输入→输出），示例值转成 ACM stdin
    primary = types[0] if len(types) == 1 else None
    official_cases = []
    for in_text, expected in parse.official_examples(leetcode.get("content", "")):
        stdin = convert.example_to_stdin(in_text, primary)
        store.insert_judge_case(conn, question_id, stdin, expected, "official", "official")
        official_cases.append((stdin, expected))

    # 转换回放校验（结构性）：官方示例已成功转成 ACM stdin 即视为转换通过；
    # 无官方示例视为空转通过；模板为空且存在官方示例时标记待修复。
    # 深度模板校验由 Java 侧 re-audit 兜底。
    if official_cases and not (template or "").strip():
        store.set_convert_status(conn, question_id, "待修复")
    else:
        store.set_convert_status(conn, question_id, "ok")

    # AI 补充用例（可选，需 LLM key；参考解验证 + 暴力/优化共识，宁可少不能多）
    try:
        import aicases
        ai_case_count = aicases.generate_ai_cases(conn, question_id, item["slug"], types, official_cases)
        if ai_case_count:
            print(f"  +{ai_case_count} AI cases")
    except Exception as e:
        print(f"AI cases skipped for {item['slug']}: {e}", file=sys.stderr)

    # 标签
    for tag in leetcode.get("topicTags", []):
        store.insert_tag(conn, question_id, tag)

    # AI 边界输入 + 参考解（可选，未配 LLM 则跳过）
    for ai_input in llm.generate_inputs(item["slug"], types):
        store.insert_judge_case(conn, question_id, ai_input, None, "ai", "single")
    solutions = llm.generate_solutions(item["slug"])
    for kind, code in solutions.items():
        store.insert_reference_solution(conn, question_id, kind, code)


if __name__ == "__main__":
    top = int(sys.argv[1]) if len(sys.argv) > 1 else 300
    main(top)
