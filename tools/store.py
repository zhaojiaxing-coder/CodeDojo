"""写 MySQL。"""
import os

import pymysql


def connect(host=None, user=None, password=None, database=None, port=None):
    """连接本地 MySQL，默认值与本机原生安装一致（3306、root + 空密码）。

    与后端 local profile 读同一组环境变量；改用 docker 的 MySQL（3307、root/root）时
    设置 CODEDOJO_DB_PORT=3307 CODEDOJO_DB_PASSWORD=root 即可。
    """
    if host is None:
        host = os.getenv("CODEDOJO_DB_HOST", "127.0.0.1")
    if port is None:
        port = int(os.getenv("CODEDOJO_DB_PORT", "3306"))
    if user is None:
        user = os.getenv("CODEDOJO_DB_USERNAME", "root")
    if password is None:
        password = os.getenv("CODEDOJO_DB_PASSWORD", "")
    if database is None:
        database = os.getenv("CODEDOJO_DB_NAME", "codedojo")
    return pymysql.connect(host=host, port=port, user=user, password=password,
                           database=database, charset="utf8mb4")


def upsert_question(conn, q: dict) -> int:
    cur = conn.cursor()
    cur.execute(
        """INSERT INTO question(frontend_id,slug,title,content_html,difficulty,frequency,input_format,output_format,main_template,convert_status)
           VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s,'pending')
           ON DUPLICATE KEY UPDATE frontend_id=VALUES(frontend_id), title=VALUES(title), content_html=VALUES(content_html),
             difficulty=VALUES(difficulty), frequency=VALUES(frequency),
             input_format=VALUES(input_format), output_format=VALUES(output_format),
             main_template=VALUES(main_template)""",
        (q.get("frontend_id"), q["slug"], q["title"], q.get("content_html", ""), q.get("difficulty"),
         q.get("frequency", 0), q.get("input_format", ""), q.get("output_format", ""),
         q.get("main_template", "")))
    cur.execute("SELECT id FROM question WHERE slug=%s", (q["slug"],))
    qid = cur.fetchone()[0]
    conn.commit()
    return qid


def insert_judge_case(conn, question_id, input_text, expected, source, confidence):
    cur = conn.cursor()
    cur.execute("SELECT id FROM judge_case WHERE question_id=%s AND input_text=%s AND expected_output=%s",
                (question_id, input_text, expected))
    if cur.fetchone():
        return
    cur.execute(
        "INSERT INTO judge_case(question_id,input_text,expected_output,source,confidence,enabled) "
        "VALUES(%s,%s,%s,%s,%s,1)",
        (question_id, input_text, expected, source, confidence))
    conn.commit()


def set_convert_status(conn, question_id, status):
    cur = conn.cursor()
    cur.execute("UPDATE question SET convert_status=%s WHERE id=%s", (status, question_id))
    conn.commit()


def insert_reference_solution(conn, question_id, kind, code):
    cur = conn.cursor()
    cur.execute(
        "INSERT INTO reference_solution(question_id,kind,code) VALUES(%s,%s,%s)",
        (question_id, kind, code))
    conn.commit()


def insert_tag(conn, question_id, tag_name):
    cur = conn.cursor()
    cur.execute("INSERT IGNORE INTO tag(name,slug) VALUES(%s,%s)", (tag_name, tag_name.lower()))
    cur.execute("SELECT id FROM tag WHERE name=%s", (tag_name,))
    tag_id = cur.fetchone()[0]
    cur.execute("INSERT IGNORE INTO question_tag(question_id,tag_id) VALUES(%s,%s)",
                (question_id, tag_id))
    conn.commit()
