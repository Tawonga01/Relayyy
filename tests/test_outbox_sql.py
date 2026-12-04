#!/usr/bin/env python3
"""Contract test: execute the actual SQL expressions from OutboxDb.java.

Confirms that a deferred first message for endpoint A cannot block endpoint B,
and that messages from one endpoint retain their order.
"""
import json
import re
import sqlite3
from pathlib import Path

source = Path("app/src/main/java/org/busrelay/OutboxDb.java").read_text()
tokens = re.compile(r'"(?:\\.|[^"\\])*"|HEAD_ONLY')


def sql_value(expr, head=""):
    parts = tokens.findall(expr)
    assert parts, "Could not extract SQL"
    return "".join(json.loads(token) if token != "HEAD_ONLY" else head for token in parts)


head = re.search(r"private static final String HEAD_ONLY\s*=\s*(.*?);", source, re.S)
assert head, "HEAD_ONLY expression missing"
head_sql = sql_value(head.group(1))
expressions = re.findall(r"\bString sql\s*=\s*(.*?);", source, re.S)
assert len(expressions) == 2, "Expected ready and next-due SQL expressions"
ready_sql, next_due_sql = [sql_value(expr, head_sql) for expr in expressions]

db = sqlite3.connect(":memory:")
db.executescript("""
CREATE TABLE outbox (
  id TEXT PRIMARY KEY, payload TEXT, notif_key TEXT, signature TEXT,
  endpoint TEXT NOT NULL, received_at INTEGER NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0, next_attempt_at INTEGER NOT NULL DEFAULT 0);
CREATE TABLE endpoint_cooldown (
  endpoint TEXT PRIMARY KEY, next_allowed_at INTEGER NOT NULL);
""")
db.executemany(
    "INSERT INTO outbox (id,payload,endpoint,received_at,next_attempt_at) "
    "VALUES (?,?,?,?,?)",
    [
        ("a1", "first", "https://a.example", 100, 5000),
        ("a2", "second", "https://a.example", 101, 0),
        ("b1", "third", "https://b.example", 200, 0),
    ],
)


def ready(now):
    row = db.execute(ready_sql, (now, now)).fetchone()
    return row[0] if row else None


def due():
    return db.execute(next_due_sql).fetchone()[0]


assert ready(1000) == "b1", "Endpoint B must bypass deferred endpoint A"
assert due() == 0
db.execute("DELETE FROM outbox WHERE id='b1'")
assert ready(1000) is None, "A's second message must not bypass its first"
assert due() == 5000
db.execute("INSERT INTO outbox (id,payload,endpoint,received_at) "
           "VALUES ('b2','new','https://b.example',201)")
db.execute("INSERT INTO endpoint_cooldown VALUES ('https://b.example',1800)")
assert ready(1000) is None, "A successful endpoint's cooldown must be honored"
assert due() == 1800
assert ready(1800) == "b2", "Endpoint B should proceed after its own cooldown"
db.execute("DELETE FROM outbox WHERE id='b2'")
assert ready(5000) == "a1"
db.execute("DELETE FROM outbox WHERE id='a1'")
assert ready(5000) == "a2", "The next item for endpoint A should now be ready"
print("Actual SQLite delivery-queue SQL tests passed.")
