# Aurora Agent V0.1

小极光的命令行和 FastAPI 服务共用 HelloAgents 1.0.1 的 SimpleAgent。人格在 personality.md 中修改，修改后重启。

## 本地运行

在 aurora-agent 目录执行，使用 Python 3.12 或 3.13。

```sh
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install -r requirements.txt
python -m unittest
cp -n .env.example .env
```

在 .env 填入模型供应商提供的 LLM_BASE_URL（OpenAI 兼容 API 根地址，不含 /chat/completions）、LLM_MODEL_ID 和 LLM_API_KEY。选择支持流式对话的模型。用 openssl rand -hex 32 生成独立的 AURORA_AGENT_TOKEN，把同一值填入 .env 和 Java 启动配置的环境变量，勿提交任何密钥。仅使用命令行时无需服务令牌。

```sh
python agent.py
```

输入 /clear 清空上下文，/exit 退出。启动 HTTP 服务用以下命令。

```sh
python -m uvicorn api:app --host 127.0.0.1 --port 8010 --workers 1
```

## 博客调用

重启 Spring Boot。Java 默认访问 http://127.0.0.1:8010，可用 AURORA_AGENT_URL 覆盖。Python 内部接口 POST /api/v1/agent/chat 只供 Java 访问，依赖 Bearer 服务令牌，勿直接对公网开放。

前端携带现有博客登录凭据，向 Java 发送 POST /ai/chat，Content-Type 为 application/json，Accept 为 text/event-stream。请求示例

```json
{"session_id":"demo_01","message":"你好，你叫什么名字？"}
```

Java 从登录态取得用户 ID。会话名限 1–64 个英文字母、数字、下划线或短横线，消息上限 2000 个 Java UTF-16 代码单元。SSE 的 message 事件读取 JSON 的 content 字段，done 表示成功，error 或缺少 done 表示失败。同一会话并发返回 409，Java 同时最多转发 8 条流。未登录返回 401，Java 未配置服务令牌返回 503。

本版仅保留最近 128 个会话，每个会话最近 6 轮，重启清空。使用字符估算避免下载分词表。对话会发送给所配置的模型服务，请勿输入敏感信息。尚未接入文章、长期记忆和前端。测试模拟模型 HTTP 响应，无需密钥。
