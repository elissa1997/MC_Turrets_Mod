# AGENTS.md — CreativeTurrets

本文件是 CreativeTurrets 项目的全局开发指导与约束，适用于 Codex 及其他代码代理。除非用户明确调整需求，否则所有开发、调试和构建任务均须遵守本文件。

## 1. 项目定位

CreativeTurrets 是面向 Minecraft Java Edition 创造模式的独立自动炮塔 Mod，用于自由建造、基地防御和战斗模拟。优先实现可靠的游戏逻辑、直观的参数配置以及符合 Minecraft 风格的表现效果，不追求复杂的生存玩法。

- 炮塔可从创造模式物品栏获取并放置，自动搜索、瞄准和攻击敌对生物。
- 每座炮塔可独立配置攻击类型、攻击参数、是否破坏地形等，配置随存档保存。
- 不引入能源、弹药消耗、合成配方、科技树、经济系统。运行依赖仅限 Fabric Loader 与 Fabric API，不默认引入其他 Mod 或功能库。
- 默认不攻击玩家、友善及中立生物；地形破坏、引燃和友军伤害默认关闭。
- 首版以单一通用炮塔为主，不擅自扩展为大型战争或工业 Mod。

## 2. 固定开发环境

| 项目 | 约定 |
| --- | --- |
| 操作系统 | Windows |
| 工程根目录 | `E:\Code\java\CreativeTurrets` |
| Minecraft | Java Edition 26.2 |
| Fabric Loader | 0.20.0（与已创建的游戏实例一致） |
| Fabric API | 官方模板中与 Minecraft 26.2 兼容的确切版本，P0 核实后锁定 |
| Java | OpenJDK 25 |
| JDK 根目录 | `D:\Java\jdk-25` |
| 构建工具 | 官方 Fabric 模板自带 Gradle Wrapper、Fabric Loom；具体版本以本地模板为准 |
| 本地代理 | `127.0.0.1:7897`（暂按 HTTP/mixed 代理使用，需验证） |
| 正式游戏 | SJMCL 中已有的 `26.2-Fabric` 实例（Minecraft 26.2 / Fabric Loader 0.20.0） |
| 工程名称 / 模板 Mod Name | CreativeTurrets（工程目录） / `creativeTurrets`（模板显示名称） |
| Mod ID / 资源命名空间 | `creativeturrets` |
| 基础 Java 包名 | 预计 `site.makedream.creativeturrets`；以本地模板实际 package 声明为准（截图中末尾被输入框截断） |
| 开发语言 | Java（未启用 Kotlin Programming Language） |
| Gradle DSL | Groovy（未启用 Kotlin Build Script，保留 `build.gradle`、`settings.gradle`） |
| Data Generation | 已启用，保留模板的 Fabric Data Generation API 配置 |
| Split client and common sources | 已启用，保留 `src/main` 与 `src/client` 分离源码集 |

### 2.1 强制约束

- 用户已将官方 Fabric 工程模板解压到工程目录，并完成 SJMCL Fabric 游戏实例创建。直接使用现有工程，不重新下载模板、不重新生成工程、不覆盖已有用户代码。模板生成选项已由用户确认：Java、Groovy DSL、Data Generation 开启、Split client and common sources 开启。不得改回单一源码集、关闭数据生成或引入 Kotlin。
- 禁止修改系统或用户级 `JAVA_HOME`、`PATH`、`GRADLE_USER_HOME`，禁止使用 `setx` 或注册表改变全局开发环境；本机还有 Android 和 Java 后端项目。
- 不修改 `%USERPROFILE%\.gradle\gradle.properties` 等全局 Gradle 配置，不干预其他项目的 Gradle 守护进程或缓存。
- 不另行安装 JDK、Gradle 或 IDE；不擅自升级 Minecraft、Fabric Loader、Fabric API、Gradle Wrapper、Fabric Loom 或切换至其他加载器。若模板 Loader 与 0.20.0 不一致，P0 仅在核实兼容性后对齐至 0.20.0，并记录差异。
- 以本地官方模板的 `build.gradle`、`settings.gradle`、`gradle.properties`、`gradle/wrapper/gradle-wrapper.properties` 和 `fabric.mod.json` 为基准。先检查 Minecraft、Loader、API、Loom、Wrapper 的实际版本、源码集、任务名称和运行目录，保留模板工具链。Fabric 26.2 发布时官方建议 Loom 1.17 / Gradle 9.5.1，仅作参考，不据此降级或覆盖现有模板。
- Minecraft 26.2 使用未混淆的游戏代码与对应官方命名；遵循模板的非重映射 Loom 构建方式，不新增 Yarn、旧版 mappings 配置或 `remapJar` 流程。禁止照搬 1.20/1.21 旧 API 或混用 Forge、NeoForge 接口。

### 2.2 项目级 JDK 与 Gradle 隔离

初始化阶段在工程根目录创建 `dev.bat`，之后所有 Gradle 命令均通过该脚本执行。建议内容如下：

```bat
@echo off
setlocal
set "JAVA_HOME=D:\Java\jdk-25"
set "PATH=%JAVA_HOME%\bin;%PATH%"
set "GRADLE_USER_HOME=%~dp0.gradle-user-home"

if not exist "%JAVA_HOME%\bin\javac.exe" (
    echo JDK 25 compiler not found: %JAVA_HOME%
    exit /b 1
)

pushd "%~dp0" || exit /b 1
call gradlew.bat %*
set "EXIT_CODE=%ERRORLEVEL%"
popd
endlocal & exit /b %EXIT_CODE%
```

`setlocal` 保证环境变量只在脚本及其子进程内生效。独立的 Gradle User Home 用于隔离本项目的下载缓存、代理配置和守护进程；代价是首次初始化可能重新下载部分已有依赖。

在工程内创建 `.gradle-user-home/gradle.properties`（仅本机使用，不提交 Git）：

```properties
org.gradle.java.home=D:/Java/jdk-25
org.gradle.java.installations.paths=D:/Java/jdk-25
org.gradle.java.installations.auto-detect=false
org.gradle.java.installations.auto-download=false

systemProp.http.proxyHost=127.0.0.1
systemProp.http.proxyPort=7897
systemProp.https.proxyHost=127.0.0.1
systemProp.https.proxyPort=7897
systemProp.http.nonProxyHosts=localhost|127.*|[::1]
```

- 在首次运行 Wrapper 前创建上述文件，使 Gradle 发行包及后续依赖下载均可使用项目专属代理设置。
- 用 `Test-NetConnection 127.0.0.1 -Port 7897` 检查端口，必要时用 `curl.exe -I --proxy http://127.0.0.1:7897 https://services.gradle.org/distributions/` 验证 HTTP 代理连通性。端口开放不代表代理协议一定正确。
- 若 Wrapper 首次下载未使用上述代理配置，可在 `dev.bat` 中仅对本次进程设置 `GRADLE_OPTS`，附加 `-Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897`；先验证原因，不修改官方 Wrapper 脚本。若代理不可用，诊断并报告原因；可以临时调整本项目的代理设置，但不修改系统代理，不关闭 TLS 证书验证，不替换为来源不明的镜像。
- 保留 Gradle 缓存，避免常规使用 `--refresh-dependencies` 或删除全部缓存；代理变更后必要时使用 `dev.bat --stop` 重启本项目守护进程。

### 2.3 常用命令

在工程根目录运行 PowerShell：

```powershell
& 'D:\Java\jdk-25\bin\java.exe' -version
& 'D:\Java\jdk-25\bin\javac.exe' -version
.\dev.bat --version
.\dev.bat tasks --all
.\dev.bat build
.\dev.bat runClient
.\dev.bat clean build
.\dev.bat --stop
```

以上为预期命令，实际启动任务以 Loom 提供的任务列表为准。可通过 `dev.bat genSources`（任务存在时）准备 Minecraft 源码供 API 查证，数据生成已在模板中启用，通常使用 `dev.bat runDatagen`；先通过任务列表核实准确任务名称、入口和输出目录，再执行。每次检查退出码；构建失败不得继续宣称功能已实现。`runClient` 为交互式游戏进程，不需要在每次代码修改后自动启动；未获用户要求时不得强行关闭正在运行的游戏。

## 3. 游戏运行与发布隔离

- 开发使用 Fabric Loom 的 `runClient` 启动客户端，使用独立工作目录与创造模式测试存档；通常为 `run/`，必须从实际 Loom 配置确认。必要时使用 `runServer` 验证公共代码的服务端兼容性。
- 正式游戏使用 SJMCL 中已有的 `26.2-Fabric` 实例，不复制、不修改、不重新安装该实例。开发环境由 Loom 解析 Fabric API；正式游戏环境需要另行安装与 26.2 和本 Mod 兼容的 Fabric API JAR。截图只确认已有 3 个启用模组，不据此认定 Fabric API 的具体版本或兼容性。
- 开发期间直接加载工程代码和资源，无须每次构建 JAR 后手动安装。
- 发布通过 `dev.bat build` 构建，从 `build/libs/` 确认可部署的 Mod JAR，排除 sources 等非运行产物；不假定存在旧版 `remapJar`。检查产物包含 `fabric.mod.json`、必要类及资源，且版本与依赖声明一致。Fabric API 独立安装，不默认打入本 Mod JAR。
- 未经用户要求，不向 SJMCL 实例复制 JAR，不读写正式游戏存档，不在正式地图上测试爆炸功能。

## 4. 功能需求与范围

### 4.1 首版核心功能

| 功能 | 要求 |
| --- | --- |
| 炮塔方块 | 创造模式物品栏可获取、放置、拆除；无能源与弹药要求 |
| 目标搜索 | 默认敌对生物；排除死亡、移除及超出范围的实体；优先最近可攻击目标 |
| 瞄准 | 炮身水平旋转、炮管俯仰；支持空中目标；达到瞄准条件后开火 |
| 攻击控制 | 支持冷却时间、目标失效重选、视线检测、运行启停 |
| 配置交互 | 右键打开配置界面，每座炮塔独立设置并持久化 |
| 动态表现 | 分体模型、旋转插值、攻击粒子与声音；后坐效果按需实现 |

### 4.2 攻击模式

首个可运行版本先实现机枪，随后实现火炮并验证地形破坏开关；其他模式按阶段扩展。

| 模式 | 机制 | 地形影响 |
| --- | --- | --- |
| 机枪 | 高频单体命中、射线检测、曳光 | 无 |
| 火炮 | 飞行炮弹、范围伤害、爆炸 | 可配置是否破坏方块 |
| 火箭弹 | 投射物、尾焰、范围伤害 | 可配置是否破坏方块 |
| 激光 | 射线伤害、光束表现 | 无 |
| 火焰喷射 | 近距离持续伤害、火焰粒子 | 可配置引燃，默认关闭 |

### 4.3 配置项

必需：启用状态、攻击类型、攻击距离、伤害、攻击间隔、爆炸半径（适用时）、地形破坏开关。

后续：炮塔转速、障碍检测、引燃、友军伤害、目标白名单/选择策略、红石控制、攻击范围预览。

- 使用明确单位（距离：格；伤害：HP；时间：秒或 tick，内部统一 tick）；为各参数设置默认值和合理上下限，界面按模式显示适用项。
- 地形破坏关闭时，爆炸伤害与视觉效果仍可存在，但不得破坏方块；引燃开关独立控制。需验证原版爆炸机制不会绕过这些约束。
- 友军伤害默认关闭，直接命中及范围攻击均需验证对玩家与非目标生物的过滤，必要时实现独立伤害处理，不能假定原版爆炸自动满足过滤要求。
- 参数具体数值为待定的游戏平衡项，首次实现可使用保守默认值并记录，不视为最终需求。

## 5. 技术架构与实现约束

### 5.1 架构

采用 `Block + BlockEntity + BlockEntityRenderer` 作为固定炮塔的初步架构。具体类型签名、注册方式、渲染管线和网络接口必须以 Minecraft 26.2、Fabric Loader 0.20.0 和模板所用 Fabric API 的实际源码为准。优先使用原版 API 及 Fabric API，Mixin 仅在没有合理公共接口且确有需求时采用，需说明原因，不默认引入 Architectury、GeckoLib、Cloth Config 等框架。

- 入口：公共侧 `ModInitializer`，客户端侧 `ClientModInitializer`，在 `fabric.mod.json` 中正确声明。
- 注册：原版 `Registry.register` / `BuiltInRegistries` 及必要的 Fabric API；创造模式物品栏使用对应版本的 Item Group API。
- 网络：使用对应版本的 Fabric Networking API、类型化 payload 及 codec；配置修改与服务端校验分离。
- 配置 UI：使用原版 `Screen`，需要容器交互时才考虑菜单与 ScreenHandler 对应机制，不引入第三方 GUI 框架。
- 渲染：遵循 26.2 的渲染状态及提交机制，优先通过原版 Blaze3D 抽象，不直接调用 OpenGL，以避免与 Vulkan 后端冲突。

```text
src/main/java/<base_package>/
├── CreativeTurrets.java # 公共入口
├── registry/           # 方块、物品、BlockEntity、实体等注册
├── block/              # 炮塔方块与交互
├── blockentity/        # 炮塔运行状态、tick、存档
├── turret/
│   ├── config/         # 配置数据、默认值与校验
│   ├── targeting/      # 目标过滤、搜索和选择
│   ├── control/        # 瞄准、冷却及状态控制
│   └── attack/         # 攻击策略及各模式实现
├── entity/             # 自定义投射物（按需）
└── network/            # 配置提交与必要数据同步

src/client/java/<base_package>/
├── CreativeTurretsClient.java  # 客户端入口
├── renderer/                  # 炮塔和投射物渲染
├── model/                     # 动态模型（按需）
├── screen/                    # 参数配置界面
└── particle/                  # 客户端表现（按需）
```

上述 `<base_package>` 预计为 `site.makedream.creativeturrets`（目录形式 `site/makedream/creativeturrets`）；截图只显示 `site.makedream.creativetur...`，P0 必须读取现有 Java package 声明、`gradle.properties` 中的 `maven_group`（若存在）及 `fabric.mod.json` 的入口声明，确认完整名称并沿用，禁止重命名为 `com.creativeturrets` 或自行修改用户命名空间。Java 包名、Maven group 和 Mod ID 分别以模板实际配置为准，不强制三者完全相同。入口类名称以模板为准，上述类名仅为架构示意。

模板已启用 Loom 的客户端与公共源码集分离，保留 `splitEnvironmentSourceSets()` 及 `loom.mods` 的源码集声明（具体 DSL 以现有模板为准）。`src/main` 不引用客户端专用类；`src/client` 承载客户端入口、渲染、配置界面等。资源与 `fabric.mod.json` 中的入口声明保持一致。目录仅为职责划分建议，不为尚未实现的功能批量建立空类或过度抽象。

#### Data Generation

- 保留模板现有的数据生成入口（如 `fabric-datagen`）、源码位置、`fabricApi` 的数据生成配置及生成资源目录；实际位置、任务名称以模板为准，不凭旧版示例重新配置。
- 后续按需要使用 Data Generation 生成方块状态、模型、掉落表、标签及其他适用资源；创造模式专用设计不要求合成配方，不为使用数据生成而额外引入生存玩法。
- 自定义动态模型、贴图及音效等可继续手工维护；避免同一资源 ID 同时存在于手写和生成目录。
- 修改生成器后执行对应数据生成任务，再执行构建；确认生成资源正确纳入最终 JAR。生成资源是否提交 Git 沿用模板约定，确保构建可复现。

### 5.2 服务端权威与持久化

- 游戏逻辑运行在逻辑服务端，包括单人游戏的集成服务端；客户端仅承担渲染、界面与必要的预测/插值。
- 客户端配置请求由服务端验证玩家创造模式权限、距离、方块类型、区块状态、字段范围及枚举合法性，拒绝异常请求。
- 炮塔配置和必要状态通过 BlockEntity 对应的版本化序列化机制保存；目标引用等临时运行状态不必持久化。缺失或非法字段应安全回退。
- 只同步客户端实际需要的数据；配置修改及时同步，动态角度采用合理更新频率和插值，不逐 tick 广播全部配置。
- 客户端专用类与公共逻辑隔离，避免服务端类加载错误；不因当前仅在创造模式单人游玩而将游戏逻辑全部放在客户端。

### 5.3 性能与游戏逻辑

- 使用范围查询与目标缓存，避免每 tick 扫描所有实体；初期可每 5–10 tick 搜索一次，无效目标及时重选，频率可按性能测试调整。
- 开火前检查目标有效性、范围、冷却、瞄准角度和障碍物；机枪及激光须处理射线路径上的实际碰撞。
- 炮塔拆除或区块卸载后停止其后续攻击，不强制加载区块；限制极端范围、爆炸半径、射速和投射物寿命。
- 地形破坏仅使用游戏世界内的方块操作，不涉及存档目录等文件系统操作。
- 攻击模式采用轻量策略设计，共享目标选择、瞄准与冷却逻辑，避免复制整套炮塔实现。

### 5.4 模型与资源

- 第一阶段允许使用简单占位模型；后续使用 Blockbench 或原版资源方式实现像素风格模型。
- 底座固定、炮身水平旋转（Yaw）、炮管垂直俯仰（Pitch）；独立设置旋转轴心，确保模型方向、炮口位置与实际攻击方向一致。
- 不默认引入 GeckoLib 或其他动画库。渲染实现遵循该版本的渲染架构，不照搬旧版 BlockEntityRenderer 方法签名。
- 公共资源及 `fabric.mod.json` 置于 `src/main/resources`，客户端专用资源按模板实际源码集配置放置；生成资源目录按现有 Data Generation 配置纳入构建；遵循 26.2 的 `assets/creativeturrets/`、`data/creativeturrets/` 结构及资源格式，名称使用小写下划线。
- 支持 `zh_cn`、`en_us`；界面文本使用语言键，不硬编码。保留资源授权信息，不直接复制无授权第三方素材。

## 6. 开发阶段

| 阶段 | 任务 | 验收标准 |
| --- | --- | --- |
| P0 环境初始化 | 检查 Fabric 模板、创建项目级启动脚本及代理配置、初始化依赖 | JDK/Gradle 版本正确；Fabric 模板示例成功构建；确认客户端启动情况 |
| P1 基础工程 | 清理示例、保留用户指定的 Mod 元数据与命名空间、注册炮塔方块与物品 | 创造栏可获取、放置及拆除；无注册或资源加载错误 |
| P2 自动攻击 | 目标选择、冷却、视线检测、机枪攻击 | 可攻击敌对生物；默认不伤害玩家及非目标生物；无穿墙攻击 |
| P3 动态模型 | 底座、炮身、炮管与旋转俯仰 | 模型正确显示，能追踪地面及空中目标，攻击方向一致 |
| P4 配置系统 | 配置界面、数据校验、网络同步、存档保存 | 多座炮塔配置独立；重进世界后配置保持；非法值被拒绝 |
| P5 火炮与爆炸 | 投射物、范围伤害、地形破坏开关 | 关闭时不破坏地形；开启时按配置爆炸；验证友军保护 |
| P6 攻击扩展 | 火箭弹、激光、火焰喷射与粒子音效 | 按模式正确执行，配置项及表现匹配 |
| P7 测试发布 | 性能、异常、存档兼容性、JAR 构建 | 构建通过；独立运行环境验证；明确可安装 JAR 路径 |

按用户当前任务推进，不擅自一次性实现所有阶段。P0 优先验证原始 Fabric 模板，避免环境故障与业务代码故障混杂。

## 7. 开发规范与质量控制

- 先阅读工程现状、现有 Git 差异及相关源码，再修改；保留用户已有改动，不覆盖、不擅自回滚。
- API 依据优先级：本地目标版本源码及 Fabric 模板 > 对应版本官方文档/示例 > 其他参考。禁止凭旧版记忆猜测接口或混入其他加载器 API。
- 代码遵循 Java 命名习惯，保持模块职责单一；仅对非直观逻辑编写必要注释。说明文档及交付反馈使用中文。
- 用户只在创造模式使用，默认仅允许创造模式玩家通过 UI 修改炮塔配置；不额外设计生存模式玩法。
- 不为暂未出现的需求引入额外框架、数据库、网络服务、复杂事件总线或过度抽象；新增外部依赖或改变构建链前须取得用户同意。
- 每项代码任务结束至少执行相关编译或 `dev.bat build`；条件允许时补充与逻辑匹配的自动化测试。不得伪造运行结果。
- 游戏内验证至少覆盖：放置/拆除、多个炮塔、敌我过滤、障碍物、目标死亡和离开范围、配置重载、地形破坏开关、区块卸载和重载。
- `.gitignore` 保留 Fabric 模板原有规则，并按实际情况排除 `.gradle-user-home/`、`.gradle/`、`build/`、独立游戏运行目录、日志、存档及 IDE 临时文件；保留 Wrapper 文件与必要源资源。
- 不擅自提交 Git、推送远程、发布正式版本或安装到 SJMCL；不执行危险的全局清理命令。
- 每次交付说明：已完成内容、关键修改文件、执行命令与结果、未验证项、问题及下一步建议。必须区分构建通过与游戏内验证通过。

## 8. 首次任务执行顺序

1. 检查现有 Fabric 模板文件、JDK 25 及代理连通性，核实 Loader 0.20.0 与 Minecraft 26.2，记录实际 Fabric API、Loom、Gradle 版本，核实 `creativeTurrets` / `creativeturrets`、完整 Java 包名、Maven group、Groovy DSL、已启用的 Data Generation 与分离源码集配置。
2. 创建 `dev.bat`、项目专属 Gradle User Home 配置，补充 `.gitignore`。
3. 执行版本检查及任务列表检查，确认实际 Loom、Wrapper、运行目录以及 Data Generation 任务名称和输出目录。
4. 使用现有 Fabric 模板示例执行 `build`，必要时根据日志解决依赖下载或工具链问题。
5. 在用户要求或允许时执行开发客户端启动验证；记录是否真正进入游戏。
6. 输出初始化结果与问题清单；本轮仅初始化环境时，不提前改写示例 Mod 或实现炮塔业务。

## 9. 参考资料

- Fabric 26.2 版本说明：https://fabricmc.net/2026/06/15/262.html
- Fabric 中文开发文档：https://docs.fabricmc.net/zh_cn/develop/
- Fabric 项目结构：https://docs.fabricmc.net/zh_cn/develop/getting-started/project-structure
- Fabric Loom 配置：https://docs.fabricmc.net/zh_cn/develop/loom/options
- Fabric API 源码：https://github.com/FabricMC/fabric
- Fabric Loader 源码：https://github.com/FabricMC/fabric-loader
- Fabric 官方 Maven：https://maven.fabricmc.net/
- Gradle 网络代理：https://docs.gradle.org/current/userguide/networking.html
- Gradle Wrapper：https://docs.gradle.org/current/userguide/wrapper_plugin.html
- Gradle 构建环境：https://docs.gradle.org/current/userguide/build_environment.html

在线文档可能与本地版本存在差异，具体实现始终以目标版本的工程和源码为准。
