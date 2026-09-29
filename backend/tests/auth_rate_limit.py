"""Account request windows persist without storing email addresses or usernames."""

import sqlite3

from moonvpn_backend import auth_rate_limit


def main() -> int:
    connection = sqlite3.connect(":memory:")
    connection.row_factory = sqlite3.Row
    auth_rate_limit.initialize(connection)
    login_key = auth_rate_limit.identity_key(b"test-secret", "login", "Person@example.com")
    assert login_key == auth_rate_limit.identity_key(b"test-secret", "login", "person@example.com")
    assert "person" not in login_key
    for _ in range(5):
        assert auth_rate_limit.check(connection, "login", login_key, 5, 900, now=1000) == 0
        auth_rate_limit.record(connection, "login", login_key, 900, now=1000)
    assert auth_rate_limit.check(connection, "login", login_key, 5, 900, now=1000) == 900
    assert auth_rate_limit.check(connection, "login", login_key, 5, 900, now=1900) == 0
    auth_rate_limit.clear(connection, "login", login_key)
    assert auth_rate_limit.check(connection, "login", login_key, 5, 900, now=1000) == 0
    connection.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
