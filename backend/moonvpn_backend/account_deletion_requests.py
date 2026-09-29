"""A durable queue for account and associated-data deletion requests."""

import sqlite3
import uuid
from datetime import datetime, timezone
from typing import Any, Callable

from fastapi import APIRouter, Depends, HTTPException, status
from pydantic import BaseModel


class DeletionRequest(BaseModel):
    id: str
    status: str
    created_at: str


class DeletionQueueRow(DeletionRequest):
    user_id: str
    email: str
    username: str


def initialize(connection: sqlite3.Connection) -> None:
    connection.execute(
        """CREATE TABLE IF NOT EXISTS account_deletion_requests (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL UNIQUE,
            status TEXT NOT NULL CHECK(status='requested'),
            created_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
        )"""
    )


def router(db: Callable, require_account: Callable, require_admin: Callable,
           load_account: Callable) -> APIRouter:
    api = APIRouter()

    @api.get("/v1/account/deletion-request", response_model=DeletionRequest | None)
    def my_request(claims: dict[str, Any] = Depends(require_account)):
        with db() as connection:
            user = load_account(connection, claims)
            row = connection.execute(
                "SELECT id, status, created_at FROM account_deletion_requests WHERE user_id=?",
                (user["id"],),
            ).fetchone()
            return DeletionRequest(**dict(row)) if row else None

    @api.post("/v1/account/deletion-request", response_model=DeletionRequest)
    def request_deletion(claims: dict[str, Any] = Depends(require_account)):
        with db() as connection:
            user = load_account(connection, claims)
            if user["role"] == "admin":
                raise HTTPException(status.HTTP_409_CONFLICT, "Owner account deletion requires a separate recovery process.")
            row = connection.execute(
                "SELECT id, status, created_at FROM account_deletion_requests WHERE user_id=?",
                (user["id"],),
            ).fetchone()
            if row:
                return DeletionRequest(**dict(row))
            item = DeletionRequest(id=str(uuid.uuid4()), status="requested",
                                   created_at=datetime.now(timezone.utc).isoformat())
            connection.execute(
                "INSERT OR IGNORE INTO account_deletion_requests (id, user_id, status, created_at) VALUES (?, ?, ?, ?)",
                (item.id, user["id"], item.status, item.created_at),
            )
            saved = connection.execute(
                "SELECT id, status, created_at FROM account_deletion_requests WHERE user_id=?",
                (user["id"],),
            ).fetchone()
            return DeletionRequest(**dict(saved))

    @api.get("/v1/admin/account-deletion-requests", response_model=list[DeletionQueueRow])
    def owner_queue(admin: dict[str, Any] = Depends(require_admin)):
        with db() as connection:
            rows = connection.execute(
                """SELECT r.id, r.status, r.created_at, u.id AS user_id, u.email, u.username
                   FROM account_deletion_requests r JOIN users u ON u.id=r.user_id
                   ORDER BY r.created_at ASC LIMIT 200"""
            ).fetchall()
            return [DeletionQueueRow(**dict(row)) for row in rows]

    return api
