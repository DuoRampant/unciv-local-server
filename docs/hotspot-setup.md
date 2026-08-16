# LAN Setup Guide

This guide walks through hosting an Unciv multiplayer game on a local network
using this app. It is written from the perspective of the **host** player.

---

## 1. Install and start the server

1. Install `UncivLocalServer.apk` on the host phone.
   The first launch may ask for notification permission — allow it so the server
   status is visible while running.
2. Open **Unciv Local Server**.
3. Turn on the host phone's **Wi-Fi hotspot** (Settings → Network & internet →
   Hotspot & tethering). The host must *not* be connected to a normal Wi-Fi
   network for clients to reach it on the hotspot interface.
4. Press **Start server**. The status should change to `RUNNING`.

## 2. Get the address to share

The dashboard shows the server address, for example:

```
http://192.168.43.1:8080
```

- The IP part is the host's address **on the hotspot network**. The classically
  used `192.168.43.1` is only guaranteed on stock Android; on other devices
  (or hotspot modes) it may differ — always read it from the dashboard.
- If the dashboard shows *"No network address found"*, press **Refresh**; the
  hotspot may not be up yet.
- Use **Copy** or **Share** to send the address to the other players
  (e.g. via a messaging app).

## 3. Configure every client

On **each player's phone** (including the host):

1. Open **Unciv**.
2. Go to **Options → Multiplayer → Server address**.
3. Enter the shared address exactly, e.g. `http://192.168.43.1:8080`.
4. Press **Check connection to server**. A green confirmation means the
   handshake (`/isalive`) succeeded.

## 4. Start playing

1. On the **host's** Unciv app: **Main Menu → Multiplayer → New Multiplayer
   Game** (or continue an existing one).
2. Share the **game ID** with the other players (not the server address — the
   server address is the same for everyone).
3. Each player: **Main Menu → Multiplayer → Add multiplayer game** and paste
   the game ID.
4. Take turns. Save/load states are pushed to and pulled from the host's phone
   automatically.

> All players on the same hotspot use the **same server address** but each game
> has its **own game ID**. The server can host multiple games at once.

---

## Troubleshooting

| Symptom | Likely cause | Fix |
| --- | --- | --- |
| *Check connection* fails on clients | Wrong address | Verify the address on the host dashboard and re-type it on the client. |
| *Check connection* fails on clients | Hotspot client isolation | Some phones isolate hotspot clients from each other. Disable "AP isolation"/"Client isolation" in hotspot settings, or use a router instead. |
| *No network address found* | Hotspot not started | Enable the hotspot, then press **Refresh**. |
| Clients can connect, but host can't | Host on normal Wi-Fi | The host's client must use the same hotspot address too. |
| Server stops when app is swiped | Foreground service killed | Reopen the app and press Start; keep the notification visible. |
| Very large saves time out | Slow network / large map | Keep saves under the 100 MB cap; use smaller maps on weak phones. |
| Port already in use | Another app on port 8080 | Change the port in the dashboard (1–65535) and Save; restart clients. |

## Tips

- **Power:** keep the host plugged in for long sessions; the wake lock prevents
  the CPU from sleeping but not battery drain.
- **NAT / internet:** this app is intentionally local. If you want play across
  the internet, use a public Unciv server instead — this server must not be
  exposed to the internet (see [SECURITY.md](../SECURITY.md)).
