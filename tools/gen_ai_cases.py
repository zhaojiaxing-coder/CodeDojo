"""为无示例的 5 道题补充 AI 用例：暴力解与优化解输出一致才入库（宁可少不能多）。"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import aicases
import store

TREE_BUILD = '''
from collections import deque
def build(a):
    if not a: return None
    nodes = [None if v is None else [v, None, None] for v in a]
    q = deque(); q.append(nodes[0]); i = 1
    while q and i < len(a):
        cur = q.popleft()
        if cur is None: continue
        if i < len(a): cur[1] = nodes[i]; q.append(nodes[i]); i += 1
        if i < len(a): cur[2] = nodes[i]; q.append(nodes[i]); i += 1
    return nodes[0]
'''

BRUTE_ROOMS = """import sys
def main():
    d = sys.stdin.read().split()
    m, n = int(d[0]), int(d[1])
    iv = [(int(d[2+i*2]), int(d[3+i*2])) for i in range(m)]
    times = sorted(set(t for s,e in iv for t in (s,e)))
    ans = 0
    for t in times:
        ans = max(ans, sum(1 for s,e in iv if s <= t < e))
    print(ans)
main()"""

OPT_ROOMS = """import sys, heapq
def main():
    d = sys.stdin.read().split()
    m, n = int(d[0]), int(d[1])
    iv = sorted((int(d[2+i*2]), int(d[3+i*2])) for i in range(m))
    h = []
    for s, e in iv:
        if h and h[0] <= s: heapq.heappop(h)
        heapq.heappush(h, e)
    print(len(h))
main()"""

ROOMS_INPUTS = [
    "3 2\n0 30\n5 10\n15 20",
    "1 2\n0 30",
    "4 2\n0 10\n10 20\n20 30\n30 40",
    "2 2\n1 5\n2 6",
    "3 2\n7 10\n2 4\n4 8",
]

BRUTE_KSUB = """import sys
def main():
    s = sys.stdin.readline().strip(); k = int(sys.stdin.readline().strip())
    n = len(s); ans = 0
    for i in range(n):
        seen = set()
        for j in range(i, n):
            seen.add(s[j])
            if len(seen) > k: break
            ans = max(ans, j - i + 1)
    print(ans)
main()"""

OPT_KSUB = """import sys
from collections import defaultdict
def main():
    s = sys.stdin.readline().strip(); k = int(sys.stdin.readline().strip())
    cnt = defaultdict(int); l = 0; ans = 0; dist = 0
    for r, ch in enumerate(s):
        if cnt[ch] == 0: dist += 1
        cnt[ch] += 1
        while dist > k:
            cnt[s[l]] -= 1
            if cnt[s[l]] == 0: dist -= 1
            l += 1
        ans = max(ans, r - l + 1)
    print(ans)
main()"""

KSUB_INPUTS = ["eceba\n2", "aa\n1", "a\n1", "aabbcc\n2", "abaccc\n2"]

BRUTE_MAX = """import sys
def main():
    d = sys.stdin.read().split()
    m, n = int(d[0]), int(d[1])
    g = [list(map(int, d[2+i*n:2+(i+1)*n])) for i in range(m)]
    best = -10**9
    for r1 in range(m):
        for r2 in range(r1, m):
            for c1 in range(n):
                for c2 in range(c1, n):
                    s = sum(g[r][c] for r in range(r1, r2+1) for c in range(c1, c2+1))
                    best = max(best, s)
    print(best)
main()"""

OPT_MAX = """import sys
def main():
    d = sys.stdin.read().split()
    m, n = int(d[0]), int(d[1])
    g = [list(map(int, d[2+i*n:2+(i+1)*n])) for i in range(m)]
    best = -10**9
    for top in range(m):
        col = [0]*n
        for bot in range(top, m):
            for c in range(n): col[c] += g[bot][c]
            cur = 0
            for v in col:
                cur = max(v, cur + v)
                best = max(best, cur)
    print(best)
main()"""

MAX_INPUTS = [
    "2 4\n1 -2 -3 4\n-4 3 2 1",
    "1 3\n-1 -2 -3",
    "2 2\n1 2\n3 4",
    "3 3\n-1 -2 -3\n-4 5 6\n-7 8 9",
]

BRUTE_TREE = TREE_BUILD + """import sys, json
def main():
    a = json.loads(sys.stdin.readline().strip())
    root = build(a)
    res = []
    def inorder(t):
        if not t: return
        inorder(t[1]); res.append(t[0]); inorder(t[2])
    inorder(root)
    print(" ".join(map(str, res)))
main()"""

OPT_TREE = TREE_BUILD + """import sys, json
def main():
    a = json.loads(sys.stdin.readline().strip())
    root = build(a)
    res = []; st = []; cur = root
    while st or cur:
        while cur:
            st.append(cur); cur = cur[1]
        cur = st.pop(); res.append(cur[0]); cur = cur[2]
    print(" ".join(map(str, res)))
main()"""

TREE_INPUTS = ["[4,2,5,1,3]", "[2,1,3]", "[5,3,8,2,4,7,9]", "[1,null,2]"]

DESIGN = """
import sys, json
class MyCircularQueue:
    def __init__(self, k):
        self.arr = [0]*k; self.k = k; self.head = 0; self.size = 0
    def enQueue(self, v):
        if self.size == self.k: return False
        self.arr[(self.head + self.size) % self.k] = v
        self.size += 1; return True
    def deQueue(self):
        if self.size == 0: return False
        self.head = (self.head + 1) % self.k; self.size -= 1; return True
    def Front(self): return -1 if self.size == 0 else self.arr[self.head]
    def Rear(self): return -1 if self.size == 0 else self.arr[(self.head + self.size - 1) % self.k]
    def isEmpty(self): return self.size == 0
    def isFull(self): return self.size == self.k
def run_cmds(cmds, args, cls):
    out = []; obj = None
    for c, a in zip(cmds, args):
        if c == "MyCircularQueue": obj = cls(a[0]); out.append(None)
        elif c == "enQueue": out.append(obj.enQueue(a[0]))
        elif c == "deQueue": out.append(obj.deQueue())
        elif c == "Front": out.append(obj.Front())
        elif c == "Rear": out.append(obj.Rear())
        elif c == "isEmpty": out.append(obj.isEmpty())
        elif c == "isFull": out.append(obj.isFull())
    return json.dumps(out)
"""

BRUTE_QUEUE = DESIGN + """def main():
    cmds = json.loads(sys.stdin.readline().strip())
    args = json.loads(sys.stdin.readline().strip())
    class Q:
        def __init__(self, k): self.q = []; self.k = k
        def enQueue(self, v):
            if len(self.q) == self.k: return False
            self.q.append(v); return True
        def deQueue(self):
            if not self.q: return False
            self.q.pop(0); return True
        def Front(self): return self.q[0] if self.q else -1
        def Rear(self): return self.q[-1] if self.q else -1
        def isEmpty(self): return not self.q
        def isFull(self): return len(self.q) == self.k
    print(run_cmds(cmds, args, Q))
main()"""

OPT_QUEUE = DESIGN + """def main():
    cmds = json.loads(sys.stdin.readline().strip())
    args = json.loads(sys.stdin.readline().strip())
    print(run_cmds(cmds, args, MyCircularQueue))
main()"""

QUEUE_INPUTS = [
    '["MyCircularQueue","enQueue","enQueue","enQueue","enQueue","Rear","isFull","deQueue","enQueue","Rear"]\n[[3],[1],[2],[3],[4],[],[],[],[4],[]]',
    '["MyCircularQueue","enQueue","isFull","deQueue","Front"]\n[[1],[1],[],[],[]]',
    '["MyCircularQueue","enQueue","enQueue","deQueue","enQueue","Rear"]\n[[2],[1],[2],[],[3],[]]',
]

QUESTIONS = [
    ("meeting-rooms-ii", BRUTE_ROOMS, OPT_ROOMS, ROOMS_INPUTS),
    ("longest-substring-with-at-most-k-distinct-characters", BRUTE_KSUB, OPT_KSUB, KSUB_INPUTS),
    ("max-submatrix-lcci", BRUTE_MAX, OPT_MAX, MAX_INPUTS),
    ("convert-binary-search-tree-to-sorted-doubly-linked-list", BRUTE_TREE, OPT_TREE, TREE_INPUTS),
    ("design-circular-queue", BRUTE_QUEUE, OPT_QUEUE, QUEUE_INPUTS),
]


def main():
    conn = store.connect()
    try:
        for slug, brute, opt, inputs in QUESTIONS:
            cursor = conn.cursor()
            cursor.execute("SELECT id FROM question WHERE slug=%s", (slug,))
            row = cursor.fetchone()
            if not row:
                print(f"skip {slug}: not found")
                continue
            question_id = row[0]
            added = 0
            for input_text in inputs:
                brute_output = aicases.run_python(brute, input_text)
                optimized_output = aicases.run_python(opt, input_text)
                if brute_output is None or optimized_output is None:
                    print(f"  {slug}: run error, skipped {input_text[:40]!r}")
                    continue
                if aicases.normalize(brute_output) == aicases.normalize(optimized_output):
                    store.insert_judge_case(conn, question_id, input_text, optimized_output, "ai", "consensus")
                    added += 1
                else:
                    print(f"  {slug}: disagree on {input_text[:40]!r}, skipped")
            print(f"{slug}: +{added} AI cases")
    finally:
        conn.close()


def scan_missing(conn) -> list[tuple[int, str]]:
    """扫描零可信用例的题目：enabled=1 且 (source=official 或 confidence in consensus/approved) 一条都没有。"""
    cursor = conn.cursor()
    cursor.execute("""
        SELECT q.id, q.slug FROM question q
        WHERE NOT EXISTS (
            SELECT 1 FROM judge_case jc
            WHERE jc.question_id = q.id AND jc.enabled = 1
              AND (jc.source = 'official' OR jc.confidence IN ('consensus','approved'))
        )
        ORDER BY q.id
    """)
    return [(row[0], row[1]) for row in cursor.fetchall()]


def _official_cases(conn, question_id) -> list[tuple[str, str]]:
    cursor = conn.cursor()
    cursor.execute("SELECT input_text, expected_output FROM judge_case "
                "WHERE question_id=%s AND source='official'", (question_id,))
    return [(row[0] or "", row[1] or "") for row in cursor.fetchall()]


def fill_missing(conn) -> int:
    """为所有零可信用例的题目补齐 AI 用例（LLM 生成 + 双解共识验证）。返回补齐的题目数。"""
    rows = scan_missing(conn)
    if not rows:
        print("no questions missing trusted cases")
        return 0
    print(f"scan: {len(rows)} questions missing trusted cases")
    filled = 0
    for question_id, slug in rows:
        try:
            types: list[str] = []
            try:
                import fetch, parse
                leetcode = fetch.fetch_leetcode(slug)
                metadata = leetcode.get("metaData") or "{}"
                types = parse.param_types(metadata)
            except Exception as e:
                print(f"  {slug}: fetch meta failed ({e}), types=[]")
            ai_case_count = aicases.generate_ai_cases(conn, question_id, slug, types, _official_cases(conn, question_id))
            print(f"{slug}: +{ai_case_count} AI cases")
            if ai_case_count:
                filled += 1
        except Exception as e:
            print(f"{slug}: failed - {e}", file=sys.stderr)
    print(f"filled {filled}/{len(rows)} questions")
    return filled


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description="AI 用例生成：默认跑精选清单；--missing 扫描并补齐零可信用例的题目")
    parser.add_argument("--missing", action="store_true", help="扫描题库中零可信用例的题目并生成 AI 用例")
    args = parser.parse_args()
    conn = store.connect()
    try:
        if args.missing:
            fill_missing(conn)
        else:
            main()
    finally:
        conn.close()
