#!/usr/bin/env python3
"""Announce newly published MercurOplay (PeerTube) videos on Gotify.

Run every few minutes (systemd timer or cron). Each video published since the previous
run becomes one Gotify message, which the MercurOplay app turns into a notification;
tapping it opens the video in the app's player.

Python 3 standard library only. Configuration through environment variables (see
peertube-to-gotify.env.sample):

  GOTIFY_URL          https://push.radiomercure.net
  GOTIFY_APP_TOKEN    application token of the dedicated "rivendell" Gotify user (required)
  PEERTUBE_URL        https://oplay.radiomercure.fr
  PEERTUBE_ACCOUNT    account whose videos are announced (empty: every local video)
  GOTIFY_PRIORITY     message priority (default 5)
  STATE_FILE          JSON file remembering the videos already seen
                      (default ~/.local/state/peertube_to_gotify.json)

Also read from /etc/peertube-to-gotify.env (or $PEERTUBE_TO_GOTIFY_ENV) when present,
so a manual `sudo python3 peertube_to_gotify.py --test` works too.

Options:
  --announce-latest N   on the very first run, announce the N latest videos instead of
                        only recording them (default: record silently, no burst)
  --test                send a test message and exit
  --dry-run             print what would be sent, change nothing
"""

import argparse
import json
import os
import sys
import urllib.parse
import urllib.request
from pathlib import Path

FETCH_COUNT = 15        # latest videos looked at on each run
MAX_PER_RUN = 5         # safety cap on messages sent in one run
SEEN_KEEP = 200         # uuids remembered in the state file

ENV_FILE = os.environ.get("PEERTUBE_TO_GOTIFY_ENV", "/etc/peertube-to-gotify.env")
ENV_FILE_UNREADABLE = False


def load_env_file(path):
    """Reads KEY=VALUE lines (tolerates spaces, quotes, `export`, CRLF) into os.environ,
    without overriding variables already set (e.g. by systemd's EnvironmentFile)."""
    try:
        with open(path, encoding="utf-8-sig") as f:
            lines = f.read().splitlines()
    except FileNotFoundError:
        return
    except PermissionError:
        # Normal under systemd (DynamicUser): systemd already passed the variables
        # through EnvironmentFile. Only a problem if the token ends up missing.
        global ENV_FILE_UNREADABLE
        ENV_FILE_UNREADABLE = True
        return
    for line in lines:
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        key = key.strip()
        if key.startswith("export "):
            key = key[len("export "):].strip()
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "'\"":
            value = value[1:-1]
        if key and not os.environ.get(key):
            os.environ[key] = value


load_env_file(ENV_FILE)

GOTIFY_URL = os.environ.get("GOTIFY_URL", "https://push.radiomercure.net").rstrip("/")
GOTIFY_APP_TOKEN = os.environ.get("GOTIFY_APP_TOKEN", "")
PEERTUBE_URL = os.environ.get("PEERTUBE_URL", "https://oplay.radiomercure.fr").rstrip("/")
PEERTUBE_ACCOUNT = os.environ.get("PEERTUBE_ACCOUNT", "")
GOTIFY_PRIORITY = int(os.environ.get("GOTIFY_PRIORITY", "5"))
STATE_FILE = Path(os.environ.get(
    "STATE_FILE", Path.home() / ".local/state/peertube_to_gotify.json"))

USER_AGENT = "peertube-to-gotify/1.0"


def http_json(url, data=None):
    headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    body = None
    if data is not None:
        body = json.dumps(data).encode()
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.load(resp)


def latest_videos():
    """Latest public videos, newest first (public endpoints, no PeerTube credentials)."""
    query = urllib.parse.urlencode({"sort": "-publishedAt", "count": FETCH_COUNT})
    if PEERTUBE_ACCOUNT:
        url = (f"{PEERTUBE_URL}/api/v1/accounts/"
               f"{urllib.parse.quote(PEERTUBE_ACCOUNT)}/videos?{query}")
    else:
        url = f"{PEERTUBE_URL}/api/v1/videos?{query}&isLocal=true"
    return http_json(url).get("data", [])


def format_duration(seconds):
    seconds = int(seconds or 0)
    if seconds <= 0:
        return ""
    h, rem = divmod(seconds, 3600)
    m = rem // 60
    return f"{h} h {m:02d}" if h else f"{m} min"


def build_message(video):
    channel = (video.get("channel") or {}).get("displayName", "")
    page_url = f"{PEERTUBE_URL}/w/{video.get('shortUUID') or video.get('uuid')}"
    parts = [p for p in (channel, format_duration(video.get("duration"))) if p]
    text = "Nouvelle émission en ligne"
    if parts:
        text += " · " + " · ".join(parts)
    notification = {"click": {"url": page_url}}
    thumb = video.get("thumbnailPath") or video.get("previewPath")
    if thumb:
        notification["bigImageUrl"] = PEERTUBE_URL + thumb
    return {
        "title": video.get("name", "Nouvelle émission"),
        "message": text,
        "priority": GOTIFY_PRIORITY,
        "extras": {
            "client::display": {"contentType": "text/plain"},
            "client::notification": notification,
            "mercuroplay::video": {
                "uuid": video.get("uuid"),
                "shortUUID": video.get("shortUUID"),
                "publishedAt": video.get("publishedAt"),
            },
        },
    }


def send(message, dry_run):
    if dry_run:
        print(json.dumps(message, ensure_ascii=False, indent=2))
        return
    url = f"{GOTIFY_URL}/message?" + urllib.parse.urlencode({"token": GOTIFY_APP_TOKEN})
    http_json(url, message)
    print(f"Envoyé : {message['title']}")


def load_state():
    try:
        return json.loads(STATE_FILE.read_text())
    except FileNotFoundError:
        return None


def save_state(seen):
    STATE_FILE.parent.mkdir(parents=True, exist_ok=True)
    tmp = STATE_FILE.with_suffix(".tmp")
    tmp.write_text(json.dumps({"seen": seen[-SEEN_KEEP:]}))
    tmp.replace(STATE_FILE)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--announce-latest", type=int, default=0, metavar="N")
    parser.add_argument("--test", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    if not GOTIFY_APP_TOKEN and not args.dry_run:
        if ENV_FILE_UNREADABLE:
            sys.exit(f"GOTIFY_APP_TOKEN manquant : {ENV_FILE} illisible, lancer avec sudo")
        sys.exit("GOTIFY_APP_TOKEN manquant")

    if args.test:
        send({"title": "Test MercurOplay",
              "message": "Les notifications de nouvelles émissions fonctionnent.",
              "priority": GOTIFY_PRIORITY}, args.dry_run)
        return

    videos = latest_videos()
    state = load_state()
    if state is None:
        # First run: remember what's already online, optionally announcing the N latest.
        to_send = videos[:max(args.announce_latest, 0)]
        seen = [v["uuid"] for v in reversed(videos) if v not in to_send]
    else:
        seen = state.get("seen", [])
        to_send = [v for v in videos if v["uuid"] not in seen]

    # Oldest first, so the newest ends up on top in the notification shade.
    to_send = list(reversed(to_send))[-MAX_PER_RUN:]
    for video in to_send:
        send(build_message(video), args.dry_run)
        seen.append(video["uuid"])
    # Also mark anything skipped by the cap as seen.
    seen += [v["uuid"] for v in videos if v["uuid"] not in seen]

    if not args.dry_run:
        save_state(seen)


if __name__ == "__main__":
    main()
