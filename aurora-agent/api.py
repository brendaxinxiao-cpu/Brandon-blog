import asyncio
import json
import os
import secrets
from collections import OrderedDict
from contextlib import asynccontextmanager, aclosing

from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field, ConfigDict

from agent import HelloAgentsLLM, reply


@asynccontextmanager
async def lifespan(app):
    app.state.token = os.environ.get("AURORA_AGENT_TOKEN", "").strip()
    if not app.state.token:
        raise RuntimeError("请配置 AURORA_AGENT_TOKEN")
    app.state.sessions = OrderedDict()
    app.state.active = set()
    async with HelloAgentsLLM() as llm:
        app.state.llm = llm
        yield


app = FastAPI(lifespan=lifespan)


class Chat(BaseModel):
    model_config = ConfigDict(str_strip_whitespace=True, extra="forbid")
    user_id: int = Field(gt=0)
    session_id: str = Field(pattern=r"^[a-zA-Z0-9_-]{1,64}$")
    message: str = Field(min_length=1, max_length=2000)


def event(name, **data):
    return f"event: {name}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


@app.post("/api/v1/agent/chat")
async def chat(body: Chat, authorization: str = Header(default="")):
    state = app.state
    if not secrets.compare_digest(authorization.encode(), f"Bearer {state.token}".encode()):
        raise HTTPException(401)
    key = (body.user_id, body.session_id)
    if key in state.active:
        raise HTTPException(409, "该会话正在生成回答")
    state.active.add(key)

    async def stream():
        history = list(state.sessions.get(key, []))
        try:
            yield ": ready\n\n"
            async with asyncio.timeout(55), aclosing(reply(state.llm, history, body.message)) as chunks:
                async for chunk in chunks:
                    yield event("message", content=chunk)
            state.sessions[key] = history
            state.sessions.move_to_end(key)
            if len(state.sessions) > 128:
                state.sessions.popitem(last=False)
            yield event("done")
        except Exception:
            yield event("error", code="model_error")
        finally:
            state.active.discard(key)

    return StreamingResponse(stream(), media_type="text/event-stream",
                             headers={"Cache-Control": "no-store", "X-Accel-Buffering": "no"})
