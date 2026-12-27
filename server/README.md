# Running your own Strength Phone server

This is an unofficial server written from the mod's client code. It is separate from your
Minecraft server: nothing gets installed there, and the mod stays client side only.
Everyone who should be able to reach each other must use the same server.

## What you need
- A Linux VPS with a public IPv4 address (Ubuntu 24.04 in these steps). 1 GB RAM is enough for friends.
- A domain name, for example `phone.example.com`, with an A record pointing at the VPS.
  If you use Cloudflare DNS, set the record to "DNS only" (grey cloud), or calls will fail.

## 1. Install
```bash
curl -fsSL https://deb.nodesource.com/setup_22.x | sudo bash -
sudo apt install -y nodejs coturn caddy
node -v   # must be 22 or newer
```

## 2. Copy the server
From this `server` folder, uploaded to the VPS:
```bash
sudo useradd --system --no-create-home strenthphone
sudo mkdir -p /opt/strenthphone
sudo cp server.js ws.js slither.js store.js /opt/strenthphone/
sudo cp deploy/strenthphone.env /etc/strenthphone.env
sudo cp deploy/strenthphone.service /etc/systemd/system/
sudo cp deploy/Caddyfile /etc/caddy/Caddyfile
sudo cp deploy/turnserver.conf /etc/turnserver.conf
sudo chmod 600 /etc/strenthphone.env
```

## 3. Edit three files
Make a secret with `openssl rand -hex 32`.

| File | Change |
|---|---|
| `/etc/strenthphone.env` | `ALLOWED_PLAYERS`, `ADMIN_PLAYERS`, `TURN_HOST`, `TURN_SECRET` |
| `/etc/caddy/Caddyfile` | your domain |
| `/etc/turnserver.conf` | `realm`, `static-auth-secret` (same secret), `external-ip` |

## 4. Open the firewall
In your host's firewall panel, and in `ufw` if you use it, allow:
`80/tcp`, `443/tcp`, `3478/udp`, `49152-65535/udp` (and keep your SSH port open).

## 5. Start
```bash
sudo systemctl daemon-reload
sudo systemctl enable --now strenthphone
sudo systemctl enable coturn
sudo systemctl restart coturn caddy
curl https://phone.example.com/health      # {"ok":true}
journalctl -u strenthphone -f              # live log
```

## 6. Point the mod at it (every player)
Start Minecraft once with the new jar, close it, then edit `.minecraft/config/strenthphone-server.json`:
```json
{
  "serverUrl": "https://phone.example.com",
  "turnHost": ""
}
```
- `serverUrl` empty means the original servers.
- `turnHost` is only needed if coturn runs on a different hostname from `serverUrl`.
- `http://` is accepted only for `localhost` / `127.0.0.1`.

Restart Minecraft, open the phone (`P`), and send a friend request in Contacts. The other
player must have opened the game with this server at least once before you can add them.

## Good to know
- Messages, photos and voice notes are end-to-end encrypted by the mod. The server can see who
  talks to whom and when. MineTok videos and comments are not encrypted.
- Offline messages, photos and voice notes are deleted after 30 days.
- Back up `/var/lib/strenthphone`.
- Outside your server, the mod still contacts Mojang (login) and mc-heads.net / minotar.net (avatars).
- Contacts and chat history saved on your PC are not separated per server.

## Testing on your own PC
`node server.js`, then set `serverUrl` to `http://127.0.0.1:8787`. Calls need coturn.

## Adding features later
- New HTTP endpoint: add a `route(...)` line in `server.js`.
- New live event: handle it in `onFrame` in `server.js`, and in `handleWsEvent` in the mod's `RelayClient.java`.
- Each Minecraft version has its own copy of the source, so mod changes must be made in each folder.
