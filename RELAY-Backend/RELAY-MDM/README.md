# RELAY-MDM 基础资料模块

使用 Java 21 和 Spring Boot。模块连接同一数据库服务器上的 `relay_mdm` 库，启动时初始化目录表。新环境先创建 `relay_mdm` 库，再启动 RELAY-System 和本模块。

在模块目录运行 `pwsh -File .\Start-MDM.ps1 -Build`。IDEA 中可运行 `pwsh -File .\Start-MDM.ps1 -PrepareIdea` 生成忽略提交的连接配置，再导入本模块的 `pom.xml`，运行 **RELAY-MDM (本地)**。从 RELAY-Backend 根目录启动时也会自动读取模块的本地配置。默认端口为 8081。前端 Vite 将 `/api/v1/mdm` 转发到本模块，其他 API 转发到 8080。

## 接口契约

- 列表收到 `keyword`、`status`、`pageNum` 和 `pageSize`，按 `{list,total}` 返回。供应商和客户支持分类筛选，分类目录支持 parentId 查询下级分类。
- 创建用 POST，编辑用 PUT 并提交详情返回的 `version`。租户编号从 System 校验后的身份取得。查询、创建、编辑和导出按菜单授权。
- `GET /api/v1/mdm/references?context=页面标识` 提供档案和制单引用。制单只返回启用、可使用的档案。
- `GET /api/v1/mdm/{kind}/category-tree` 返回客户分类、供应商分类或仓库分类的目录和有权限读取的归属档案。分类使用 parentId 保存上级目录，空值表示一级分类。
- `GET /api/v1/mdm/{kind}/export` 返回筛选结果，`POST /api/v1/mdm/{kind}/import` 接收最多 500 个档案对象。导入使用单库事务。
- `POST /api/v1/mdm/numbering/{type}/issue` 为实际业务提交预留，以 `documentId` 幂等发号。编辑编号规则的页面显示下一编号预览。当前样例单据不消耗正式流水号。
- 资料状态、税率和编码日期段复用 System 公共字典。结算方式和计量单位由租户维护。客户和供应商使用档案启用状态控制可用性。MDM 通过 HTTP 调用 System，不连接系统库。

日常操作记录保存在本库 `mdm_audit_log`。公司账户列表和导出掩码银行账号。
- 仓库类型引用本租户的仓库分类编码。通过 /api/v1/mdm/warehouse-types 维护分类，仓库表单通过 references?context=stores 获取。旧仓库使用中的类型会保留原编码并迁移到分类表。
- 单计量单位使用 /api/v1/mdm/single-units 维护，allowDecimal 为是否允许小数的档案属性。多计量单位的 baseUnit 使用单计量单位编码。换算行选择有效的单计量单位并填写 1 个基本单位对应的数量 unitsPerBase。禁止小数的单位只能填写整数数量。factor 仍表示每个换算单位包含的基本单位数量，供商品和制单引用。旧方案保留已有 factor。

