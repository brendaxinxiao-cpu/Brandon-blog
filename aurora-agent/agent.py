import asyncio
import json
from contextlib import aclosing
from pathlib import Path

from dotenv import load_dotenv
from hello_agents import HelloAgentsLLM, SimpleAgent
from hello_agents.context.token_counter import TokenCounter
from hello_agents.core.components import AgentComponents
from hello_agents.core.message import Message
from hello_agents.core.streaming import StreamEventType

ROOT = Path(__file__).resolve().parent
load_dotenv(ROOT / ".env")
PERSONA = (ROOT / "personality.md").read_text(encoding="utf-8")


class LocalCounter(TokenCounter):
    """Use the framework's character estimate without fetching tokenizer files."""

    def _get_encoding(self):
        return None


async def reply(llm, history: list[Message], text: str, passages=None):
    agent = SimpleAgent(
        "Aurora", llm, system_prompt=PERSONA, enable_tool_calling=False,
        components=AgentComponents(token_counter=LocalCounter()),
    )
    for message in history:
        agent.add_message(message)
    prompt = text
    if passages:
        prompt = json.dumps({"question": text, "passages": passages}, ensure_ascii=False)
    parts = []
    async with aclosing(agent.arun_stream(prompt)) as events:
        async for event in events:
            if event.type == StreamEventType.LLM_CHUNK:
                chunk = event.data["chunk"]
                parts.append(chunk)
                yield chunk
    if not parts or agent.last_run.status != "completed":
        raise RuntimeError("模型未完成回答")
    history.extend([Message(text, "user"), Message("".join(parts), "assistant")])
    del history[:-12]


async def main():
    history = []
    async with HelloAgentsLLM() as llm:
        while True:
            try:
                text = input("你 > ").strip()
            except EOFError:
                return
            if text == "/exit":
                return
            if text == "/clear":
                history.clear()
                continue
            if not text:
                continue
            print("小极光 > ", end="")
            try:
                async for chunk in reply(llm, history, text):
                    print(chunk, end="", flush=True)
            except Exception as exc:
                print(f"请求失败（{type(exc).__name__}），请检查模型配置和网络。", end="")
            print()


if __name__ == "__main__":
    asyncio.run(main())
