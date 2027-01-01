# Simply Sound companion (legacy)

For username search and conversations on Android 0.10.17 and later, use [Simply Sound Server](https://github.com/JNathan34/Simply-Sound-Server). Route `/api/puffdeck` and its subpaths to that server. The instructions below describe the older code-based companion only.

Use one instance per Downtify server. Friends and Rooms require separate signed-in accounts, a shared library and an upstream that returns a numeric user ID and username at `GET /api/me` for paired devices. Keep the same database volume tied to the same Downtify account database.

1. In this directory create `.env` with `DOWNTIFY_URL=http://downtify:8000`. Replace that example with the internal upstream reachable **from the companion container**. For a Docker DNS name, join the upstream network first. Use HTTPS across untrusted links.
2. Run `docker compose up -d --build`. The example publishes port 8098 on the host loopback interface.
3. Route **only** `/api/puffdeck` on the existing Downtify hostname to the companion. Keep the original path and Authorization header. For a host-based Caddy proxy, adapt this example inside the existing site block.

```caddy
handle /api/puffdeck {
    request_body {
        max_size 32KB
    }
    reverse_proxy 127.0.0.1:8098
}
handle {
    reverse_proxy downtify:8000
}
```

For a containerised proxy, use a shared Docker network and `puffdeck:8098` instead of host loopback. Keep the public endpoint behind TLS, limit request rates at the proxy and avoid logging authorization headers. With a subpath installation, strip the same base prefix as for Downtify.

4. Open Friends on each phone. Exchange friend codes and accept the request before sending a song. In Rooms, start a library song, create a room and give its code to a second account. **Anyone on this server with that room code can join.** Leave or end the room to disconnect.

## Data and playback

The service validates each bearer token through the configured Downtify server. It stores user IDs, names, friend codes, links and up to 100 shared song IDs per recipient in SQLite. Removing a friend clears shared entries between both accounts. Audio stays on Downtify. Run exactly one worker. Room membership, positions and queue requests live in memory and disappear on restart. A room expires after 45 seconds without a host update.

The host plays the queue. Guests follow the host position with periodic drift correction and can request library songs. Local pauses or choosing other music can disconnect a guest. Keep both apps running. Timing varies with buffering, device sleep and network latency. Use separate accounts on the same server with the same songs available.

Run `python -m unittest discover` from this directory after installing requirements to check the HTTP contract with simulated Downtify accounts.
