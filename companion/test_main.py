"""Run with python -m unittest in companion/. Uses disposable accounts and no media."""
import os
import unittest
from unittest.mock import patch

import httpx

os.environ.update(DOWNTIFY_URL="http://fixture", PUFF_DB=":memory:")
import main


class SocialTest(unittest.IsolatedAsyncioTestCase):
    async def test_sharing_and_room_permissions(self):
        async def identity(request):
            self.assertEqual(request.url.path, "/api/me")
            uid = int(request.headers["Authorization"].split()[-1])
            return httpx.Response(200, json={"user": {"id": uid, "username": f"user{uid}"}})

        client = httpx.AsyncClient
        transport = httpx.ASGITransport(app=main.app)
        async with client(transport=transport, base_url="http://test") as api:
            async def send(uid, action, status=200, **fields):
                result = await api.post("/api/puffdeck", headers={"Authorization": f"Bearer {uid}"},
                                        json=dict(action=action, **fields))
                self.assertEqual(result.status_code, status, result.text)
                return result.json()

            def upstream(**kwargs):
                return client(transport=httpx.MockTransport(identity), **kwargs)

            with patch.object(main.httpx, "AsyncClient", upstream):
                friend = await send(2, "friends")
                await send(1, "invite", code=friend["code"])
                await send(1, "send", 403, peer=2, track="a")
                await send(2, "accept", peer=1)
                await send(1, "send", peer=2, track="a")
                self.assertEqual((await send(2, "friends"))["inbox"][0]["track"], "a")
                self.assertFalse((await send(3, "friends"))["inbox"])
                room = await send(1, "host", track="a", playing=True, position=1234)
                code = room["code"]
                await send(3, "poll", 403, code=code)
                joined = await send(2, "join", code=code)
                self.assertGreaterEqual(joined["position"], 1234)
                await send(2, "pulse", 403, code=code)
                await send(2, "add", code=code, track="b")
                pulse = await send(1, "pulse", code=code, track="a")
                self.assertEqual(pulse["pending"], [{"id": 1, "track": "b"}])
                await send(1, "pulse", code=code, track="a", ack=1, queue=["b"])
                poll = await send(2, "poll", code=code)
                self.assertFalse(poll["pending"])
                self.assertFalse(poll["playing"])
                self.assertEqual(poll["queue"], ["b"])
                await send(1, "leave", code=code)
                await send(2, "poll", 404, code=code)
                await send(1, "remove", peer=2)
                await send(2, "send", 403, peer=1, track="b")
