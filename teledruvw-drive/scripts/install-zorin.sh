#!/usr/bin/env bash
set -euo pipefail

# One-command installer & launcher for Zorin OS / Ubuntu 24.04 (x86_64)
AUTOSTART=0
CACHE_GB=2
while [[ $# -gt 0 ]]; do
  case "$1" in
    --autostart)
      AUTOSTART=1
      shift
      ;;
    --cache-gb)
      CACHE_GB="${2:-2}"
      shift 2
      ;;
    *)
      shift
      ;;
  esac
done

BIN_DIR="$HOME/.local/bin"
BIN_PATH="$BIN_DIR/teledruvw-drive"
CFG_DIR="$HOME/.config/teledruvw-drive"
MOUNT_DIR="$HOME/TeledruvwDrive"

mkdir -p "$BIN_DIR" "$CFG_DIR" "$MOUNT_DIR"

if ! command -v fusermount3 >/dev/null 2>&1 && ! command -v fusermount >/dev/null 2>&1; then
  echo "Installing fuse3 (required for mounting ~/TeledruvwDrive)..."
  sudo apt-get update -y && sudo apt-get install -y fuse3
fi

if [[ -f "./teledruvw-drive" ]]; then
  cp "./teledruvw-drive" "$BIN_PATH"
elif [[ ! -x "$BIN_PATH" ]]; then
  echo "Downloading latest teledruvw-drive Linux x86_64 release binary..."
  curl -fL "https://github.com/sakiburrahman263967/teledruvw-/releases/latest/download/teledruvw-drive-linux-x86_64.tar.gz" \
    | tar -xz -C "$BIN_DIR"
fi
chmod +x "$BIN_PATH"

"$BIN_PATH" init-config

if [[ "$CACHE_GB" =~ ^[0-9]+$ ]] && [[ "$CACHE_GB" -ge 1 ]]; then
  CACHE_BYTES=$((CACHE_GB * 1024 * 1024 * 1024))
  CFG_FILE="$CFG_DIR/config.toml"
  if [[ -f "$CFG_FILE" ]]; then
    sed -i "s/^cache_limit_bytes = .*/cache_limit_bytes = $CACHE_BYTES/" "$CFG_FILE" || true
  fi
fi

if [[ "$AUTOSTART" -eq 1 ]]; then
  mkdir -p "$HOME/.config/autostart"
  cat > "$HOME/.config/autostart/teledruvw-drive.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=TeledruvwDrive
Comment=Mount Teledruvw personal cloud drive at login
Exec=$BIN_PATH mount
Terminal=false
X-GNOME-Autostart-enabled=true
EOF
  echo "Enabled optional auto-start on login."
else
  rm -f "$HOME/.config/autostart/teledruvw-drive.desktop"
  echo "Auto-start on login is OFF (pass --autostart to enable)."
fi

nohup "$BIN_PATH" mount >/tmp/teledruvw-drive.log 2>&1 &
sleep 1
echo "Started TeledruvwDrive -> $MOUNT_DIR (log: /tmp/teledruvw-drive.log)"
echo "Check status: $BIN_PATH status"
