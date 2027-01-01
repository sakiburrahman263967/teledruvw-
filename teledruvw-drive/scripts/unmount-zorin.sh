#!/usr/bin/env bash
set -euo pipefail

MOUNT_DIR="${1:-$HOME/TeledruvwDrive}"

if command -v fusermount3 >/dev/null 2>&1; then
  fusermount3 -u "$MOUNT_DIR" 2>/dev/null || true
elif command -v fusermount >/dev/null 2>&1; then
  fusermount -u "$MOUNT_DIR" 2>/dev/null || true
fi

pkill -f "teledruvw-drive mount" 2>/dev/null || true
echo "Stopped and unmounted $MOUNT_DIR"
