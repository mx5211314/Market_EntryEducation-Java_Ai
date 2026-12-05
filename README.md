# 入市教育智慧助手

> 基于 **Spring Boot + LangChain4j + Vue 3 + MySQL + Milvus + Elasticsearch** 的金融入市教育项目

## 项目简介

面向证券入市学习者的学习辅助项目，提供风险测评、金融法规检索问答、文章学习、投资日记和基础 Agent 问答。问答检查引用是否匹配检索来源，但不代表对法规事实或整段回答作了独立验证，也不能替代正式法律意见。模拟组合页面暂不可用，内容审核由管理员人工处理。

---

## 核心功能

| 模块 | 说明 |
|------|------|
| **风险测评** | 按当前题库评分并记录测评有效期 |
| **法规学习与问答** | Milvus 向量检索与 Elasticsearch BM25 关键词检索，embedding 粗排；可选外部精排。来源检查不等于事实核验 |
| **投资日记** | 记录投资决策与复盘；编辑后重新进入待审核 |
| **人工内容审核** | 管理员可审核日记和问答，保留操作原因及历史快照；未接通自动审核 |
| **聊天历史** | 支持游标分页，并限制发送到模型的历史上下文 |
| **运行观测** | Prometheus 等功能须按实际部署配置启用 |
| **模型状态与用量** | 聊天区显示真实模型或本地测试模式；后台分别记录聊天与向量调用、Token、耗时和安全错误说明，统计重启清零，账户余额尚未接入 |

---

## 技术架构

```
┌─────────────────────────────────────────────────────────────┐
│                     前端                                     │
│  Vue 3 + Vite + Pinia + Element Plus                        │
└──────────────────────────┬──────────────────────────────────┘
                           │ REST / SSE
┌──────────────────────────▼──────────────────────────────────┐
│                   后端                                       │
│  Spring Boot 3 + MyBatis-Plus + MySQL                        │
├──────────────────────────────────────────────────────────────┤
│  Agent 编排层：按请求路由至测评、检索问答或不可用模拟功能   │
├──────────────────────────────────────────────────────────────┤
│  检索层：HybridRetriever                                    │
│  ├─ Milvus 向量检索 + Elasticsearch 关键词检索 + embedding 粗排 │
├──────────────────────────────────────────────────────────────┤
│  合规层：基于检索片段检查来源字段与引用                     │
├──────────────────────────────────────────────────────────────┤
└──────────────────────────────────────────────────────────────┘
```

---

## 当前已实现能力

1. **法规检索问答**：结合 Milvus 向量检索和 Elasticsearch BM25 关键词检索，执行 HyDE 查询扩展和 embedding 粗排，并在满足条件时检查来源引用。检索或格式检查均不保证回答事实正确。
2. **聊天历史分页**：按消息游标读取，并限制模型历史条数和字符数。
3. **数据库迁移脚本**：提供新库初始化、旧库升级和独立 MySQL 验证工具；生产库须备份后手动迁移。
4. **人工内容审核**：记录管理员、原因、版本和内容快照；内容变更时拒绝过期页面的审核请求。
5. **身份与输入校验**：覆盖 JWT 账号绑定、测评整数答案和用户会话归属等。
6. **验证范围**：后端测试使用 H2 与独立 MySQL 容器，前端有功能测试和构建；不等于真实外部模型、账号或生产验收。

---

## 快速开始

### 环境要求

| 组件 | 版本 | 说明 |
|------|------|------|
| JDK | 21+ | GraalVM 推荐 |
| Maven | 3.9+ | |
| MySQL | 8.0+ | 建表与升级脚本见 `smart-assistant/db/migrations/`，执行说明见 `smart-assistant/db/README.md` |
| Milvus | 2.4+ | 集合名称和 embedding 维度须与运行配置相符 |
| Elasticsearch | - | BM25 关键词检索；索引与映射须按运行配置核对 |
| DashScope API | - | 对话和 embedding 模型须与运行配置相符 |
| (可选) 外部 Reranker | - | 需要独立部署并配置 `rerank.enabled=true`、`base-url` 和模型 |

### 后端启动

```bash
cd smart-assistant

# 1. 配置 application.yml 或环境变量，并配置模型、JWT、Milvus、Elasticsearch
# Windows PowerShell：复制 src/main/resources/application-example.yml 为 application.yml
# 常用环境变量：DB_USERNAME, DB_PASSWORD, DASHSCOPE_API_KEY, JWT_SECRET
# 启动前执行 db/migrations/V001、V002，详见 db/README.md

# 2. 编译打包
mvn -DskipTests package

# 3. 运行
java -jar target/smart-assistant-0.0.1-SNAPSHOT.jar
# 后端默认端口为 8081：http://localhost:8081
```

默认端口由 `smart-assistant/src/main/resources/application.properties` 设置，配置模板也使用 8081。可通过 `SERVER_PORT` 环境变量修改；如果本地已有 `application.yml`，请同步其中的 `server.port`。

### 前端启动

使用 Node.js 20.19.0 或更高版本；组件按需引入插件要求该版本。

```bash
cd fronted
npm install
npm run dev
# 访问 http://localhost:5173
```

前端开发服务将 `/api` 和 `/uploads` 转发到 `http://localhost:8081`。如果修改后端端口，请在运行 `npm run dev` 前设置 `VITE_API_PROXY_TARGET` 为对应的后端地址，例如 PowerShell：`$env:VITE_API_PROXY_TARGET='http://localhost:18082'`。修改环境变量后需重启前端开发服务。

GitHub 和微信的默认回调地址也使用 8081。已配置第三方登录时，请同步提供方后台的回调地址；自定义地址分别使用 `GITHUB_REDIRECT_URI` 和 `WECHAT_REDIRECT_URI` 环境变量。

### 环境变量示例

```bash
export DB_USERNAME=root
export DB_PASSWORD=your_password
export DASHSCOPE_API_KEY=sk-xxx
export JWT_SECRET=your_jwt_secret_32_chars_min
export GITHUB_CLIENT_SECRET=xxx   # 可选，GitHub 登录
# Reranker 如需启用，请在 application.yml 配置 rerank.enabled、base-url 和 model。
# GitHub 或微信登录时，按 application-example.yml 配置对应 OAuth 环境变量。
```

---

## 主要 API

| 接口 | 方法 | 说明 |
|------|------|------|
| `/api/chat` | POST | 同步问答（含会话持久化） |
| `/api/chat/stream` | POST | SSE 流式问答 |
| `/api/chat/status` | GET | 登录后读取回复模式；不返回密钥、调用统计或账户信息 |
| `/api/admin/model/status` | GET | 仅管理员查看本次运行的模型状态和调用统计，读取不会触发模型调用 |
| `/api/agent/guidance` | POST | 兼容旧返回格式，内部统一调用新版 Agent |
| `/api/agent/graph` | POST | Agent 状态图；模拟组合功能不可用 |
| `/api/session/{sessionId}/messages/page` | GET | 聊天历史游标分页，支持 `beforeId` 和 `pageSize` |
| `/api/admin/diary/list`、`/api/admin/chat/list` | GET | 日记与问答人工审核列表 |
| `/api/admin/diary/{id}/audit`、`/api/admin/chat/{id}/audit` | PUT | 通过或驳回，须提交 `contentVersion`，驳回必填原因 |
| `/api/admin/content-audit/logs` | GET | 查看审核操作记录与当时内容快照 |
| `/api/user/assessment/questions` | GET | 风测题库 |
| `/api/user/assessment/submit` | POST | 提交风测答案 |

接口通过 Spring MVC Controller 提供；项目未集成 Swagger/Knife4j 自动 API 文档。

---

## 项目结构

```
Demo/
├── fronted/                    # Vue 3 前端
│   ├── src/
│   │   ├── views/             # 页面：ChatView, InvestmentDiaryView 等
│   │   ├── api/               # 接口封装
│   │   └── components/        # MarkdownRenderer 等
│   └── vite.config.js
│
└── smart-assistant/            # Spring Boot 后端
    ├── src/main/java/com/investedu/smartassistant/
    │   ├── agent/             # InvestmentAgentGraph、GraphState
    │   ├── retriever/         # Milvus + Elasticsearch 混合检索
    │   ├── service/           # 问答、风险测评、审核和文章索引等业务
    │   ├── mcp/               # 示例资源，不代表已连接真实券商或行情
    │   ├── controller/        # REST Controller
    │   ├── entity/            # 实体类
    │   └── config/            # AiConfig, SecurityConfig...
    └── src/main/resources/
        └── application.yml
```

---

## 关键配置说明

### Rerank 重排（可选，提升检索精度）

```yaml
rerank:
  enabled: true                          # 默认 false
  base-url: http://localhost:8000/v1/rerank
  api-key: ${RERANK_API_KEY:}
  model: BAAI/bge-reranker-v2-m3
```

> 本地部署推荐：`docker run -p 8000:8000 ghcr.io/flag-open/flag-embedding:bge-reranker-v2-m3`

### 第三方接入

GitHub 和微信登录、BGE Reranker、Milvus 及 Elasticsearch 的实际接入取决于有效配置和可访问的外部服务。MCP 目录中的数据资源为示例实现，不代表真实券商持仓或行情已接通；生产部署前须在隔离环境完成接入与安全验收。

---

## 监控与可观测

- **Prometheus**：`/actuator/prometheus`（需 `management.endpoints.web.exposure.include=prometheus`）
本仓库未附带 Grafana 仪表板。Actuator、Prometheus 及外部链路追踪须按部署环境的配置分别启用和验证。

---

## 部署建议

| 场景 | 建议 |
|------|------|
| 开发/演示 | 在隔离环境配置并运行 MySQL、Milvus、Elasticsearch 与应用 |
| 生产 | 参考 [部署与恢复](deploy/README.md) 配置 Compose、HTTPS、持久化及备份；完成真实外部服务和恢复验收后发布 |

---

## 贡献指南

1. Fork 本仓库
2. 新建分支 `feat/xxx` 或 `fix/xxx`
3. 提交 PR；涉及业务改动时附上相应回归测试与验证结果。
4. 合并前由维护者审查改动。

---

## 许可证

仓库根目录未包含单独的 `LICENSE` 文件。使用、修改或再发布前，请先确认该项目适用的许可。

---

## 问题与反馈

请通过[GitHub Issues](https://github.com/mx5211314/Market_EntryEducation-Java_Ai/issues)报告问题，并附上复现步骤、相关日志和运行环境；切勿提交密码、令牌或其他凭据。
