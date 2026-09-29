#!/usr/bin/env bash
#
# MoonGate Telegram bot — server installer.
#
# Asks for the bot token and the administrator's Telegram id at install time, so
# neither is ever written into a file inside the repository. Everything it writes
# lands in three places and nowhere else:
#
#   /opt/moongate-bot        the code and its virtualenv
#   /etc/moongate-bot        bot.env, mode 0600, owned by root:moonbot
#   /var/lib/moongate-bot    the SQLite database
#
# It does not touch the Android project, the website, the MoonGate backend, or any
# panel installation. Run it as root on a fresh Debian or Ubuntu host:
#
#   sudo bash install.sh
#
set -euo pipefail

SERVICE=moongate-bot
RUN_USER=moonbot
APP_DIR=/opt/moongate-bot
ENV_DIR=/etc/moongate-bot
ENV_FILE="$ENV_DIR/bot.env"
DATA_DIR=/var/lib/moongate-bot
SOURCE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

die() { printf '\nerror: %s\n' "$1" >&2; exit 1; }
say() { printf '\n\033[1m%s\033[0m\n' "$1"; }

[[ $EUID -eq 0 ]] || die "run as root: sudo bash install.sh"
[[ -f "$SOURCE_DIR/moonbot/main.py" ]] || die "run this from the telegram-bot directory"

# ---------------------------------------------------------------- questions
#
# Asked before anything is installed, so an abandoned run leaves no half-state.

say "MoonGate Telegram bot — installation"

if [[ -f "$ENV_FILE" ]]; then
    printf 'A configuration already exists at %s.\n' "$ENV_FILE"
    read -rp 'Keep it and only update the code? [Y/n] ' keep
    keep=${keep:-Y}
else
    keep=n
fi

if [[ ! $keep =~ ^[Yy]$ ]]; then
    # -s so the token is not echoed to the terminal and does not reach the shell
    # history of whoever is watching.
    printf '\nBot token from @BotFather (input hidden):\n'
    read -rsp '> ' BOT_TOKEN; printf '\n'
    [[ -n ${BOT_TOKEN:-} ]] || die "the token is required"
    [[ $BOT_TOKEN =~ ^[0-9]+: ]] || die "that does not look like a BotFather token"

    printf '\nYour numeric Telegram id (get it from @userinfobot).\n'
    printf 'This account becomes the administrator at every startup.\n'
    read -rp '> ' ADMIN_IDS
    [[ -n ${ADMIN_IDS:-} ]] || die "an administrator id is required"
    [[ $ADMIN_IDS =~ ^-?[0-9]+([,;][[:space:]]*-?[0-9]+)*$ ]] || die "ids must be numeric, comma separated"

    printf '\nTON wallet address that receives payments (leave empty to set later):\n'
    read -rp '> ' TON_WALLET

    printf '\nAnthropic API key for the AI product (leave empty to disable, hidden):\n'
    read -rsp '> ' AI_KEY; printf '\n'

    printf '\nMoonGate admin email, to activate Plus on app accounts (empty to skip):\n'
    read -rp '> ' MG_EMAIL
    MG_PASSWORD=""
    if [[ -n ${MG_EMAIL:-} ]]; then
        printf 'MoonGate admin password (hidden):\n'
        read -rsp '> ' MG_PASSWORD; printf '\n'
    fi

    printf '\nSupport contact shown to buyers, e.g. @yourhandle (empty to skip):\n'
    read -rp '> ' SUPPORT
fi

# ---------------------------------------------------------------- packages

say "Installing system packages"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq python3 python3-venv python3-pip ca-certificates >/dev/null

# ---------------------------------------------------------------- account

say "Creating the service account and directories"
if ! id -u "$RUN_USER" >/dev/null 2>&1; then
    # No login shell and no home: this account exists only to own the process.
    useradd --system --no-create-home --shell /usr/sbin/nologin "$RUN_USER"
fi

install -d -m 0755 "$APP_DIR"
install -d -m 0750 -o root -g "$RUN_USER" "$ENV_DIR"
install -d -m 0750 -o "$RUN_USER" -g "$RUN_USER" "$DATA_DIR"

# ---------------------------------------------------------------- code

say "Copying the bot"
# --delete so a file removed upstream does not linger and get imported.
if command -v rsync >/dev/null 2>&1; then
    rsync -a --delete \
        --exclude '__pycache__' --exclude '*.pyc' --exclude '.venv' \
        "$SOURCE_DIR/moonbot" "$SOURCE_DIR/tests" "$SOURCE_DIR/requirements.txt" \
        "$APP_DIR/"
else
    rm -rf "$APP_DIR/moonbot" "$APP_DIR/tests"
    cp -r "$SOURCE_DIR/moonbot" "$SOURCE_DIR/tests" "$SOURCE_DIR/requirements.txt" "$APP_DIR/"
    find "$APP_DIR" -name '__pycache__' -type d -prune -exec rm -rf {} +
fi

say "Building the virtualenv"
python3 -m venv "$APP_DIR/.venv"
"$APP_DIR/.venv/bin/pip" install --quiet --upgrade pip
"$APP_DIR/.venv/bin/pip" install --quiet -r "$APP_DIR/requirements.txt"

# ---------------------------------------------------------------- config

if [[ ! $keep =~ ^[Yy]$ ]]; then
    # Generated rather than asked for: it protects the panel passwords the admin
    # will type into Telegram later, and nobody should have to invent 32 bytes.
    # Uses the freshly built venv so the generation does not depend on the host.
    PANEL_KEY="$("$APP_DIR/.venv/bin/python" -c \
        'import base64,os;print(base64.urlsafe_b64encode(os.urandom(32)).decode())')"
    [[ -n $PANEL_KEY ]] || die "could not generate MOONBOT_PANEL_KEY"

    say "Writing $ENV_FILE"
    # Created empty at 0600 *before* anything is written, so the secrets are never
    # briefly world-readable between creation and chmod.
    install -m 0600 -o root -g "$RUN_USER" /dev/null "$ENV_FILE"
    {
        printf '# Written by install.sh on %s. Mode 0600 — never copy this into a repository.\n' "$(date -Is)"
        printf 'MOONBOT_TOKEN=%s\n' "$BOT_TOKEN"
        printf 'MOONBOT_ADMIN_IDS=%s\n' "${ADMIN_IDS// /}"
        printf 'MOONBOT_DB_PATH=%s/moonbot.db\n' "$DATA_DIR"
        printf 'MOONBOT_PANEL_KEY=%s\n' "$PANEL_KEY"
        printf 'MOONBOT_TON_WALLET=%s\n' "${TON_WALLET:-}"
        printf 'MOONBOT_TONCENTER_KEY=\n'
        printf 'MOONBOT_ANTHROPIC_KEY=%s\n' "${AI_KEY:-}"
        printf 'MOONBOT_MODEL_SONNET=claude-sonnet-5\n'
        printf 'MOONBOT_MODEL_OPUS=claude-opus-5\n'
        printf 'MOONBOT_CREDIT_TOKENS=1000\n'
        printf 'MOONBOT_MOONGATE_API=https://moongate.digshop.org\n'
        printf 'MOONBOT_MOONGATE_SERVICE_KEY=\n'
        printf 'MOONBOT_MOONGATE_EMAIL=%s\n' "${MG_EMAIL:-}"
        printf 'MOONBOT_MOONGATE_PASSWORD=%s\n' "${MG_PASSWORD:-}"
        printf 'MOONBOT_SUPPORT=%s\n' "${SUPPORT:-}"
        printf 'MOONBOT_LOG_LEVEL=INFO\n'
    } > "$ENV_FILE"
    unset BOT_TOKEN AI_KEY MG_PASSWORD PANEL_KEY
elif ! grep -q '^MOONBOT_PANEL_KEY=.' "$ENV_FILE"; then
    # Upgrading a host installed before panel support existed. The key is appended
    # rather than the whole file rewritten, so every other answer is kept.
    say "Adding MOONBOT_PANEL_KEY to $ENV_FILE"
    PANEL_KEY="$("$APP_DIR/.venv/bin/python" -c \
        'import base64,os;print(base64.urlsafe_b64encode(os.urandom(32)).decode())')"
    [[ -n $PANEL_KEY ]] || die "could not generate MOONBOT_PANEL_KEY"
    sed -i '/^MOONBOT_PANEL_KEY=$/d' "$ENV_FILE"
    printf 'MOONBOT_PANEL_KEY=%s\n' "$PANEL_KEY" >> "$ENV_FILE"
    unset PANEL_KEY
fi

# ---------------------------------------------------------------- service

say "Installing the systemd unit"
install -m 0644 "$SOURCE_DIR/moongate-bot.service" "/etc/systemd/system/$SERVICE.service"
systemctl daemon-reload
systemctl enable "$SERVICE" >/dev/null

say "Starting the service"
systemctl restart "$SERVICE"
sleep 3

if systemctl is-active --quiet "$SERVICE"; then
    printf '\n\033[32mThe bot is running.\033[0m\n\n'
    printf 'Open Telegram, send /start to your bot, then /admin.\n\n'
    printf 'Next, from inside Telegram:\n'
    printf '  1. Payment methods → enter a wallet address or card number, then enable it.\n'
    printf '  2. VPN panels → add your Marzban, PasarGuard or 3x-ui panel and test it.\n'
    printf '  3. Products → set each plan'"'"'s duration and traffic, then pick its panel.\n\n'
    printf 'Logs:    journalctl -u %s -f\n' "$SERVICE"
    printf 'Config:  %s\n' "$ENV_FILE"
    printf 'Data:    %s/moonbot.db\n\n' "$DATA_DIR"
else
    printf '\n\033[31mThe service did not start.\033[0m Last lines:\n\n'
    journalctl -u "$SERVICE" -n 30 --no-pager || true
    exit 1
fi
