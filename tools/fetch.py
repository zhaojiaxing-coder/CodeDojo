"""抓取 codetop 与力扣数据。"""
import json
import random
import time

import requests

HEADERS = {
    "Accept": "application/json, text/plain, */*",
    "Accept-Language": "zh-CN,zh;q=0.9,en;q=0.8,en-GB;q=0.7,en-US;q=0.6",
    "Referer": "https://codetop.cc/home",
    "User-Agent": "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/151.0.0.0 Safari/537.36 Edg/151.0.0.0",
    "Cookie": ("Hm_lvt_27a927196d810bc17f08a3ca40510a2f=1787815288,1787824619; "
               "Hm_lpvt_27a927196d810bc17f08a3ca40510a2f=1787824619; "
               "HMACCOUNT=CF944BA715B3C404"),
}

CODETOP_URL = "https://codetop.cc/api/questions/"
LEETCODE_URL = "https://leetcode.cn/graphql/"


def parse_codetop_page(data: dict) -> list[dict]:
    results = []
    for item in data.get("list", []):
        leetcode = item["leetcode"]
        results.append({
            "slug": leetcode["slug_title"],
            "frontend_id": leetcode["frontend_question_id"],
            "title": leetcode["title"],
            "level": leetcode["level"],
            "frequency": item.get("value", 0),
            "content": leetcode.get("content", ""),
        })
    return results


def parse_leetcode_question(data: dict) -> dict:
    question = data["data"]["question"]
    return {
        "metaData": json.loads(question.get("metaData") or "{}"),
        "exampleTestcases": question.get("exampleTestcases", ""),
        "jsonExampleTestcases": question.get("jsonExampleTestcases", []),
        "content": question.get("translatedContent") or question.get("content", ""),
        "frontend_id": question.get("questionFrontendId"),
        "topicTags": [tag.get("translatedName") or tag["name"] for tag in question.get("topicTags", [])],
        "codeSnippets": question.get("codeSnippets", []),
    }


def fetch_codetop(page: int) -> dict:
    response = requests.get(CODETOP_URL, params={"page": page, "search": "", "ordering": "-frequency"},
                     headers=HEADERS, timeout=30)
    response.raise_for_status()
    return response.json()


def fetch_leetcode(slug: str) -> dict:
    query = """
    query questionData($titleSlug: String!) {
      question(titleSlug: $titleSlug) {
        titleSlug questionFrontendId title translatedTitle difficulty
        content translatedContent exampleTestcases jsonExampleTestcases metaData
        topicTags { name slug translatedName }
        codeSnippets { lang langSlug code }
      }
    }"""
    response = requests.post(LEETCODE_URL, json={"query": query, "variables": {"titleSlug": slug}},
                      headers=HEADERS, timeout=30)
    response.raise_for_status()
    return parse_leetcode_question(response.json())


def rate_limited(fn, min_interval=1.5, retries=3):
    last = [0.0]

    def wrapped(*args, **kwargs):
        for attempt in range(retries):
            wait = min_interval - (time.time() - last[0])
            if wait > 0:
                time.sleep(wait)
            last[0] = time.time()
            try:
                return fn(*args, **kwargs)
            except requests.RequestException:
                if attempt == retries - 1:
                    raise
                time.sleep(2 ** attempt + random.random())
        return None

    return wrapped
