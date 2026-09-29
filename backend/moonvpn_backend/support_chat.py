"""Authenticated, text-only conversations between account holders and the owner."""

import sqlite3
import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, Callable

from fastapi import APIRouter, Depends, HTTPException, status
from pydantic import BaseModel, Field


class MessageRequest(BaseModel):
    text: str = Field(min_length=1, max_length=1000)


class SupportMessage(BaseModel):
    id: str
    text: str
    sender: str
    created_at: str


class SupportThread(BaseModel):
    user_id: str
    email: str
    username: str
    last_message_at: str
    last_text: str


def initialize(connection: sqlite3.Connection) -> None:
    connection.execute(
        """CREATE TABLE IF NOT EXISTS support_messages (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL,
            sender TEXT NOT NULL CHECK(sender IN ('user', 'owner')),
            text TEXT NOT NULL,
            created_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
        )"""
    )
    connection.execute(
        "CREATE INDEX IF NOT EXISTS support_messages_thread ON support_messages(user_id, created_at)"
    )


def messages(connection: sqlite3.Connection, user_id: str) -> list[SupportMessage]:
    rows = connection.execute(
        """SELECT id, sender, text, created_at FROM (
              SELECT id, sender, text, created_at FROM support_messages
              WHERE user_id=? ORDER BY created_at DESC LIMIT 100
            ) ORDER BY created_at ASC""",
        (user_id,),
    ).fetchall()
    return [SupportMessage(**dict(row)) for row in rows]


def send(connection: sqlite3.Connection, user_id: str, sender: str, text: str) -> SupportMessage:
    clean = text.strip()
    if not clean or len(clean) > 1000:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Enter a message of up to 1000 characters.")
    now = datetime.now(timezone.utc)
    if sender == "user":
        recent = connection.execute(
            "SELECT COUNT(*) FROM support_messages WHERE user_id=? AND sender='user' AND created_at>=?",
            (user_id, (now - timedelta(hours=1)).isoformat()),
        ).fetchone()[0]
        if recent >= 10:
            raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "Too many messages. Try again later.")
    item = SupportMessage(id=str(uuid.uuid4()), text=clean, sender=sender, created_at=now.isoformat())
    connection.execute(
        "INSERT INTO support_messages (id, user_id, sender, text, created_at) VALUES (?, ?, ?, ?, ?)",
        (item.id, user_id, sender, item.text, item.created_at),
    )
    return item


def router(
    db: Callable,
    require_account: Callable,
    require_admin: Callable,
    load_account: Callable,
) -> APIRouter:
    api = APIRouter()

    @api.get("/v1/support/messages", response_model=list[SupportMessage])
    def my_messages(claims: dict[str, Any] = Depends(require_account)):
        with db() as connection:
            user = load_account(connection, claims)
            return messages(connection, user["id"])

    @api.post("/v1/support/messages", response_model=SupportMessage)
    def send_message(request: MessageRequest, claims: dict[str, Any] = Depends(require_account)):
        with db() as connection:
            user = load_account(connection, claims)
            return send(connection, user["id"], "user", request.text)

    @api.get("/v1/admin/support/threads", response_model=list[SupportThread])
    def inbox(admin: dict[str, Any] = Depends(require_admin)):
        with db() as connection:
            rows = connection.execute(
                """SELECT u.id AS user_id, u.email, u.username,
                          m.created_at AS last_message_at, m.text AS last_text
                   FROM users u JOIN support_messages m ON m.user_id=u.id
                   WHERE m.rowid=(SELECT MAX(rowid) FROM support_messages WHERE user_id=u.id)
                   ORDER BY m.created_at DESC LIMIT 100"""
            ).fetchall()
            return [SupportThread(**dict(row)) for row in rows]

    @api.get("/v1/admin/support/threads/{user_id}", response_model=list[SupportMessage])
    def owner_messages(user_id: str, admin: dict[str, Any] = Depends(require_admin)):
        with db() as connection:
            return messages(connection, user_id)

    @api.post("/v1/admin/support/threads/{user_id}", response_model=SupportMessage)
    def reply(user_id: str, request: MessageRequest, admin: dict[str, Any] = Depends(require_admin)):
        with db() as connection:
            user = connection.execute("SELECT id FROM users WHERE id=?", (user_id,)).fetchone()
            if not user:
                raise HTTPException(status.HTTP_404_NOT_FOUND, "Account not found.")
            return send(connection, user_id, "owner", request.text)

    return api
