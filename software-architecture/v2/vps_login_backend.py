# FastAPI Backend Extension for User Login & VPS Management (MoonVPN Freedom V2)
# Add this logic to backend/moonvpn_backend/main.py

from pydantic import BaseModel, Field

# --- Database Schema Addition ---
# CREATE TABLE IF NOT EXISTS users (
#     id TEXT PRIMARY KEY,
#     username TEXT NOT NULL UNIQUE,
#     password_hash TEXT NOT NULL,
#     email TEXT,
#     created_at TEXT NOT NULL
# );

class UserRegisterRequest(BaseModel):
    username: str = Field(min_length=3, max_length=50)
    password: str = Field(min_length=6, max_length=128)
    email: str | None = Field(default=None, max_length=254)

class UserLoginRequest(BaseModel):
    username: str
    password: str

class UserAuthResponse(BaseModel):
    token: str
    username: str
    message: str

# --- Endpoints to add to main.py ---
# @app.post("/v1/auth/register", response_model=UserAuthResponse)
# def register_user(request: UserRegisterRequest):
#     ...
#
# @app.post("/v1/auth/login", response_model=UserAuthResponse)
# def login_user(request: UserLoginRequest):
#     ...
