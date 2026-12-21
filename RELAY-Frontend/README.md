# RELAY 供应链 ERP 前端

基于 ERP 原型 V1.7.2、需求规格说明书 V1.7 与技术方案设计文档 V1.1。

## 本地运行

先启动后端系统模块 `D:\ERP\Project\RELAY-Backend\RELAY-System` 中的 `Start-System.ps1`，默认端口 8080。

```bash
npm install
npm run dev
```

打开 http://127.0.0.1:5173/ 。默认使用联调模式 `hybrid`，真实登录、菜单资源、字典与角色权限来自 `relay_system`，其余业务数据使用样例。

- 目前系统库只保留系统管理员账号 `admin`，其他系统数据按要求清空。密码以模块本地初始化配置为准。数据库及签名密钥不会写入前端。
- 业务样例按租户保存在浏览器本地，草稿按租户和账号隔离。

## 工程结构

- `src/router`：注册页面及白名单，路由守卫。
- `src/layouts`：工作台布局、导航、页签与 AI 助手入口。
- `src/stores`：身份、授权及页签状态。
- `src/api`：统一请求、双 Token 会话、系统管理及业务接口。
- `src/mock`：未联调业务的样例数据。
- `src/views/system`：平台菜单管理、数据字典、企业角色与权限。
- `src/views`：工作台、业务列表、独立制单、草稿箱和工作流画布。
- `src/components`：品牌、图标、状态标签等复用组件。

## 验证与构建

```bash
npm run lint
npm run typecheck
npm run build
npm run preview
```

环境变量 `VITE_API_MODE=hybrid` 使用真实系统接口和模拟业务数据。`mock` 为完全离线演示模式，`http` 为全量接口联调模式，后者需等待相应业务服务就绪。`VITE_GATEWAY_URL` 默认 `http://127.0.0.1:8080`。

