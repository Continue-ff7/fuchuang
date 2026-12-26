# 赴场 · 第一版

独立创建的同城文娱活动平台，参考黑马点评的学习方向。Java 单体后端与 Vue 用户端、主办方工作台在本项目内。

学习当前详情查询与缓存完整链路，先看 [活动详情缓存全流程学习手册](docs/活动详情缓存全流程学习手册.md)：包含源码入口、普通/热门策略、启动预热、后台重建、更新失效、版本保护和流程图。

最新 A/B 阶段见 [Caffeine 多级缓存学习](docs/第四步AB：Caffeine多级缓存学习.md)：热门基础详情增加本地短缓存，并衔接逻辑过期、后台刷新与编辑后双层失效。

## 早鸟票异步下单

[赴场秒杀实战](docs/赴场秒杀实战.md) 包含 V4 迁移、MQ 连接、代码调用、补偿和验收。普通票同步，秒杀票提交申请后立即异步投递。

## 已实现

- 手机号密码与短信验证码登录。用户保存在 MySQL，随机 Token 与用户信息保存在 Redis Hash，访问续期、退出失效。
- 活动分类和搜索、活动详情、场馆信息、独立票种、余票与限购展示。
- 已发布活动基础详情使用 Redis String 缓存，支持短期空值、随机 TTL 和事务提交后失效；实时票务数据仍查库。学习与验证步骤见 [第一步：活动详情缓存](docs/第一步：活动详情缓存.md)。
- 详情缓存未命中时通过 Redisson 按活动 ID 互斥重建，获取锁后二次检查缓存，等待超时返回可重试提示。Redis/锁故障时不无保护回源，见 [第二步：Redisson 互斥重建](docs/第二步：Redisson互斥重建.md)。
- 平台精选热门展示、启动预热、逻辑过期返回旧值并后台重建，以及失效版本保护防止旧查询回填。通过 HOT_EVENT_IDS 选择活动，见 [第三步：热门活动与逻辑过期](docs/第三步：热门活动与逻辑过期.md)。
- 热门活动基础详情增加 Caffeine 一级缓存，默认容量 1000、短 TTL 5 秒，截止时间不超过逻辑过期时间；编辑提交后清理本机和 Redis，并防止本机旧查询回填。
- 主办方创建活动草稿、发布、查询自己的活动和订单。
- 主办方编辑未结束活动的介绍，支持最新内容回显、字段与归属校验、提交后删除缓存和下次详情查询重建；有待支付/已支付订单时限制场地变更。见 [编辑与缓存更新验证](docs/主办方编辑与缓存更新验证.md)。
- 草稿和从未产生订单的未结束活动支持修改活动及售票时间；有历史订单时禁止直接改期。已结束活动可复制为独立新草稿，沿用票种配置并重置可用库存，见 [活动时间修改与过期复制](docs/活动时间修改与过期复制.md)。
- 同步购票、数据库事务预占库存、限购、请求编号幂等、库存流水。
- 模拟支付，支付后按数量生成独立电子票，前端展示二维码和票码。
- 用户取消未支付订单，Spring Task 扫描过期订单，事务内关闭与释放库存。
- 支付和关闭通过订单行锁协调，重复支付不重复生成票，重复关闭不重复释放。
- 主办方核销自己的票券，限制核销时间并记录核销人、时间，重复核销返回原结果。
- 前端移动端适配、异常反馈、订单倒计时和草稿发布流程。
- 前端采用路由目录、分业务 API、Axios 拦截器、Pinia 用户状态、类型定义与统一格式化，结构见 `docs/前端结构说明.md`。
- 用户与主办方权限分离。用户可购票、支付、取消和查看个人票夹；主办方可管理活动、查看自己的业务订单并核销，登录后进入工作台。双方显示默认昵称头像和身份。

本版一个活动对应一个场次，支持多个票种。后续版本扩展独立多场次。活动创建表单可在常规票之外加售早鸟票，见[赴场秒杀实战](docs/赴场秒杀实战.md)，演示数据包含早鸟票和普通票。金额以整数分存储。订单列表展示最近 100 笔，活动列表 API 每页 24 条。

## 快速启动

需要 JDK 17+、Maven 3.9+、Node.js 22+。首次构建会联网下载依赖。

在两个 PowerShell 窗口分别运行

```powershell
cd 'E:\Internship Program\fuchang'
.\deploy\start-backend.ps1
```

```powershell
cd 'E:\Internship Program\fuchang'
.\deploy\start-frontend.ps1
```

浏览器打开 http://localhost:5173 。后端监听 8081，前端通过 Vite 代理访问 `/api`。

默认使用 MySQL，登录还需要 Redis。配置 MySQL、Redis、RabbitMQ。已有库按已安装版本依次补齐 V2、V3、V4，先看[升级说明](docs/赴场秒杀实战.md)。详细步骤见 `docs/短信登录与Redis配置.md`。

| 身份 | 手机号 | 初始密码 |
|---|---|---|
| 用户 | 13800000002 | FcDemo123! |
| 主办方 | 13800000001 | FcDemo123! |
| 另一主办方，供越权验证 | 13800000003 | FcDemo123! |

`DEMO_PASSWORD` 控制首次生成账号的密码，已有账号不会被该变量修改。登录页展示的是默认提示。普通注册只能创建用户，主办方使用预置演示账号。

## 推荐演示路径

1. 用户登录，购买“今天的现场 · 核销体验场”。
2. 在票夹中模拟支付，查看二维码并复制票码。
3. 退出后登录主办方，进入工作台核销票码。
4. 再核销同一个码，查看重复核销结果。
5. 另建待支付订单，取消后检查余票恢复。
6. 主办方创建未来活动，保存草稿后发布，回到首页查看。

演示活动时间按首次启动时间生成。“核销体验场”开场为启动后 30 分钟，购票须在开场前完成。其他演示场次在未来几天，核销须等到开场前两小时。

## 使用 MySQL 保存数据

先创建空库 `fuchang`，字符集使用 `utf8mb4`。应用启动时使用 `backend/src/main/resources/schema.sql` 创建缺失的表，已有表不会自动迁移。独立 SQL 副本在 `database/schema.sql`。

```powershell
$env:DB_URL='jdbc:mysql://localhost:3306/fuchang?useSSL=false&serverTimezone=Asia/Shanghai&characterEncoding=utf8'
$env:DB_USERNAME='你的数据库用户名'
$env:DB_PASSWORD='你的数据库密码'
.\deploy\start-backend.ps1 -Profile mysql
```

也可以复制 `deploy/.env.example` 为 `deploy/.env`，填写 MySQL 密码后在 `deploy` 目录运行 `docker compose -f compose.yml up --build`。页面地址为 http://localhost:8080 。Compose 的 MySQL 宿主端口为 3307，持久化到命名卷。

## 配置

| 配置 | 默认值 | 用途 |
|---|---|---|
| SERVER_PORT | 8081 | 后端端口，修改后同步前端代理 |
| ORDER_TIMEOUT_MINUTES | 10 | 待支付订单保留时间 |
| CLOSE_SCAN_MS | 30000 | 定时关单扫描间隔 |
| TOKEN_TTL_MINUTES | 30 | Redis 登录态有效期，每次有效访问续期 |
| REDIS_HOST / REDIS_PORT | 127.0.0.1 / 6379 | Redis 地址 |
| REDIS_PASSWORD / REDIS_DATABASE | 空 / 0 | Redis 密码与库编号 |
| SEED_DEMO | true | 用户表为空时生成演示账号和活动 |
| DEMO_PASSWORD | FcDemo123! | 首次生成演示账号的密码 |

数据库存储本地上海时间，接口输出包含时区的时间值。浏览器显示以 Asia/Shanghai 为准。

## 验证

```powershell
cd backend
mvn -s ../deploy/maven-settings.xml '-Dmaven.repo.local=../.m2' test
cd ../frontend
npm run build
```

测试前需启动独立 Redis，默认端口 16379，见 `docs/短信登录与Redis配置.md`。交易集成测试覆盖重复建单和支付、取消恢复、过期支付、订单归属、核销归属及幂等、并发超卖、并发限购、支付取消竞争。H2 结果用于本地开发验证，上线 MySQL 前需要在 MySQL 重跑相同交易场景。

后端按黑马点评风格采用 Controller → Service 接口 → ServiceImpl → Mapper 分层。实体位于 entity，入参位于 dto，展示对象位于 vo。常规 CRUD 使用 MyBatis-Plus，联表查询、库存和状态更新使用 Mapper XML，事务定义在 ServiceImpl。Controller 统一返回 Result，前端请求层统一解包 data。

IDEA、VS Code 和数据库的具体配置见 `docs/开发启动指南.md`，各层职责见 `docs/后端结构说明.md`。

## 后续阶段

Redis 登录态、短信登录、详情缓存、Redisson 互斥重建和热门逻辑过期已接入。已加入 Caffeine 多级缓存、RabbitMQ 异步下单。之后加入独立多场次、场次改期取消、退款、批量通知、SSE、MinIO、体验帖、关注 Feed、签到积分和热度榜。

短信使用开发日志模式，真实供应商尚未接入。已有密码账号可使用两种登录方式；纯短信新用户尚未设置密码。当前模拟支付直接推进本地订单状态，尚未模拟第三方支付回调、退款和异常支付对账。
