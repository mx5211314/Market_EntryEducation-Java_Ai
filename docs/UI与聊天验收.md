# UI 与聊天验收

验收日期：2026-12-04（Asia/Shanghai）。本轮主要检查聊天页，使用真实前端、Spring Boot HTTP 接口、JWT 和 H2 内存库；外部模型与向量检索使用本地替身。

## 已修复的问题

| 问题 | 修改 | 验证 |
| --- | --- | --- |
| 用户消息的浅蓝底配白字不够清晰 | `fronted/src/views/ChatView.vue` 将用户气泡背景改为 `#245f9e` | 浏览器计算样式为 `rgb(36, 95, 158)`，白字对比度约 6.55:1；粗体、引用、行内代码保持白色 |
| 回复失败后草稿恢复，但输入框未获得焦点 | 先解除发送中的禁用状态，再等待 DOM 更新、恢复草稿并聚焦 | 实际浏览器确认草稿保留、输入框启用且为当前焦点；前端回归覆盖先启用再聚焦 |
| “复制”是无法用键盘操作的文字 | 改成原生按钮，增加名称和焦点边框，消息获得焦点时显示操作栏 | 浏览器中按钮可聚焦，按 Enter 后显示“已复制” |

本轮保留了此前已有的手机导航、会话侧栏、示例问题和回复状态提示；上述项目经过本次浏览器复验。

## 浏览器检查结果

- 桌面 `1440 × 900`：会话侧栏、内容限宽、输入区域和深色用户气泡显示正常，失败后可以继续发送。
- 手机 `390 × 844` 和 `360 × 640`：文档宽度等于视口宽度，无整页横向溢出；输入框和发送按钮位于可见区域。这里是浏览器视口模拟，未覆盖实体手机软键盘。
- 手机会话面板和主导航可以打开、关闭，选择会话后面板关闭。刷新后通过服务端恢复历史。
- 示例问题只填入草稿；列表、表格、引用和行内代码正常渲染。
- 回复等待状态提供“停止等待”；停止后输入恢复，当前页面丢弃旧请求的迟到响应。服务端计算可能继续，刷新历史时可能读到其最终结果。
- 检索来源链接可以打开对应文章。

## 自动化结果与边界

| 检查 | 本轮结果 |
| --- | --- |
| `node --test tests/*.test.mjs`（在 `fronted` 目录） | 55 项通过，0 失败、0 跳过 |
| `npm run build`（在 `fronted` 目录） | 通过；仍有大于 500 kB 的 chunk 提示 |
| 后端 `SmartAssistantApplicationTests#sseCompletesThroughTheSecurityFilterChain` 与 `ChatStreamTests` | 共 4 项通过，0 失败、0 错误、0 跳过 |
| `node tools/test-chat-http.mjs` | 8 项通过；首次验收和经启动脚本重建空库后的复验均通过 |
| `git diff --check` | 通过 |

HTTP 检查覆盖未登录拒绝、注册和登录、JWT 身份恢复、普通聊天、金融来源事件顺序、校验拒绝稿不发送不落库、独立错误事件、输入长度边界、跨账号会话访问拒绝。

当前 SSE 在整段生成和校验后发送正文，并非逐 token 输出。模型与检索替身仅用于验证界面和应用链路，不能据此认定真实模型、Milvus、Elasticsearch 或回答事实准确性已经验收。本轮未重新运行后端全套测试或 MySQL 测试。

## 本地复验方式

在项目根目录的 PowerShell 中启动后端，保持该终端运行：

```powershell
./tools/start-chat-acceptance.ps1
```

脚本使用 JDK 21，支持 `-JdkPath` 和 `-MavenPath` 参数。后端只监听 `127.0.0.1:8081`，使用独立 H2 内存库；遇到端口占用会报错。测试启动入口位于 `smart-assistant/src/test/java/com/investedu/acceptance/LocalAcceptanceApplication.java`，不会进入正式应用 JAR。每次重启验收后端都会清空测试账号和历史。

另一个终端启动前端：

```powershell
Set-Location fronted
npm run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

前端默认代理到 8081；如果本机设置过 `VITE_API_PROXY_TARGET`，须确认它指向本次验收后端。浏览器打开 `http://localhost:5173`，注册临时账号后登录。

在根目录执行 HTTP 验收：

```powershell
node tools/test-chat-http.mjs
```

脚本先核对本地验收文章，再创建临时账号。结构化结果保存至 `smart-assistant/target/chat-http-acceptance.json`，不包含登录令牌或密码。构建记录为 `smart-assistant/target/chat-frontend-build.log`，后端定向测试记录为 `smart-assistant/target/chat-backend-tests.log`；清理 `target` 后这些记录会消失。

## 后续优先考虑的优化

1. 精简聊天页重复信息：侧栏、聊天标题和首条欢迎消息都介绍助手；可以将新会话的介绍与示例问题集中到一个欢迎区域。
2. 调整手机输入提示：当前窄屏仍显示 Enter / Shift + Enter 的桌面说明，可缩短为“输入你的问题”，按设备提供键盘提示。
3. 整理来源和风险信息的层级：回答末尾、参考来源和输入区均有提示，可保留必要说明，通过更清晰的排版减少连续小字对正文的干扰。
4. 优化首屏资源加载：构建仍有约 0.82 MB、1.13 MB 和 1.26 MB 的压缩前 JS chunk；应先确认各页面加载路径，再按依赖拆分并比较加载表现。

这些是下一轮建议，本轮没有将其作为已实现内容。首页、测评、日记、个人中心和后台的完整视觉评审仍需单独检查。
