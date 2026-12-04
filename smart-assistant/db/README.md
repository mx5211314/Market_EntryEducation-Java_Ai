# MySQL 建表与升级

脚本面向 MySQL 8.0 / 8.4，使用 InnoDB、utf8mb4。新库和已有库都按 V001 → V002 执行；两份脚本可以重复执行。应用仍保持 `spring.sql.init.mode=never`，启动时不会擅自修改数据库。

## 执行步骤

1. 升级已有库前先备份，并在停止写入后执行；首次安装则先创建空数据库。
2. 使用有 CREATE TABLE、ALTER、INDEX、CREATE ROUTINE、ALTER ROUTINE、EXECUTE 权限的数据库账号进入 MySQL 客户端，选择目标库。
3. 依次执行两份脚本。下例在项目根目录启动客户端，密码由客户端交互输入：

```console
mysql --default-character-set=utf8mb4 -h 127.0.0.1 -P 3306 -u your_migration_user -p
```

```sql
CREATE DATABASE IF NOT EXISTS invest_edu CHARACTER SET utf8mb4;
USE invest_edu;
SOURCE smart-assistant/db/migrations/V001__create_tables.sql;
SOURCE smart-assistant/db/migrations/V002__upgrade_existing_tables.sql;
```

按配置调整端口、数据库名和脚本路径。模板默认端口为 3305；本地 Docker 常见端口是 3306，以实际连接为准。执行过程中出现错误即停止检查，不能加 `--force` 忽略失败。

V001 创建缺失表，包含 `article_read`、`kb_vector_ref`、`content_audit_log`。V002 检查 `information_schema`，补齐已有表缺失的实体字段和查询索引，不覆盖已存在的列定义。旧测评缺少有效期时保持 NULL，应用要求重新测评；不会自动续期。审核日志保留操作前的内容快照，原记录被编辑或删除后日志仍保留。

脚本不写入账号、密码或演示持仓。题库沿用 `RiskAssessmentService` 的空库初始化逻辑。

## 已有库的边界

- 已有列类型与 V001 不一致时不会自动改类型；需要先对照 `SHOW CREATE TABLE` 检查，避免未经核对的类型转换。
- `article_read(user_id, article_id)` 和 `chat_session(session_id)` 有唯一约束。如果旧库存在重复值，增加索引将报错，需要先确认哪些历史记录应保留。脚本不会自行删重。
- MySQL DDL 会隐式提交。部分失败后可以修正问题并重跑；需要整体回退时使用迁移前备份。
- 正式库需要单独配置备份和审核日志保留期限。

## 可重复验证

项目根目录运行：

```powershell
./tools/test-mysql.ps1
```

脚本启动随机名称、随机本地端口的 MySQL 8.4 容器，使用 tmpfs，不连接现有数据库。验证空库初始化、旧表升级、重复执行、原数据保留、列与索引一致性、阅读去重；随后在真实 MySQL 上执行全部后端测试，结束后删除测试容器。模型和向量库保持 Mock。

```powershell
# 仅检查 SQL
./tools/test-mysql.ps1 -MigrationsOnly

# 其他机器显式指定本机工具
./tools/test-mysql.ps1 -JdkPath 'C:/Java/jdk-21' -MavenPath 'C:/Maven/bin/mvn.cmd'
```

后端日志保存到 `smart-assistant/target/mysql-functional-improvements.log`。普通 `mvn test` 仍默认使用 H2，只有测试脚本设置的进程环境才会切换到临时 MySQL。
