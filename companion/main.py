"""Single-worker Simply Sound companion. Downtify remains the identity and media server."""
import os
import secrets
import sqlite3
from time import monotonic

import httpx
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
origin = os.environ["DOWNTIFY_URL"].rstrip("/")
db = sqlite3.connect(os.environ.get("PUFF_DB", "puffdeck.sqlite"), check_same_thread=False)
db.row_factory = sqlite3.Row
db.executescript("""
CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY, name TEXT, code TEXT UNIQUE);
CREATE TABLE IF NOT EXISTS links(sender INTEGER, recipient INTEGER, PRIMARY KEY(sender,recipient));
CREATE TABLE IF NOT EXISTS inbox(id INTEGER PRIMARY KEY, sender INTEGER, recipient INTEGER,
    track TEXT, UNIQUE(sender,recipient,track));
""")
rooms = {}


class Command(BaseModel):
    action: str = Field(max_length=20)
    code: str = Field(default="", max_length=32)
    peer: int = 0
    track: str = Field(default="", max_length=256)
    position: int = Field(default=0, ge=0, le=604800000)
    playing: bool = False
    queue: list[str] = Field(default_factory=list, max_length=12)
    ack: int = 0


def require(condition, status=403):
    if not condition:
        raise HTTPException(status)


def new_code():
    return secrets.token_hex(5).upper()


def connected(a, b):
    return db.execute("SELECT 1 FROM links WHERE sender=? AND recipient=?", (a, b)).fetchone()


def social(uid, cmd):
    peer = cmd.peer
    if cmd.action == "invite":
        row = db.execute("SELECT id FROM people WHERE code=?", (cmd.code.upper(),)).fetchone()
        require(row and row[0] != uid, 404)
        db.execute("INSERT OR IGNORE INTO links VALUES(?,?)", (uid, row[0]))
    elif cmd.action == "accept":
        require(connected(peer, uid))
        db.execute("INSERT OR IGNORE INTO links VALUES(?,?)", (uid, peer))
    elif cmd.action == "remove":
        for a, b in [(uid, peer), (peer, uid)]:
            db.execute("DELETE FROM links WHERE sender=? AND recipient=?", (a, b))
            db.execute("DELETE FROM inbox WHERE sender=? AND recipient=?", (a, b))
    elif cmd.action == "send":
        require(cmd.track and connected(uid, peer) and connected(peer, uid))
        db.execute("INSERT OR REPLACE INTO inbox(sender,recipient,track) VALUES(?,?,?)", (uid, peer, cmd.track))
        db.execute("DELETE FROM inbox WHERE id IN (SELECT id FROM inbox WHERE recipient=? ORDER BY id DESC LIMIT -1 OFFSET 100)", (peer,))
    else:
        require(cmd.action == "friends", 400)
    people = db.execute("""
        SELECT id,name FROM people WHERE id IN (
            SELECT sender FROM links WHERE recipient=? UNION SELECT recipient FROM links WHERE sender=?
        ) ORDER BY name""", (uid, uid))
    friends = []
    for person in people:
        other = person["id"]
        state = "pending" if not connected(other, uid) else "friend" if connected(uid, other) else "request"
        friends.append(dict(person, state=state))
    inbox = db.execute("""SELECT name,track FROM inbox JOIN people ON people.id=inbox.sender
                          WHERE recipient=? ORDER BY inbox.id DESC""", (uid,))
    return dict(code=db.execute("SELECT code FROM people WHERE id=?", (uid,)).fetchone()[0],
                people=friends, inbox=[dict(row) for row in inbox])


def room(uid, name, cmd):
    now = monotonic()
    for key in list(rooms):
        if now - rooms[key]["updated"] > 45:
            del rooms[key]
    code = cmd.code.upper()
    if cmd.action == "host":
        require(cmd.track, 400)
        for key in list(rooms):
            if rooms[key]["host"] == uid:
                del rooms[key]
        code = new_code()
        rooms[code] = dict(host=uid, members={}, pending=[], serial=0, updated=now)
    state = rooms.get(code)
    require(state, 404)
    members = state["members"]
    host = uid == state["host"]
    if cmd.action == "join":
        require(not host and (uid in members or len(members) < 24), 409)
    elif cmd.action != "host":
        require(uid in members)
    if cmd.action == "leave":
        members.pop(uid)
        if host:
            del rooms[code]
        return {}
    members[uid] = (name, now)
    for key in list(members):
        if now - members[key][1] > 45:
            del members[key]
    if cmd.action in ("host", "pulse"):
        require(host)
        require(all(len(item) <= 256 for item in cmd.queue), 400)
        state.update(track=cmd.track, position=cmd.position, playing=cmd.playing, updated=now, queue=cmd.queue)
        state["pending"] = [item for item in state["pending"] if item["id"] > cmd.ack]
    elif cmd.action == "add":
        require(cmd.track and len(state["pending"]) < 50, 409)
        state["serial"] += 1
        state["pending"].append(dict(id=state["serial"], track=cmd.track))
    else:
        require(cmd.action in ("join", "poll"), 400)
    elapsed = int((now - state["updated"]) * 1000) if state["playing"] else 0
    return dict(code=code, host=host, members=[v[0] for v in members.values()],
                track=state["track"], playing=state["playing"], position=state["position"] + elapsed,
                queue=state["queue"], pending=state["pending"])


@app.post("/api/puffdeck")
async def command(cmd: Command, authorization: str = Header(default="")):
    require(authorization.startswith("Bearer "))
    try:
        async with httpx.AsyncClient(timeout=6, trust_env=False) as client:
            response = await client.get(origin + "/api/me", headers={"Authorization": authorization})
        require(response.status_code == 200, 403 if response.status_code in (401, 403) else 503)
        user = response.json()["user"]
        uid, name = int(user["id"]), user["username"]
        require(uid > 0 and name)
    except (httpx.HTTPError, KeyError, TypeError, ValueError):
        raise HTTPException(503, "Downtify account unavailable")
    # No await inside a mutation. The single event loop serialises all room changes.
    if cmd.action in {"host", "join", "pulse", "add", "leave", "poll"}:
        return room(uid, name, cmd)
    with db:
        db.execute("""INSERT INTO people VALUES(?,?,?) ON CONFLICT(id)
                      DO UPDATE SET name=excluded.name""", (uid, name, new_code()))
        return social(uid, cmd)
