# ForgeX

**构建项目，组合能力，自由扩展。**

ForgeX 是一个可扩展的项目生成平台，核心模型由 **Template（模板）**、**Capability（能力）**、
**Provider（实现）**、确定性兼容解析与可复现输出组成。它不是一套固定的 Java 脚手架，也不只是
Spring Initializr。

- **Capability** 描述生成项目需要具备什么能力，例如认证、RBAC、数据权限。
- **Provider** 以声明式包的形式实现一个或多个能力。
- **Template** 定义工程结构、构建文件和命名扩展插槽。
- **Resolver** 在渲染前校验版本、兼容性与冲突。
- **Generator** 确定性地渲染、组合并打包最终工程。
- **Web UI** 通过后端 API 配置与预览，不承载生成逻辑。

![ForgeX Sprint 1 仪表盘](docs/assets/sprint1-dashboard.png)

## 当前状态

| 范围 | 状态 |
|---|---|
| Sprint 0 — 规范冻结 | **已完成。** JSON Schema、ADR、兼容矩阵、示例包、解析规则、API 契约与 CI 已冻结，见 [`specs/SPRINT0_FREEZE.md`](specs/SPRINT0_FREEZE.md)。 |
| Sprint 1 — 平台基础 | **已实现。** 模块化后端、SQLite/PostgreSQL 迁移、统一响应/Trace/异常处理、系统诊断、Server 模式 fail-closed、仪表盘与设置页。 |
| Sprint 2 — 包注册中心 | **已实现。** ZIP 安全导入、Manifest Schema + 语义校验、归档安全限制、版本不可变与幂等重导入、enable/disable/rollback/tombstone 生命周期、OFFICIAL 内置包、实时目录页面。 |
| Sprint 3 — Resolver | **已实现。** 能力目录与兼容矩阵落库、确定性版本/范围解析、能力与隐含 Provider 展开、依赖版本冲突检测、slot/文件冲突诊断、不可变的可哈希 GenerationPlan。 |
| Sprint 4 — Generator | **已实现。** 受限 FreeMarker 渲染、YAML/POM 结构化合并、托管文档块、计划清单校验、确定性报告与字节一致的 ZIP；生成的 Spring Boot + Sa-Token 项目已通过真实 Maven 构建与运行启动验证。 |
| Sprint 5 — Web 工作流 | **已实现。** 生成任务持久化与不可变计划快照、预览与 ZIP 下载 API、按 `clientRequestId` 幂等的 `POST /generations`、生成报告，以及带制品链接与文件预览的实时历史页。 |
| Sprint 6 — 构建验证与企业 Provider | **已实现。** 本地构建验证（沙箱化 Maven、日志脱敏、API 与 UI）以及完整的 Sa-Token 认证 Provider 与 JPA 模板，已用真实生成项目构建和登录/登出生命周期验证。 |
| Sprint 7 — 项目向导 | **已实现。** 十步能力优先向导（模板 → 元数据 → 运行时 → 基础设施 → 能力 → Provider → Schema 驱动配置 → Resolver 审查 → 预览 → 生成）、可保存/恢复的项目草稿、包内配置 Schema 端点，以及带下载链接、计划哈希与派生预览的结果面板。已通过真实浏览器端到端验证，向导产出的 ZIP 可通过 Maven 构建。 |

![ForgeX 项目向导 — Resolver 审查](docs/assets/sprint7-wizard-review.png)

| Sprint 8 — RBAC 与数据权限 | **已实现。** MyBatis-Plus 企业栈（`sa-token` 2.2.0、`rbac` 1.2.0、`data-scope` 1.1.0）以真实可构建、行为可验证的包交付：数据权限拦截器实现五种行级策略（豁免身份表、默认 fail-closed）、幂等授权的 RBAC 管理 API、生成项目内置策略测试。已端到端验证：生成的 `scoped-service` 可通过 Maven 构建，运行时 HTTP 行为（登录、权限校验、授权幂等、登出撤销）全部正确。 |
| Sprint 9 — 导入 UX、Docker 与安全套件 | **已实现。** 目录页新增包导入流程（ZIP → 校验报告 → 显式启用，遵循冻结线框稿）、Docker 部署文件（后端镜像、nginx 前端镜像、本地 SQLite 与服务端 PostgreSQL 双 profile compose）、安全测试套件补齐 V1 强制控制项覆盖、官方 Java Basic 模板（第二个内置模板）、MyBatis-Plus 模板的 MySQL 数据库 profile，以及定时制品保留期清理。Docker 镜像构建与两个新 family 的验收构建仍需在具备 Docker/可访问 Central 的主机上验证一次。 |
| Sprint 10 — Spring Security 认证 | **已实现。** 第二个认证 Provider（`org.forgex.auth.spring-security` 1.0.0，会话式，面向 JPA 模板），补齐双实现矩阵；两个 Provider 互声明互斥冲突，并修复了 Resolver 解析层静默去重竞争 primary 的缺陷——双 primary 冲突现在能在真实 API 路径上正确阻断（验收场景 10）。同时交付其余路线图 Provider——springdoc API 文档、与认证实现解耦的 HTTP 审计、Caffeine 缓存——全部通过生成与集成测试。 |
| Sprint 11 — 限流与浏览器 E2E | **已实现。** 导入与生成端点上的滑动窗口限流（429 `RATE_LIMITED`，补齐 SECURITY.md 最后一项未实现的强制控制），以及完整浏览器向导的 Playwright E2E 自动化（`scripts/run-e2e.sh`，headless Edge）。 |
| Sprint 12 — Web+JPA 与多模块模板 | **已实现。** `spring-boot-web-jpa`（Web + JPA + 内嵌 H2，复用全部现有 Provider）与 `java-multi-module`（聚合父 POM + core + app）两个模板，均已生成并通过集成测试；多模块测试同时覆盖嵌套目录输出的确定性，`projectKind` 增加了一个向后兼容的 schema 取值。 |
| Sprint 13 — 企业模板与 ORM 不匹配验收 | **已实现。** `spring-boot-enterprise` 模板（HikariCP 连接池、优雅停机、Actuator 探针、Dockerfile、CI）现可组合完整 V1 能力集且输出确定；验收场景 11（在非 MyBatis-Plus 的 ORM 上选择 data-scope 被阻断）已通过真实 API 覆盖。共 7 个模板：java-basic、java-multi-module、spring-boot-web、spring-boot-web-jpa、spring-boot-jpa、spring-boot-mybatis、spring-boot-enterprise。 |
| Sprint 14 — 作者工具 | **已实现。** `forge-cli` 用与服务器完全一致的流水线离线校验 provider/template 的 ZIP 或源码目录（退出码 + 供 CI 使用的 JSON 报告），`docs/PROVIDER_AUTHOR_GUIDE.md` 记录了编写、校验与导入流程——满足 V1.1 退出标准。 |
| Sprint 15 — E2E 能力与 Provider 覆盖 | **已实现。** Playwright 套件新增一条完整路径：选择能力 → 分配 Provider → Schema 驱动配置 → 审查 → 生成，并断言预览中包含 Provider 贡献的源码（2/2 场景通过）。 |
| Sprint 16 — 包签名基础 | **已实现。** Manifest 可声明分离签名（发布者 ID、密钥 ID、JCA 算法），签名覆盖去掉 signing 块后的 canonical manifest；导入流水线用 `forgex.publishers` 注册的发布者公钥验证，无效签名阻断导入。无签名包仍可导入（V2.1 配合完整信任模型改为强制）。 |
| Sprint 18 — 模板继承 | **已实现。** 受限的确定性单层继承：`extends` 将子模板的文件/slot/依赖叠加到已安装的父模板之上（同目标子覆盖、父独有保留基座），计划记录父模板摘要用于完整性校验，双层继承被阻断，并附带示例子模板（`spring-boot-web-plus`）演示该特性。 |
| Sprint 19 — 兼容性测试底座 | **已实现。** 基于 fixture 驱动的底座自动解析并生成 `examples/projects` 下的每个项目 fixture（自动导入所需包、启用 fixture 指定的精确版本、写出制品供验收构建）。新增组合只需添加一个 fixture 文件即可自动进入该测试套件。 |
| Sprint 20 — Git 源导入 | **已实现。** Provider/template 可直接从固定到完整 commit SHA 的 Git 仓库导入（`POST /api/v1/packages/git-import`，ADR-015）：受约束的 `git` 子进程（禁止凭据交互、超时、体积限制、进程树终止）、校验解析出的 SHA、确定性归档进入原有校验流水线、记录 `GIT` 来源信息，目录页新增 "From Git…" 导入流程。`file://` 源仅限本地模式。 |
| Sprint 21 — 包更新/回滚 UX | **已实现。** 目录摘要改为反映实际生效的版本（启用中的那个），而不是最新安装的版本；摘要新增 `installedVersions` 与 `updateAvailable`（存在更新的有效待启用版本）。目录页显示 "Update available" 徽标、每卡 `Versions (N)` 按钮，以及带两步确认 Enable/Roll-back 的版本面板——只暴露既有单启用版本生命周期，未把任何规则搬进前端。 |
| Sprint 22 — profile 导出/导入 | **已实现。** 向导草稿可导出为独立版本化的 JSON 文档（`format: forgex.profile`，版本 1），导入时走与直接保存一致的 Schema 校验，可选 `name` 覆盖解决重名冲突——跨实例迁移草稿无需接触数据库。 |
| Sprint 23 — starter kits 与诊断增强 | **已实现。** `forge-cli scaffold` 生成开箱即可通过校验的最小 provider/template 骨架（注释引导修改、绝不覆盖已有目录），补全"脚手架 → 校验 → git → 导入"的作者闭环。Manifest 诊断修复了消息语言跟随主机 JVM 的缺陷（固定为英文），并为缺字段给出按字段的修复提示、为 id/version 给出格式示例、为未知字段给出拼写建议。 |
| Sprint 24 — properties 合并适配器 | **已实现。** 新增第三个结构化合并 slot 类型 `config-properties`（面向 Java `.properties`，schema v1 加法变更）：确定性键排序合并、后片段覆盖语义、标准转义，贯通 manifest schema、生成计划 schema、resolver 与 generator，非法内容以 `MERGE_FAILED` 阻断。V1.1 特性清单至此全部完成。 |
| Sprint 25 — CLI 项目生成（V1.2） | **已实现。** `forge-cli generate` 用与服务器相同的 resolver、generator 和内置目录，从本地模板/provider 包与 spec 文件离线渲染项目 ZIP：spec 走 frozen schema 校验、逐行打印 resolver 诊断、阻断时退出码 1、输出文件绝不覆盖、`--json` 摘要便于脚本化。 |
| Sprint 26 — 计划对比 | **已实现。** 对两个不可变计划文档做结构化 `PlanDiff`（模板、含冻结配置的 capability、依赖、文件）；通过 `GET /api/v1/generations/{id}/compare/{otherId}` 与 `forge-cli compare-plans`（配合 `generate --emit-plan`）暴露，为"再生成 diff 预览"打好地基。 |
| Sprint 27 — 带差异预览的再生成 | **已实现。** 基于 job 持久化的 spec 两阶段再生成：预览阶段重新解析并输出计划差异（不创建任何东西），确认阶段走常规创建路径、旧 artifact 作为备份保留；历史 UI 逐文件展示差异。写入既有项目的再生成仍是 V1.3 Local Agent 的能力。 |
| Sprint 28 — Git 初始化（显式 opt-in） | **已实现。** `forge-cli generate --out-dir` 将生成项目展开到新/空目录（绝不覆盖、安全解压），显式 `--git-init` / `--git-commit "<message>"` 以受约束子进程执行本地 git；`--git-config` 提供提交身份。服务器侧写入既有项目仍是 V1.3。 |
| Sprint 29 — 历史搜索 | **已实现。** `GET /api/v1/generations?q=…` 在 SQL 层（SQLite + PostgreSQL）对 artifactId、groupId、template id、client request id 做大小写不敏感的子串过滤，可与状态过滤组合；历史页新增对应搜索框。保留期策略早已就位（Sprint 9），该 roadmap 项至此完成。 |
| Sprint 30 — 发布加固（1.2.0） | **已实现。** 对生成项目做了首次真实冒烟构建（4 个代表性 fixture，真实 Maven 构建），暴露并修复了一个真实缺陷：两个 RBAC provider 把 repository/mapper 生成为嵌套接口，Spring Data 与 `@MapperScan` 不会注册——现改为各 4 个顶级接口。新增历史/再生成浏览器 E2E（套件 3/3 通过）。平台版本报告为 **1.2.0**（Sprint 31–33 后以 1.2.1 发布）。 |
| Sprint 31 — Flyway 迁移 provider | **已实现。** 预留的 `database-migration` 能力的首个实现：`org.forgex.migration.flyway` 贡献 pin 定版本的 flyway-core 依赖、结构化合并的 `spring.flyway` 配置、`db/migration` 基线迁移与文档；该能力在 catalog 2026.12.2 中转为 `active`。冒烟验证：生成的 enterprise-flyway 项目启动即由 Flyway 在 H2 上执行迁移。 |
| Sprint 32 — CRUD 脚手架 | **已实现。** spec 可声明 `scaffolding.tables`（带类型列、主键）；Resolver 校验并规范化进 plan（类名、Java/SQL 类型），Generator 向 provider 暴露按表模型。`org.forgex.scaffold.crud-jpa` 为每张表渲染完整 JPA CRUD 切片（实体、仓储、服务、REST 控制器）外加 Flyway `V2__scaffold.sql` 迁移。冒烟验证：生成的 CRUD 项目编译通过、启动时 Flyway 建出脚手架表。表元数据目前经由 API/CLI spec 提供，向导表编辑器为后续工作。 |
| Sprint 33 — Gradle 覆盖（ADR-010） | **已实现。** Gradle 构建 spec 仅在目录记录过的 family 下被接受；Resolver 强制模板与构建系统一致（`BUILD_SYSTEM_MISMATCH`）。新增 `GradleBuildSupport` 按标记行把 plan 依赖合并进 `build.gradle`（scope 映射、exclusions、确定性排序）。新 `spring-boot-web-gradle` 模板 family，经真实 Gradle 8.14.2 构建（compile/test/bootJar）验证。 |
| Sprint 34 — 本地目录写入（V1.3 核心） | **已实现。** 预检 + 可回退的本地目录写入（local 运行模式）：`POST /generations/{id}/write/preview` 逐文件报告 NEW/UNCHANGED/CONFLICT 且不写任何内容；`write` 对每个冲突要求显式 overwrite/skip 决策，并在覆盖前把旧文件备份到 `.forgex-backup/<jobId>-<timestamp>/`。边界规则：仅已存在的绝对目录、逐条目防路径逃逸、拒绝文件系统根。带认证的本地 agent 传输层留待 V1.3 后续。 |
| Sprint 35 — 本地写入 UI | **已实现。** 历史详情面板驱动 V1.3 写入流程：输入已存在的绝对目录 → 预检（NEW/UNCHANGED/冲突）→ 逐个冲突决策（overwrite 先备份 / skip）→ 执行并展示 written/skipped/backed-up 统计。所有安全校验仍由后端权威执行。 |
| Sprint 36 — 本地 agent 进程 | **已实现。** 独立的 loopback-only `forge-agent`（JDK HttpServer、bearer token 认证、`--allow` 工作区、无工作区即拒绝）把浏览器提交的项目归档写入已批准目录，预检/决策/备份规则与本地模式完全一致——两侧共用抽出的 `ArchiveWriter` 核心。进程冒烟：无 token 401、工作区内写入成功、区外 403。 |
| Sprint 37 — agent 模式 UI 与 IDE 打开 | **已实现。** 写入面板可在本地 API 与本地 agent 之间切换（URL + token，Connect 显示已批准工作区，artifact 以 Base64 交给 agent）；冲突决策语义不变；`POST /v1/open` 在 agent 配置的 IDE 中打开项目（`--open-cmd`、工作区校验、命令绝不来自请求），写入成功后提供 **Open in IDE** 按钮。 |
| Sprint 38 — CLI-to-agent 写入 | **已实现。** `forge-cli write` 通过运行中的本地 agent 写入已下载的制品：先预检（冲突未决策时退出码 1 并打印重跑所需的 `--decisions` 行），`--preview` 不写任何内容，`--json` 供脚本使用。测试对真实 agent 端到端驱动。
| Sprint 39 — server 模式认证（V2.0 基础） | **已实现。** 按 ADR-017 的单管理员认证：`forge-cli hash-password` 生成 PBKDF2 凭据、HttpOnly 会话 cookie + CSRF 双提交、静态 bearer API token、登录限速、登录审计——未配置凭据的 server 保持 `SERVER_MODE_NOT_READY` fail-closed。 |
| Sprint 40 — 登录 UI 与会话 | **已实现。** `/login` 页面 + auth store（local 模式免登录；server 模式探测会话或说明未配置凭据）、状态变更请求自动附加 CSRF、401 触发重登并保留原路径、侧栏会话卡与受 CSRF 保护的登出。对真实 server 模式 jar 做了全链路冒烟。 |
| Sprint 41 — 账户数据库 | **已实现。** ADR-026 基础：`organization` + `app_user` 表（V004 双方言）、legacy 管理员配置转为首启引导、数据库认证与角色快照、禁用/重置即时失效会话、最后管理员保护、ADMIN 专属 `/api/v1/users` 管理接口（含审计）。 |
| Sprint 42 — 角色授权与归属 | **已实现。** `AuthorizationFilter` 执行 ADMIN/MEMBER 矩阵（包管理、用户、设置写入仅管理员；目录读取与生成对 member 开放）；profiles 带 `owner_id`（V005）使 member 只见自己的；生成任务记录真实操作者。 |
| Sprint 43 — 用户管理 UI | **已实现。** 管理员专属 `/users` 页面（列表/新建/角色切换/禁用/重置密码，错误内联展示）与角色感知导航：Users 入口与会话角色仅管理员可见，member 看到明确提示。 |
| Sprint 44 — 审计日志 API 与界面 | **已实现。** 管理员专属 `GET /api/v1/audit`（分页、最新在前；`q` 对事件类型/操作者/主体/trace 模糊匹配 + `eventType`/`actor` 精确过滤）与 `/audit` 页面（搜索、分页、角色门控）。 |
| Sprint 45 — 审计导出 | **已实现。** `GET /api/v1/audit/export?format=csv|json` 按当前过滤条件导出最新在前的审计事件（RFC 4180 CSV 带公式中和，或 JSON 数组，上限 1 万条）；审计页加 Export CSV/JSON 链接并携带当前过滤条件。 |
| Sprint 46 — 共享 profile | **已实现。** V006 给 `project_profile` 加 `shared` 列；member 可见自己的 + 共享的 profile（管理员全部），通过 `POST /projects/{id}/share` 与 `/clone` 分享/克隆（克隆名自动加后缀），编辑/删除仍仅限所有者；草稿列表加 Share/Unshare、Clone 与 shared 标签。 |
| Sprint 47 — 组织级兼容基线 | **已实现。** 管理员专属 `GET/PUT /api/v1/settings/catalog-overrides` 可把目录内 artifact 固定到其他精确版本（存于 `platform_setting`，审计）；Resolver 每次解析对活动目录应用覆盖（未知 key 忽略；PUT 时未知 key/非精确版本 400）。 |
| Sprint 48 — 包发布审批 | **已实现。** 成员可通过导入端点提交包（到达时 DISABLED + UNTRUSTED）；管理员通过 `GET /api/v1/packages/review/pending` 与 `POST .../approve`（启用）/`.../reject`（tombstone）审批，均审计；生命周期操作仍仅管理员；导入控制器现记录认证提交者而非 `local-operator`。 |
| Sprint 49 — 团队生成历史 | **已实现。** V007 给 `generation_job` 加 `requested_by`；创建/重新生成记录操作账户，所有任务 DTO 返回 `requestedBy`；`GET /api/v1/generations` 支持 `actor` 精确过滤，历史页展示 Requested by 列与成员过滤框。 |
| Sprint 50 — 私有包目录 | **已实现。** V008 给包增加 `visibility`：成员导入（ZIP 与 Git）进入提交者私有目录（PRIVATE + DISABLED + UNTRUSTED），管理员在审核队列批准后发布到团队共享目录，所有者可撤回待审提交；目录/版本读取与 Resolver 均按可见性过滤；Providers/Templates 页面新增 My submissions 与 Review queue 面板。 |
| Sprint 51 — 已批准包策略 | **已实现。** 管理员专属 `GET/PUT /api/v1/settings/package-policy` 保存 Provider/模板白名单与版本范围（审计 `settings.package-policy`）；Resolver 以 `TEMPLATE_NOT_APPROVED` / `PROVIDER_NOT_APPROVED` 阻断未批准或超范围的选择；Settings 页新增白名单编辑器；`/api/v1/settings/**` 下所有写操作仅管理员。 |
| Sprint 52 — 策略引擎：依赖与许可证（V2.1） | **已实现。** 组织策略新增兼容目录依赖白名单（含版本范围）与 SPDX 许可证白名单（`policy.approved.dependency.*` / `policy.allowed-license.*`）；依赖 key 写入时对照活动目录校验；Resolver 以 `DEPENDENCY_NOT_APPROVED` / `LICENSE_NOT_APPROVED` 阻断；设置页编辑器同步新增两个列表。 |
| Sprint 53 — 策略合规报告（V2.1） | **已实现。** `GET /api/v1/settings/package-policy/report` 以与 Resolver 相同的检查评估策略，覆盖已启用包与兼容目录全部 artifact（汇总、明细、带稳定错误码的违规项）；设置页策略编辑器展示报告并在保存后刷新。 |
| Sprint 54 — 已批准技术栈／黄金路径（V2.1） | **已实现。** `GET/PUT/DELETE /api/v1/stacks` 维护经校验的黄金路径（模板与版本范围、构建系统、能力→Provider 选择及参数；存于 `golden-path.<id>`，审计、写入仅管理员）；新增 `/stacks` 页面展示并由“Use in wizard”预填 `/create?stack=<id>`——Resolver 仍为最终权威。 |
| Sprint 55 — 审计保留策略（V2.1） | **已实现。** `GET/PUT /api/v1/settings/audit-retention` 配置 1–3650 天的保留窗口（或默认永久保留；审计）；`POST .../run` 手动清理过期事件；每小时清扫器执行同一窗口；设置页新增 Audit retention 面板。 |
| Sprint 56 — 包签名强制（V2.1） | **已实现。** `GET/PUT /api/v1/settings/package-signing`（强制签名导入、发布者白名单）与 `GET/PUT/DELETE /api/v1/settings/publisher-keys`（校验 X.509 公钥，审计，写入仅管理员）；导入经注册表验签并在响应中报告 `signature` 状态；设置页新增 Package signing 面板。 |
| Sprint 57 — 组织级兼容矩阵（V2.1） | **已实现。** `GET/PUT /api/v1/settings/compatibility-matrix` 限定允许的 Java 版本、构建系统与各依赖的目录版本范围（审计、写入仅管理员）；Resolver 以 `ORG_JAVA_NOT_ALLOWED` / `ORG_BUILD_SYSTEM_NOT_ALLOWED` / `ORG_DEPENDENCY_NOT_ALLOWED` 阻断；设置页新增矩阵编辑器与合规摘要。 |
| Sprint 58 — 离线／气隙包目录（V2.1） | **已实现。** `GET /api/v1/packages/offline-catalog/export`（管理员）导出全部已启用包的确定性离线包（manifest + 归档）；`POST .../import` 逐包重跑常规导入流水线（到达时 DISABLED + UNTRUSTED，来源 `OFFLINE_CATALOG`，V009）；Providers/Templates 页新增 Offline catalog 面板。 |
| Sprint 59 — 私有制品／依赖镜像（V2.1） | **已实现。** `GET/PUT /api/v1/settings/dependency-mirrors` 配置组织镜像仓库（`mirror.repository.<id>`，http(s) URL，审计）；镜像写入新生成计划（`dependencyMirrors`）并注入生成项目的 Maven `<repositories>/<pluginRepositories>` 与 Gradle `repositories` 块；设置页新增镜像编辑器。 |
| Sprint 60 — 组织级自定义模板（V2.1） | **已实现。** `GET/PUT /api/v1/settings/organization-template`（管理员写入、审计）定义每个生成项目都会收到的组织文件；文件冻结进新计划（`organizationFiles`），经受限 FreeMarker 渲染器用项目模型渲染，路径冲突阻断计划（`ORG_TEMPLATE_COLLISION`）；设置页新增组织模板编辑器。 |
| Sprint 61 — OIDC 单点登录（V2.1） | **已实现。** `GET/PUT /api/v1/settings/sso-oidc` 配置 OpenID Connect 身份源（管理员、审计；client secret 来自 `forgex.security.oidc-client-secret`）；`/api/v1/auth/oidc/start|callback` 执行授权码流（state/nonce + 纯 JDK 验签 RS/ES + JWKS），为映射/自动创建账户建立常规会话；登录页新增 SSO 链接，设置页新增 OIDC 面板。 |
| Sprint 62 — 目录发现元数据（V2.2） | **已实现。** 包摘要与版本视图返回 manifest `metadata`（license、publisher、deprecation）；`GET /api/v1/templates|providers` 支持 `publisher` 与 `license` 过滤；已弃用包解析时给出 `PACKAGE_DEPRECATED` 警告；包卡片展示 publisher · license 与弃用徽标（含替代包），目录页新增发布者/许可证过滤框。 |
| Sprint 63 — 发布者档案（V2.2） | **已实现。** `GET/PUT/DELETE /api/v1/publishers` 维护发布者档案（显示名、主页、联系方式；审计、写入仅管理员），目录合并档案、已注册签名密钥与 manifest 发布者并统计包数量；新增 `/publishers` 页面与档案编辑器。 |
| Sprint 64 — 精选官方包（V2.2） | **已实现。** `GET/PUT /api/v1/settings/curated-packages` 标记已安装包为精选（审计、写入仅管理员）；摘要返回 `curated`，精选包置顶，`GET /api/v1/templates|providers` 支持 `curated` 过滤；卡片显示 Curated 徽标，目录页新增精选过滤，设置页新增精选包面板。 |
| Sprint 65 — 目录发现标签（V2.2） | **已实现。** manifest 支持可选 `tags` 数组（≤20 个小写 kebab 令牌）；`GET /api/v1/templates|providers` 支持大小写不敏感的 `tag` 过滤；摘要与版本视图返回 `metadata.tags`；卡片渲染 `#tag` 芯片，目录页新增标签过滤框。 |
| Sprint 66 — 社区包评审（V2.2） | **已实现。** 成员可对已安装包打 1–5 分（可选 ≤1000 字评论，每账号每包一条）、删除自己的评审，管理员可移除任意评审——全部审计；`GET/PUT/DELETE /api/v1/providers|templates/{id}/reviews` 与 `DELETE /api/v1/packages/reviews/{reviewId}`；目录摘要返回 `reviewCount`/`averageRating`，卡片显示评分，评审面板支持提交与审核。 |
| Sprint 67 — 私有包注册表（V2.2） | **已实现。** 管理员配置远端 ForgeX 注册表（`GET/PUT/DELETE /api/v1/settings/registries`，审计，密钥永不回显）；本服务器可将启用的共享目录作为注册表对外提供（`GET /api/v1/registry/...`，附校验和）；成员经代理浏览并走标准导入管线拉取（`POST /api/v1/registries/{id}/import`，审计，到达即禁用且不信任）；设置页注册表面板与目录页拉取面板。 |
| Sprint 68–69 — V3.0 架构评审 + 目录驱动构建验证（V3.0） | **已实现。** `specs/V3_DISCOVERY.md` 与 ADR-044（project family 为扩展点）；兼容矩阵按家族新增 `buildVerification` 块并驱动计划的 `build.system`/`build.command`（Gradle 家族正确发出 `gradle build`）；Java 家族计划字节级不变。 |
| Sprint 70 — Kotlin/JVM 试点家族（V3.0） | **已实现。** 新增 `kotlin-gradle-service` 项目家族：内置 Gradle Kotlin DSL 模板（`org.forgex.template.kotlin-gradle-service`，Kotlin 2.1.21 + JUnit 5.12.2）、目录 `platform.kotlin` 工具链钉版、计划/清单 schema 支持、向导与模板页类型列表、harness fixture 与端到端生成测试；已用真实 Gradle 8.14.2 构建生成项目验证（退出码 0）。 |
| Sprint 71 — 目录派生项目家族（V3.0） | **已实现。** `GET /api/v1/compatibility/project-families` 从活动目录返回权威家族列表（id、构建系统、验证状态、目录驱动构建命令）；模板 `projectKind` 过滤按目录家族校验（内置类型兜底），模板页类型选项改从端点加载——UI 列表仅为提示。 |
| Sprint 72 — Provider 家族适配（V3.0） | **已实现。** Provider 清单支持可选 `compatibility.projectFamilies`；模板家族不在声明列表时解析器以 `PROVIDER_FAMILY_MISMATCH` 阻断（诊断注明两侧）而非静默生成错误代码——ADR-044 至此完整落地。 |
| Sprint 73 — 组织级家族阻断（V3.0） | **已实现。** 组织兼容矩阵新增家族维度：管理员可整族禁用项目家族（矩阵 API 与设置页 `blockedFamilies`），解析器以 `ORG_PROJECT_FAMILY_NOT_ALLOWED` 拒绝被禁家族的生成。 |
| Sprint 74 — Node.js/TypeScript 家族（V3.0） | **已实现。** 第二个非 Java 家族：内置 `node-ts-service` 模板（npm + tsc，钉版 TypeScript 5.8.3，node:test 测试），`npm` 进入所有构建系统门控（无记录家族时 `NPM_UNSUPPORTED`），目录家族经真实 `npm install && npm test` 构建验证（退出码 0）；harness fixture 端到端覆盖。 |
| Sprint 75 — Python 家族（V3.0） | **已实现。** 第三个非 Java 家族：内置 `python-pytest-service` 模板（PEP 621 pyproject，钉版 pytest 8.3.4，`pythonpath = ["src"]`），`pip` 进入所有构建系统门控（无记录家族时 `PIP_UNSUPPORTED`），目录新增 `platform.python` 工具链钉版，家族经真实 `python -m pytest` 运行验证（退出码 0）；harness fixture 端到端覆盖。 |
| Sprint 76 — 目录提版 2026.12.3（V3.0） | **已实现。** 按目录不可变规则刷新：`platform.forgeXVersion` 校准为 2.5.0（原漂移 1.2.0），`platform.node` tested 追加实测 22.16.0，两套目录提版 2026.12.3，平台默认值与 API 断言同步。 |
| Sprint 77 — Go 家族（V3.0） | **已实现。** 第四个非 Java 家族：内置 `go-http-service` 模板（纯标准库 `net/http`，零外部模块，`cmd/service/` 布局，表驱动 go 测试），`go` 进入所有构建系统门控（无记录家族时 `GO_UNSUPPORTED`），目录新增 `platform.go` 钉版。家族状态保持 **declared**——真实 `go test` 冒烟被污染的 Go 发行物下载链路阻断（下载 SHA256 与公布值不符），已记录待升级 verified。 |
| Sprint 78 — V3.1 架构评审（V3.1） | **已实现（文档）。** `specs/V3_1_AI_DISCOVERY.md` + ADR-045：五条护栏架构化（AI 提议/解析器裁决、显式审计端点、严格 JSON 建议、仅 prompt 哈希审计、计划独立于模型输出）；ROADMAP V3.1 指向评审。 |
| Sprint 79–80 — AI 助手（V3.1） | **已实现。** `ai.endpoint.<id>` 设置 + OpenAI 兼容适配器（RegistryClient 纪律、严格建议 schema）、建议桥（dry-run 解析器校验）、`POST /api/v1/assistant/propose`、向导 AI 面板（出站披露/裁决/逐项采纳）与设置页 AI 端点面板；审计只记 prompt 哈希。 |
| Sprint 81 — 计划解释（V3.1） | **已实现。** `POST /api/v1/assistant/explain`（spec 服务端重解析、仅派生摘要送模型、散文仅展示、审计只记 planHash）与向导 **Explain plan** 按钮（标注非确定性建议）。 |
| Sprint 82–83 — V3.2 评审 + 家族脚手架类型映射（V3.2） | **已实现。** `specs/V3_2_DISCOVERY.md` + ADR-046；逻辑类型→语言类型的脚手架映射离开 Resolver 代码，改由目录中按项目家族声明（`scaffoldingTypes`，SQL 模板支持 `{length}`），golden 测试证明 Java 输出字节级不变，旧目录无声明时回退内置默认。 |
| Sprint 84 — 升级助手后端（V3.2） | **已实现。** `UpgradeDiff` 按旧生成报告校验和与目录实际内容分类每个变更文件（`NEW`/`UNCHANGED_SINCE_GENERATION`/`USER_MODIFIED`/`UP_TO_DATE`/`REMOVED_FROM_PLAN`）；`POST /api/v1/generations/{id}/upgrade` 预览先行，`confirmed=true` 时本地修改文件必须显式 replace/keep/merge-later，新建不可变任务作备份，覆盖前备份到 `.forgex-backup/`，计划移除文件永不删除。 |
| Sprint 85 — 漂移分析与升级 UI（V3.2） | **已实现。** 只读 `POST /api/v1/generations/{id}/drift` 按报告校验和报告 `MODIFIED`/`DELETED`/`ADDED` 文件（忽略构建/VCS/缓存/备份目录与报告文件，不跟随符号链接）；历史页新增 Upgrade project 面板（预览、逐文件决策、确认）与 Drift analysis 面板。 |
| Sprint 86 — Node TypeScript CRUD Provider（V3.2） | **已实现。** Node 家族在目录声明 `scaffoldingTypes`（TypeScript/SQL 映射）；`crud-node` provider 包消费同一份计划 `scaffolding` 块，按表在 `src/crud/` 生成 TypeScript 模型、内存仓库、校验服务与 `node:test` 测试，并提供 barrel 模块与 README 段落；限定 `node-ts-service` 家族，模板 `npm test` 改为运行全部编译后测试；已用真实 `npm test` 验证生成项目（6 个测试，退出码 0）。 |
| Sprint 87 — 可选 GitHub Actions CI Provider（V3.2） | **已实现。** 所有模板新增 `ci` 文件插槽（`.github/workflows`）；`ci-github-actions` provider 以纯仓库内容实现 `ci-pipeline`，按计划记录的构建系统（Maven、Gradle、npm、pip、Go）渲染 `.github/workflows/ci.yml` 与 README 段落——未选中该能力则不生成，平台从不调用 CI 服务商 API；渲染模型新增解析后的 `build` 块，能力目录中 `ci-pipeline` 标记为 active。 |
| Sprint 88 — OpenAPI 契约与 TypeScript SDK Provider（V3.2） | **已实现。** 新增 `api-sdk` 能力与 `sdk` 文件插槽；`api-sdk` provider 从驱动 `crud-jpa` 的同一份计划 `scaffolding` 块渲染 `sdk/openapi.yaml` 与类型化 TypeScript 客户端包（`sdk/typescript/`）——端点 `/api/<table>s`，schema 类型/格式由计划规范化 `sqlType` 派生，仅选中能力时生成；已用真实严格 TypeScript 编译与 stub-fetch 运行时冒烟验证。 |
| Sprint 89 — 事件驱动蓝图家族（V3.2） | **已实现。** 新增 `node-ts-event-service` 项目家族：内置多模块 npm workspaces 模板（类型化进程内 `EventBus` 含死信处理 + service 装配示例 handler）并自带 `handlers`/`source`/`documentation`/`ci` 插槽，已用真实 `npm install && npm test && npm start` 冒烟验证并记入目录 verified；目录、schema、API 默认值与前端提示同步家族/种类，CI provider 兼容列表扩展至新家族。 |
| Sprint 90 — Python CRUD Provider（V3.2） | **已实现。** Python 家族在目录声明 `scaffoldingTypes`（Python/SQL 映射）；`crud-python` provider 消费同一份计划 `scaffolding` 块，按表在 `src/crud/` 与 `tests/crud/` 生成 dataclass 模型、内存仓库、校验服务与 pytest 测试，并提供 barrel 包与 README 段落；限定 `python-pytest-service` 家族；已用真实 `python -m pytest` 验证生成项目（6 个测试，退出码 0）。 |
| Sprint 91 — V3.3 架构评审（V3.3） | **已实现（文档）。** `specs/V3_3_DISCOVERY.md` + ADR-047：新增 `root-files` 插槽用于项目根目录部署输出、可选的按家族限定的 Docker/可观测 Provider、bundle 仅为策展（无运行时概念）、由升级助手呈现的声明式建议性模板迁移配方，以及发布演练（自动化的 SQLite 回滚演练；PostgreSQL/Docker 运行手册）；提出 Sprint 92–95 切片。 |
| Sprint 92 — root-files 插槽与 Docker 部署 Provider（V3.3） | **已实现。** 新增增量 `root-files` 插槽类型（schema、解析器输出规划、生成器）并校验项目根目标路径；向 Provider 模板暴露 `project.buildSystem`；`deploy-docker` Provider 按构建系统（Maven/Gradle Spring Boot、Go）渲染 `Dockerfile`、`.dockerignore` 与 `docker-compose.yml`，含非 root 用户与真实健康检查——仅选中能力时生成，生成期不接触 Docker 守护进程。 |
| Sprint 93 — 可观测 Provider 与 metrics 能力（V3.3） | **已实现。** `metrics` 能力激活；`observability-node`（Node 服务 + 事件蓝图）、`observability-python`、`observability-go` 通过既有 source 插槽贡献健康/指标注册表（含 Prometheus 渲染）及其测试套件（仅选中能力时生成），已用真实 `npm test` / `pytest` 冒烟（各 3 个测试通过）及 Go 的 `gofmt` 验证。 |
| Sprint 94 — 模板迁移配方（V3.3） | **已实现。** 模板清单支持声明式建议性 `migrations` 配方（版本范围→范围、说明、重命名/移除文件、新增参数），导入时校验范围（`MIGRATION_RANGE_INVALID`）；regenerate 与 upgrade 预览返回适用的配方，历史页升级面板将其展示为建议性提示——永不自动执行。 |
| Sprint 95 — 发布演练（V3.3） | **已实现。** 自动化的 SQLite 回滚演练测试（V010 → 备份 → V011 → 恢复 → 重新迁移，数据保留）、`scripts/ops-drills.sh` 运行手册（SQLite 备份/恢复、面向 compose 服务的 PostgreSQL pg_dump/pg_restore、Docker 干净安装并等待健康检查）、`DEPLOYMENT_OPERATIONS.md` §5.1 与 `RELEASE_PLAN.md` 状态刷新——Docker/PostgreSQL 演练需在主机执行前保持未勾选。 |
| Sprint 96 — V3.4 架构评审（V3.4） | **已实现（文档）。** `specs/V3_4_DISCOVERY.md` + ADR-048：Go 家族 `scaffoldingTypes` 与 `crud-go` provider、从同一计划模型派生的 Python/Go SDK 客户端、静态 TypeScript 浏览器应用家族（`web-typescript-app`），以及工具链诚实门槛（Go 家族保持 `declared`，经 `gofmt` 校验）；提出 Sprint 97–99 切片。 |
| Sprint 97 — Go CRUD Provider（V3.4） | **已实现。** Go 家族在目录声明 `scaffoldingTypes`；`crud-go` provider 消费同一份计划 `scaffolding` 块，按表在 `cmd/service/crud/` 生成类型化 struct、确定性内存仓库、校验服务与 `go test` 套件并追加 README 段落；生成 Go 代码通过 `gofmt -l` 与 `gofmt -e` 校验；本地 `go test` 仍不可运行（Go 家族保持 `declared`）。 |
| Sprint 98 — 跨语言 SDK 客户端（V3.4） | **已实现。** `api-sdk` provider 在 TypeScript 之外新增类型化 Python（`sdk/python/`，dataclass + `urllib` + stub-transport pytest）与 Go（`sdk/go/`，`net/http` 客户端 + `httptest` 套件）客户端，全部由同一 scaffolding 模型派生；跨语言契约断言校验端点与字段一致；已用真实 pytest、严格 tsc 构建与 `gofmt` 校验。 |
| Sprint 99 — Web TypeScript 应用家族（V3.4） | **已实现。** 新增 `web-typescript-app` 项目家族：内置静态 TypeScript 浏览器应用模板（零运行时依赖、DOM 无关的应用模块 + `node:test` 测试、HTML 壳与 DOM 装配、TS 5.8.3 构建），自带 `source`/`documentation`/`ci`/`sdk`/`deploy` 插槽；经真实 `npm test` 冒烟（2 个测试通过）记入目录 verified；目录、schema、API 默认值、前端提示与 CI provider 兼容列表同步接入。 |
| Sprint 100 — 分布式追踪 Provider（V3.4） | **已实现。** `distributed-tracing` 能力激活；`tracing-node`（服务 + 事件蓝图）、`tracing-python`、`tracing-go` 通过既有插槽贡献 W3C `traceparent` 解析/格式化、带父级链接的 `Tracer` 与 OTLP/HTTP JSON 导出器（POST `/v1/traces`）及测试套件——仅选中能力时生成，已用真实 `npm test` / `pytest` 冒烟（各 5 个测试通过）及 Go 的 `gofmt` 验证。 |
| Sprint 101 — 向导脚手架表编辑器 | **已实现。** 向导 Configuration 步骤新增数据库脚手架编辑器（表/列、逻辑类型、可空、单选主键、字符串长度），附带与 spec schema 一致的提示性校验；`buildSpec` 仅在声明表时输出 `spec.scaffolding`，已保存 profile 可往返读写表元数据——补齐 Sprint 32 遗留的向导表编辑器缺口。 |
| Sprint 102 — .NET 10 Web API 家族（V3.0 目标） | **已实现。** 新增 `dotnet-web-api` 项目家族与内置 ASP.NET Core minimal API 模板（net10.0 csproj、`/health` 与 `/greet` JSON 端点、零 NuGet 依赖），自带 `documentation`/`ci`/`sdk`/`deploy` 插槽；新 `dotnet` 构建系统贯通 schema、解析器门控（`DOTNET_UNSUPPORTED`）、矩阵/控制器、前端过滤与 CI provider；已用真实 `dotnet build`（0 警告）与端点冒烟验证。 |
| Sprint 103 — C# 客户端 SDK（V3.4 后续） | **已实现。** `api-sdk` provider 新增 `sdk/csharp/`（net10.0 类库 + 基于 HttpClient/System.Text.Json 的 `ForgeXClient` + `ClientCheck` 自检控制台），与 TypeScript/Python/Go 客户端共享同一 scaffolding 模型；已用真实 `dotnet build` 与 `dotnet run` 自检验证。 |
| Sprint 104 — .NET CRUD Provider（V3.4 后续） | **已实现。** .NET 家族在目录声明 `scaffoldingTypes`（C#/SQL 映射）；`crud-dotnet` provider 消费同一份计划 `scaffolding` 块，按表在 `Crud/` 生成模型类、内存仓库与校验服务并追加 README 段落；已用真实 `dotnet build` 验证生成项目（0 警告 0 错误）。 |
| Sprint 105 — .NET 可观测与追踪 Provider（V3.4 后续） | **已实现。** `dotnet-web-api` 新增 `source` 插槽（`Services/`）；`observability-dotnet` 实现 `metrics`（`ObservabilityRegistry` 健康/Prometheus 渲染），`tracing-dotnet` 实现 `distributed-tracing`（W3C `traceparent`、`Tracer`、OTLP/HTTP 导出器），均为可选 C# 模块——已用真实 `dotnet build` 验证（各 0 警告）。 |
| Sprint 106 — V3.5 架构评审（V3.5） | **已实现（文档）。** `specs/V3_5_DISCOVERY.md` + ADR-049：向导/草稿/模板栈按所选模板派生构建系统与目录工具链钉版、目录补齐 `platform.dotnet` 与构建系统钉版查询、部署 provider 覆盖长驻进程家族（.NET 与静态 Web 应用）、模板迁移配方在目录 API 与 regenerate 面板的呈现；提出 Sprint 107–109 切片。 |
| Sprint 107 — 向导构建系统保真（V3.5） | **已实现。** 向导草稿、运行步骤、草稿档案与模板栈从所选模板派生构建系统与工具版本（`maven`/`gradle`/`npm`/`pip`/`go`/`dotnet`）；目录新增 `platform.dotnet`（10.x，实测 10.0.405）与 `platform.build.gradle`，兼容性 API 暴露按构建系统索引的服务端 `platform.buildSystemPins` 查询，模板栈接受全部目录构建系统。 |
| Sprint 108 — 部署 Provider 扩展（V3.5） | **已实现。** `deploy-docker` 新增 .NET minimal API（`dotnet publish` → `aspnet` 运行时，非 root，含健康检查）与静态 TypeScript Web 应用（`node:22-alpine` 构建 → 非特权 nginx 提供 `index.html` + `dist/`）的多阶段配方；CLI 型脚手架不纳入，两个 harness fixture 与内容/确定性测试覆盖两条配方。 |
| Sprint 109 — 迁移配方呈现收尾（V3.5） | **已实现。** `GET /api/v1/templates/{templateId}/versions` 暴露每个模板版本的清单 `migrations` 配方；历史记录 regenerate 预览通过共享的 `TemplateMigrationNotes` 组件渲染与 upgrade 面板一致的提示性迁移说明——配方仍仅为数据，不执行。 |
| 发布 | **已发布 v1.2.0、v1.2.1、v1.3.0、v1.4.0、v1.5.0、v1.6.0、v1.7.0、v1.8.0、v1.9.0、v2.2.0、v2.3.0、v2.4.0、v2.5.0、v2.6.0、v2.7.0、v2.8.0、v2.9.0、v2.10.0、v2.11.0、v2.12.0、v2.13.0、v2.14.0 与 v2.15.0**（V1 核心 + V1.1 作者工具 + V1.2 生命周期 + V1.3 本地写入与 agent + V2.0/V2.1 企业治理 + V2.2 生态 + V3.0 多语言地基、家族治理、Java/Kotlin/Node/Python/Go 生成 + V3.1 AI 辅助设计 + V3.2 升级助手、漂移分析、Node/Python CRUD、CI 与 SDK provider、事件驱动蓝图 + V3.3 root-files 插槽、Docker 部署与可观测 provider、模板迁移配方、发布演练 + V3.4 Go CRUD、Python/Go SDK 客户端、Web TypeScript 应用家族、分布式追踪 Provider、向导脚手架表编辑器 + .NET 10 Web API 家族、C# 客户端 SDK、.NET CRUD Provider、.NET 可观测/追踪 Provider，catalog 2026.12.3）。剩余发布管理项：Docker 干净安装验证（需 Docker 主机）与数据库迁移回滚演练（见 `roadmap/RELEASE_PLAN.md`）。

当前可运行内容：

- `GET /api/v1/system/health`、`/info`、`/storage`，以及 `GET /api/v1/settings`。
- 包注册中心：`POST /api/v1/packages/{providers|templates}/import`、`POST /api/v1/packages/git-import`（固定到完整 commit SHA），`GET /api/v1/templates...` / `GET /api/v1/providers...` 目录与版本接口，以及 `validate`/`enable`/`disable`/`rollback`/`DELETE` 生命周期接口（含审计事件）。
- Resolver：`POST /api/v1/generations/resolve` 返回 valid/warning/blocked 诊断与可哈希的不可变计划；`GET /api/v1/capabilities`、`GET /api/v1/compatibility` 提供已落库的目录数据。
- 生成任务：`POST /api/v1/generations`（按 `clientRequestId` 幂等）、列表/详情、`/preview`、`/download`（ZIP + `X-Artifact-SHA256`）与 `/report`。
- 升级助手与漂移分析（本地模式）：`POST /api/v1/generations/{id}/upgrade`（预览先行文件级差异、逐文件 replace/keep/merge-later 决策、新建不可变任务、备份）与只读 `POST /api/v1/generations/{id}/drift`。
- 构建验证：`POST /api/v1/generations/{id}/verify-build` 与 `GET …/build-verification`（本地模式；Server 模式禁用）。
- 统一 `{code, message, data, traceId}` 响应、Trace 传播、参数/异常映射与安全响应头。
- SQLite 本地模式与 PostgreSQL 迁移（校验和迁移器、PostgreSQL advisory lock）。
- 本地默认绑定回环地址；Server 模式在认证实现前对所有非健康检查接口 fail-closed。
- Vue 3 仪表盘、设置页与实时 Templates/Providers/Capabilities 目录页读取后端 API；未实现功能是诚实的占位页，不伪造数据。
- Springdoc OpenAPI UI（`/swagger-ui.html`）与冻结契约
  [`specs/openapi/forgex-v1.yaml`](specs/openapi/forgex-v1.yaml)。

## 技术基线（已冻结）

Java 21 · Spring Boot 3.5.16 · Maven 3.9.16（Wrapper）· SQLite 3.54.1.0 / PostgreSQL 42.7.11 ·
FreeMarker 2.3.34 · Vue 3.5.47 · TypeScript 5.9.3 · Vite 7.3.8 · Element Plus 2.14.9 · Pinia 3.0.4
· Vitest 3.2.7。机器可读版本见 [`catalog/compatibility.yaml`](catalog/compatibility.yaml)。

## 快速开始

前置条件：`JAVA_HOME` 指向 JDK 21，Node.js 22.14，npm 10。

```bash
# 后端（localhost:8080）
cd backend
./mvnw -B -DskipTests package
"$JAVA_HOME/bin/java" -jar forge-app/target/forge-app-0.1.0-SNAPSHOT.jar

# 前端（另开终端，localhost:5173）
cd frontend
npm ci
npm run dev
```

打开 <http://127.0.0.1:5173>。Vite 将 `/api` 代理到 `http://127.0.0.1:8080`。本地数据默认位于后端进程
工作目录下的 `./data`，可通过 `FORGEX_DATA_DIR` 覆盖。

### 测试

```bash
cd backend && ./mvnw -B verify
cd frontend && npm run lint && npm run typecheck && npm run test -- --run && npm run build
```

PostgreSQL 迁移测试使用 Testcontainers；本机无 Docker 时会跳过。跳过不等于通过。

### Server 模式

Server 模式在认证实现前不可用于生产；已接入 PostgreSQL，并保持 fail-closed（仅健康检查可访问）：

```bash
SPRING_PROFILES_ACTIVE=server \
FORGEX_DB_URL=jdbc:postgresql://localhost:5432/forgex \
FORGEX_DB_USERNAME=forgex \
FORGEX_DB_PASSWORD=... \
"$JAVA_HOME/bin/java" -jar forge-app/target/forge-app-0.1.0-SNAPSHOT.jar
```

## 目录结构

```text
backend/            模块化单体：common、core、repository、storage、api、app、cli、test
frontend/           Vue 3 按功能组织的应用
schemas/            冻结的 JSON Schema（Manifest、Catalog、ProjectSpec、GenerationPlan）
catalog/            官方能力目录与固定版本兼容矩阵
examples/           规范示例包、项目 fixture 与冲突 fixture
specs/              ADR、领域模型、解析规则、API 契约、OpenAPI、Sprint 0 冻结记录
docs/               产品、架构、Provider/Template 规范、安全、运维、开发规范
roadmap/            产品路线图与发布门禁
```

依赖方向必须向内：`common <- core <- {repository, storage, api} <- app`。`forge-app` 中的 ArchUnit
测试强制 common/core 不依赖 Spring、适配器不被上层反向依赖。

## 文档索引

| 入口 | 用途 |
|---|---|
| [`CLAUDE.md`](CLAUDE.md) | 不可违反的实现契约 |
| [`specs/SPRINT0_FREEZE.md`](specs/SPRINT0_FREEZE.md) | Sprint 0 冻结基线与验证证据 |
| [`specs/DECISIONS.md`](specs/DECISIONS.md) | ADR-001…025 与开放决策结论 |
| [`specs/DOMAIN_MODEL.md`](specs/DOMAIN_MODEL.md) | 聚合、状态机、信任模型与不变量 |
| [`specs/RESOLVER_RULES.md`](specs/RESOLVER_RULES.md) | 确定性解析规则与诊断码 |
| [`specs/UI_WIREFRAMES.md`](specs/UI_WIREFRAMES.md) | 冻结的导航、向导、解析报告与预览线框 |
| [`schemas/README.md`](schemas/README.md) | Schema 校验与版本策略 |
| [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) | 编码规范、命令、CI |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 模块边界与端口/适配器 |
| [`docs/PROVIDER_SPEC.md`](docs/PROVIDER_SPEC.md) · [`docs/TEMPLATE_SPEC.md`](docs/TEMPLATE_SPEC.md) · [`docs/PROVIDER_AUTHOR_GUIDE.md`](docs/PROVIDER_AUTHOR_GUIDE.md) | 包作者契约与分步作者指南（含离线校验 CLI） |
| [`docs/SECURITY.md`](docs/SECURITY.md) | 威胁模型与 V1 强制控制 |
| [`docs/TESTING_ACCEPTANCE.md`](docs/TESTING_ACCEPTANCE.md) | V1 验收门禁 |
| [`roadmap/ROADMAP.md`](roadmap/ROADMAP.md) · [`roadmap/RELEASE_PLAN.md`](roadmap/RELEASE_PLAN.md) | 交付顺序 |
| [`CHANGELOG.md`](CHANGELOG.md) | 按 Sprint 记录的交付内容 |

## 安全姿态

包内容是**不可信数据**。ForgeX 在导入时校验归档路径、Manifest 与输出路径，不执行包脚本，只从中央
兼容矩阵解析版本。生成依赖全部固定版本，生成项目不写入真实密钥。构建验证只在用户显式操作后，于一次性
工作区中运行，使用清理过的环境变量、超时限制与脱敏日志；Server 模式在沙箱 Worker 就绪前禁用。
Server 模式在认证实现前保持 fail-closed。

## 许可证

ForgeX 使用 [Apache License 2.0](LICENSE)。生成项目代码归用户所有，详见
[`specs/DECISIONS.md`](specs/DECISIONS.md) 的 ADR-019。