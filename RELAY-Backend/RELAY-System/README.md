# RELAY-System

Java 21 / Spring Boot 3.5 / MyBatis / TiDB。系统模块使用独立数据库 `relay_system`，接口前缀 `/api/v1`。

## IntelliJ IDEA 本地运行

首次使用 IDEA 或服务器配置变更后，在模块根目录执行

```powershell
pwsh -File .\Start-System.ps1 -PrepareIdea
```

脚本会生成 Git 忽略的 `.local/idea-runtime.yml`，Spring Boot 从模块目录或 RELAY-Backend 根目录启动时，都会读取该模块的本地配置。数据库连接和其他凭据仅保留在本地文件中，环境变量优先于该文件。

在 IDEA 中选择 `RELAY-System (本地)` 运行配置。项目 SDK 和运行 JRE 均推荐使用 Maven 要求的 Java 21。也可从后端根目录或模块目录直接运行主类 `com.relay.system.RelaySystemApplication`。本机默认端口为 8080。

## 启动

```powershell
pwsh -File .\Start-System.ps1 -Build
```

脚本从 `D:\ERP\服务器\数据库与Redis.txt` 读取进程环境配置，签名密钥与初始口令位于被 Git 忽略的 `.local`。启动时幂等建表；仅在菜单表为空时初始化注册资源，仅在用户表为空时根据 `RELAY_BOOTSTRAP_PASSWORD` 初始化系统管理员 `admin`。不会自动生成演示租户、角色、字典或其他业务数据。

系统管理员直接使用平台身份域内已启用的资源。企业角色依赖平台开放资源与实际授权数据。本机 HTTP 联调由启动脚本启用 `RELAY_LOCAL_HTTP_COOKIE`，仅对受信任的 loopback Origin 使用独立的 HttpOnly/SameSite=Strict Cookie。正式 HTTPS 入口使用 `__Secure-erp_rt` 并保持 `RELAY_LOCAL_HTTP_COOKIE=false`。访问令牌为 RS256 JWT，刷新令牌在数据库事务内轮换和撤销。

在本机开发模式直接使用 Postman/curl 调用 127.0.0.1:8080 的认证接口时，可省略浏览器专用 Origin 与 X-Relay-Client 请求头。请求仍需 Content-Type: application/json；非可信 Origin / 跨站浏览器请求会拒绝。正式环境关闭该本机开发例外。
