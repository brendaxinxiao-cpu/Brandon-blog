import json
import unittest
from unittest.mock import patch

import httpx
from fastapi.testclient import TestClient

from api import app

ENV = dict(LLM_API_KEY="fake", LLM_MODEL_ID="gpt-4o-mini",
           LLM_BASE_URL="http://localhost:9001/v1", AURORA_AGENT_TOKEN="test")


class AgentTest(unittest.TestCase):
    @patch.dict("os.environ", ENV)
    def test_stream(self):
        calls = []

        async def model(transport, request):
            calls.append(json.loads(request.content)["messages"])
            chunks = [{"choices": [{"index": 0, "delta": {"content": word},
                                    "finish_reason": None}]} for word in ("你好", "呀")]
            chunks.append({"choices": [{"index": 0, "delta": {}, "finish_reason": "stop"}]})
            data = "".join(f"data: {json.dumps(c)}\n\n" for c in chunks) + "data: [DONE]\n\n"
            return httpx.Response(200, text=data, headers={"Content-Type": "text/event-stream"})

        with patch.object(httpx.AsyncHTTPTransport, "handle_async_request", model), TestClient(app) as client:
            path = "/api/v1/agent/chat"
            body = dict(user_id=1, session_id="first", message="你好")
            self.assertEqual(client.post(path, json=body).status_code, 401)
            client.headers["Authorization"] = "Bearer test"
            for user, session in [(1, "first"), (1, "first"), (2, "first"), (1, "other")]:
                payload = dict(body, user_id=user, session_id=session)
                if not calls:
                    payload["passages"] = [dict(articleId=42, title="示例", position=0, content="检索片段ABC")]
                result = client.post(path, json=payload)
                self.assertIn("event: done", result.text)
                self.assertIn("你好", result.text)
            self.assertIn("检索片段ABC", calls[0][-1]["content"])
            self.assertNotIn("检索片段ABC", str(calls[1]))
            self.assertEqual(calls[1][1]["content"], "你好")
            self.assertIn("小极光", calls[0][0]["content"])
            self.assertEqual([len(c) for c in calls], [2, 4, 2, 2])
            self.assertEqual(calls[1][-2]["content"], "你好呀")
