# 部署与恢复

本目录提供单机 Docker Compose 部署基础。2026-12-05 已验证前端镜像、Nginx 页面及接口代理、独立 MySQL 迁移与 67 项后端测试；真实百炼、Milvus、Elasticsearch 和整套生产启动尚未验收。

## 配置与启动

在本目录复制 .env.example 为 .env，填写数据库密码、至少 64 字符的随机 JWT_SECRET、DASHSCOPE_API_KEY、实际可用的 CHAT_MODEL 和外部访问地址 FRONTEND_URL。生产配置缺失时应用拒绝启动。配置文件与备份已加入 Git 忽略规则。

首次安装还需填写 BOOTSTRAP_ADMIN_USERNAME 和至少 12 字符的 BOOTSTRAP_ADMIN_PASSWORD；应用在没有启用的管理员时创建该账号。创建成功后清空这两个变量并重新创建后端容器。

如使用已有检索服务，填写其可从容器网络访问的主机、端口、集合/索引名称和 embedding 维度，然后依次执行 docker compose build、docker compose up -d、docker compose ps。

如使用提供的独立检索服务，同时设置 MINIO_USER、MINIO_PASSWORD，再执行 docker compose -f compose.yml -f compose.search.yml up -d --build。可选检索服务尚未进行运行及版本维护验收，正式采用前需核对兼容性与维护状态。

MySQL 首次空卷启动会执行 V001；已有数据库须按照 ../smart-assistant/db/README.md 备份并执行相应迁移。Compose 不会自动迁移已有业务库。数据库、上传文件和检索数据分别使用持久化卷。

默认只在宿主机 127.0.0.1:8080 提供网站。参考 edge.conf.example 配置外层 Nginx 的域名和 HTTPS 证书，再代理到该端口。公网地址必须使用 HTTPS。网页 /healthz 仅检查前端，后端 readiness 检查应用和数据库；不代表模型或检索已经可用。

Docker Hub 不可访问时，可在构建中传入 NODE_IMAGE、MAVEN_IMAGE、JRE_IMAGE 指定可访问的镜像源。

## 备份与恢复

在没有写入的维护窗口执行 sh backup.sh。脚本生成数据库 SQL 和上传目录压缩包；两份文件之间没有跨服务事务，持续写入时不能保证它们属于同一时点。复制到另一台机器后再确认备份完成。

恢复前停止后端写入，将 SQL 导入独立空库、将图片恢复到对应上传卷，核对用户、文章、日记、聊天和图片后再切换。备份脚本及恢复流程尚未实测。检索索引需单独备份或重新生成。

发布前记录 RELEASE_TAG、数据库版本和配置，将已经验收的镜像用于发布；保留上一版镜像以便回退。不要删除数据卷来处理启动故障。旧库迁移和数据恢复须在目标环境另行执行。

## 当前限制

AI 并发、登录限速和分析缓存都位于单个进程；多实例部署需要共享状态或在入口统一控制。模型用量也只统计当前进程，重启清零。GitHub/微信登录只有填写有效配置时开放，实际提供方回调尚未验收。

DATA_INIT_ENABLED 默认关闭。启用前确认真实模型额度、检索集合和维度，并在真实服务中检查文档向量化和检索结果。
