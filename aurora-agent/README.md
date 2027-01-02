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

本版仅保留最近 128 个会话，每个会话最近 6 轮，重启清空。使用字符估算避免下载分词表。对话会发送给所配置的模型服务，请勿输入敏感信息。尚未接入长期记忆和前端。测试模拟模型 HTTP 响应，无需密钥。

## 博客文章检索

先更新并重启 Python 服务，再部署 Spring Boot。旧版 Python 接口会拒绝新增的 passages 字段。浏览器仍向 /ai/chat 发送原有请求。命令行对话没有博客检索。

文章保存事务提交后，Java 按 Markdown 标题、段落、换行和句末优先切分，每段最多 800 个 UTF-16 代码单元，相邻窗口重叠约 100 个。Markdown 导入默认为草稿，最近 16 篇草稿的切片仅在进程内暂存。发布时正文未变即可复用。只有公开、未删除且密码为空的文章可供检索。

首次提问时，Java 从数据库加载已有公开文章，在内存中创建 Lucene 索引。后续编辑、删除和恢复会更新当前实例的索引。适用于单实例博客，多实例之间不会主动同步索引。无需数据库迁移。使用 CJKAnalyzer 和 BM25 进行词项匹配，不生成向量。

Java 用问题的前 256 个 UTF-16 代码单元检索，复核候选文章的可见性和正文后，把最多 4 条片段通过内部接口的 passages 数组传给 Python。每条含 articleId、title、position（从 0 开始）和 content。片段会随本轮提问发往配置的模型服务，原始片段不会额外写入对话历史，模型回答中可能含引文。检索失败或没有匹配时保留普通聊天。

验证时可导入含独特关键词的 Markdown 文章，公开发布后在新会话提问，核对回答引用的 /articles/文章ID。移入回收站后另开会话复测，避免之前的回答影响结果。
