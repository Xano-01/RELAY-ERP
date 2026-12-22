CREATE TABLE IF NOT EXISTS mdm_tenant_lock (tenant_code VARCHAR(64) PRIMARY KEY);
CREATE TABLE IF NOT EXISTS mdm_warehouse_category (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(40) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_code (tenant_code,code),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_warehouse (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  kind VARCHAR(40) NOT NULL,
  manager VARCHAR(100) NOT NULL,
  tel VARCHAR(40) NOT NULL DEFAULT '',
  address VARCHAR(240) NOT NULL DEFAULT '',
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_company_account (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  holder VARCHAR(160) NOT NULL,
  bank VARCHAR(160) NOT NULL,
  account_no VARCHAR(32) NOT NULL,
  default_flag TINYINT NULL,
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  UNIQUE KEY uq_account (tenant_code,account_no),
  UNIQUE KEY uq_default (tenant_code,default_flag),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_partner_category (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  category_type VARCHAR(16) NOT NULL,
  UNIQUE KEY uq_code (tenant_code,category_type,code),
  UNIQUE KEY uq_name (tenant_code,category_type,name),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_partner (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  partner_type VARCHAR(16) NOT NULL,
  category_id VARCHAR(36) NOT NULL,
  grade VARCHAR(32) NOT NULL DEFAULT '',
  relationship VARCHAR(32) NOT NULL DEFAULT '',
  contact VARCHAR(100) NOT NULL,
  tel VARCHAR(40) NOT NULL,
  email VARCHAR(160) NOT NULL DEFAULT '',
  region VARCHAR(120) NOT NULL DEFAULT '',
  since_date DATE NOT NULL,
  method_id VARCHAR(36) NOT NULL,
  credit_limit DECIMAL(19,2) NOT NULL DEFAULT 0,
  uscc VARCHAR(18) NULL,
  bank VARCHAR(160) NOT NULL DEFAULT '',
  bank_no VARCHAR(32) NOT NULL DEFAULT '',
  address VARCHAR(240) NOT NULL DEFAULT '',
  owner VARCHAR(100) NOT NULL DEFAULT '',
  UNIQUE KEY uq_code (tenant_code,partner_type,code),
  UNIQUE KEY uq_name (tenant_code,partner_type,name),
  UNIQUE KEY uq_uscc (tenant_code,partner_type,uscc),
  KEY idx_category (tenant_code,category_id),
  KEY idx_method (tenant_code,method_id),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_department (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  parent_id VARCHAR(36) NULL,
  owner VARCHAR(100) NOT NULL DEFAULT '',
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  KEY idx_parent (tenant_code,parent_id),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_employee (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  department_id VARCHAR(36) NOT NULL,
  job VARCHAR(100) NOT NULL DEFAULT '',
  phone VARCHAR(40) NOT NULL DEFAULT '',
  UNIQUE KEY uq_code (tenant_code,code),
  KEY idx_department (tenant_code,department_id),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_cash_category (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  cash_type VARCHAR(16) NOT NULL,
  UNIQUE KEY uq_code (tenant_code,cash_type,code),
  UNIQUE KEY uq_name (tenant_code,cash_type,name),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_payment_method (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  platform_value VARCHAR(100) NULL,
  platform_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  UNIQUE KEY uq_platform (tenant_code,platform_value),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_single_unit (
  id VARCHAR(36) PRIMARY KEY, tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(100) NOT NULL, name VARCHAR(160) NOT NULL,
  allow_decimal BOOLEAN NOT NULL DEFAULT FALSE, enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '', version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_code (tenant_code,code),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_unit_plan (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  base_unit VARCHAR(100) NOT NULL,
  base_label VARCHAR(120) NOT NULL,
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  KEY idx_tenant_updated (tenant_code,updated_at)
);
CREATE TABLE IF NOT EXISTS mdm_unit_line (
  tenant_code VARCHAR(64) NOT NULL, plan_id VARCHAR(36) NOT NULL,
  unit_code VARCHAR(100) NOT NULL, unit_label VARCHAR(120) NOT NULL, factor DECIMAL(19,12) NOT NULL, sort_order INT NOT NULL,
  PRIMARY KEY(tenant_code,plan_id,unit_code),
  UNIQUE KEY uq_factor (tenant_code,plan_id,factor)
);
CREATE TABLE IF NOT EXISTS mdm_product_category (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  parent_id VARCHAR(36) NULL,
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name),
  KEY idx_parent (tenant_code,parent_id)
);
CREATE TABLE IF NOT EXISTS mdm_attribute (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  UNIQUE KEY uq_code (tenant_code,code),
  UNIQUE KEY uq_name (tenant_code,name)
);
CREATE TABLE IF NOT EXISTS mdm_attribute_value (
  id VARCHAR(36) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  attribute_id VARCHAR(36) NOT NULL,
  UNIQUE KEY uq_code (tenant_code,attribute_id,code),
  UNIQUE KEY uq_name (tenant_code,attribute_id,name)
);
CREATE TABLE IF NOT EXISTS mdm_sku_attribute (
  tenant_code VARCHAR(64) NOT NULL,
  sku_id VARCHAR(36) NOT NULL,
  attribute_id VARCHAR(36) NOT NULL,
  value_id VARCHAR(36) NOT NULL,
  PRIMARY KEY (tenant_code,sku_id,attribute_id),
  KEY idx_value (tenant_code,value_id)
);
CREATE TABLE IF NOT EXISTS mdm_product (
  id VARCHAR(36) PRIMARY KEY, tenant_code VARCHAR(64) NOT NULL, name VARCHAR(160) NOT NULL,
  model VARCHAR(120) NOT NULL, category VARCHAR(80) NOT NULL, brand VARCHAR(80) NOT NULL DEFAULT '',
  tax_rate DECIMAL(6,2) NOT NULL,
  KEY idx_name (tenant_code,name)
);
CREATE TABLE IF NOT EXISTS mdm_product_spec (
  id VARCHAR(36) PRIMARY KEY, tenant_code VARCHAR(64) NOT NULL, product_id VARCHAR(36) NOT NULL,
  color VARCHAR(64) NOT NULL DEFAULT '', size VARCHAR(64) NOT NULL DEFAULT '', material VARCHAR(64) NOT NULL DEFAULT '',
  UNIQUE KEY uq_spec (tenant_code,product_id,color,size,material)
);
CREATE TABLE IF NOT EXISTS mdm_sku (
  id VARCHAR(36) PRIMARY KEY, tenant_code VARCHAR(64) NOT NULL, product_id VARCHAR(36) NOT NULL,
  spec_id VARCHAR(36) NOT NULL, code VARCHAR(64) NOT NULL, barcode VARCHAR(80) NULL,
  unit_plan_id VARCHAR(36) NOT NULL, purchase_factor DECIMAL(19,12) NOT NULL, sales_factor DECIMAL(19,12) NOT NULL,
  price DECIMAL(19,2) NOT NULL, cost DECIMAL(19,2) NOT NULL,
  supplier_id VARCHAR(36) NULL, warehouse_id VARCHAR(36) NOT NULL,
  lot_managed BOOLEAN NOT NULL DEFAULT FALSE, serial_managed BOOLEAN NOT NULL DEFAULT FALSE,
  shelf_life INT NOT NULL DEFAULT 0, origin VARCHAR(100) NOT NULL DEFAULT '',
  enabled BOOLEAN NOT NULL DEFAULT TRUE, remark VARCHAR(500) NOT NULL DEFAULT '',
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_sku (tenant_code,code), UNIQUE KEY uq_barcode(tenant_code,barcode),
  UNIQUE KEY uq_spec_sku(tenant_code,spec_id), KEY idx_product(tenant_code,product_id),
  KEY idx_plan(tenant_code,unit_plan_id), KEY idx_warehouse(tenant_code,warehouse_id)
);
CREATE TABLE IF NOT EXISTS mdm_sku_warehouse (
  tenant_code VARCHAR(64) NOT NULL, sku_id VARCHAR(36) NOT NULL, warehouse_id VARCHAR(36) NOT NULL,
  safety_stock DECIMAL(19,4) NOT NULL DEFAULT 0, max_stock DECIMAL(19,4) NOT NULL DEFAULT 0,
  lead_days INT NOT NULL DEFAULT 0, min_purchase DECIMAL(19,4) NOT NULL DEFAULT 1,
  location VARCHAR(120) NOT NULL DEFAULT '',
  PRIMARY KEY(tenant_code,sku_id,warehouse_id)
);
CREATE TABLE IF NOT EXISTS mdm_number_rule (
  tenant_code VARCHAR(64) NOT NULL, document_type VARCHAR(40) NOT NULL, name VARCHAR(100) NOT NULL,
  prefix VARCHAR(12) NOT NULL, period VARCHAR(32) NOT NULL, width INT NOT NULL,
  next_number BIGINT NOT NULL, customized BOOLEAN NOT NULL DEFAULT FALSE,
  version BIGINT NOT NULL DEFAULT 1, updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY(tenant_code,document_type), UNIQUE KEY uq_prefix(tenant_code,prefix)
);
CREATE TABLE IF NOT EXISTS mdm_number_issue (
  tenant_code VARCHAR(64) NOT NULL, document_type VARCHAR(40) NOT NULL, document_id VARCHAR(64) NOT NULL,
  code VARCHAR(64) NOT NULL, issued_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY(tenant_code,document_type,document_id), UNIQUE KEY uq_issued(tenant_code,code)
);
CREATE TABLE IF NOT EXISTS mdm_audit_log (
  id VARCHAR(36) PRIMARY KEY, tenant_code VARCHAR(64) NOT NULL, user_id VARCHAR(64) NOT NULL,
  resource_key VARCHAR(64) NOT NULL, record_id VARCHAR(64) NOT NULL, action VARCHAR(32) NOT NULL,
  before_value JSON NULL, after_value JSON NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_record (tenant_code,resource_key,record_id,created_at)
);

ALTER TABLE mdm_product ADD COLUMN IF NOT EXISTS category_id VARCHAR(36) NULL;
ALTER TABLE mdm_product ADD COLUMN IF NOT EXISTS image_key VARCHAR(255) NULL;
ALTER TABLE mdm_product ADD COLUMN IF NOT EXISTS attribute_type_ids JSON NULL;
ALTER TABLE mdm_product_spec ADD COLUMN IF NOT EXISTS attribute_signature VARCHAR(64) NULL;
INSERT IGNORE INTO mdm_product_category(id,tenant_code,code,name)
SELECT UUID(),tenant_code,CONCAT('LEGACY-',LEFT(SHA2(category,256),24)),category FROM mdm_product
WHERE category<>'' AND category_id IS NULL GROUP BY tenant_code,category;
UPDATE mdm_product p JOIN mdm_product_category c ON c.tenant_code=p.tenant_code AND c.name=p.category AND c.deleted_at IS NULL
SET p.category_id=c.id WHERE p.category_id IS NULL;
ALTER TABLE mdm_unit_line ADD COLUMN IF NOT EXISTS units_per_base DECIMAL(19,12) NULL;

INSERT IGNORE INTO mdm_single_unit(id,tenant_code,code,name,allow_decimal)
SELECT UUID(),p.tenant_code,p.base_unit,MIN(p.base_label),TRUE FROM mdm_unit_plan p
WHERE NOT EXISTS (
    SELECT 1 FROM mdm_single_unit u WHERE u.tenant_code=p.tenant_code AND u.code=p.base_unit
)
GROUP BY p.tenant_code,p.base_unit;

ALTER TABLE mdm_tenant_lock ADD COLUMN IF NOT EXISTS mutation_seq BIGINT NOT NULL DEFAULT 0;
ALTER TABLE mdm_warehouse ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_warehouse_category ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_warehouse_category ADD COLUMN IF NOT EXISTS parent_id VARCHAR(36) NULL;
ALTER TABLE mdm_company_account ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_partner_category ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_partner_category ADD COLUMN IF NOT EXISTS parent_id VARCHAR(36) NULL;
ALTER TABLE mdm_partner ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_department ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_employee ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_cash_category ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_payment_method ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_single_unit ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_unit_plan ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;
ALTER TABLE mdm_sku ADD COLUMN IF NOT EXISTS single_unit_id VARCHAR(36) NULL;
ALTER TABLE mdm_sku ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP(3) NULL;

CREATE TABLE IF NOT EXISTS mdm_reference_option (
  option_type VARCHAR(32) NOT NULL, code VARCHAR(100) NOT NULL, name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE, sort_order INT NOT NULL DEFAULT 0,
  PRIMARY KEY(option_type,code)
);
INSERT IGNORE INTO mdm_reference_option(option_type,code,name,sort_order) VALUES
('WAREHOUSE','CENTRAL','中心仓',10),('WAREHOUSE','TRANSFER','周转仓',20),
('WAREHOUSE','PARTS','配件仓',30),('WAREHOUSE','SPARE','备件仓',40),
('WAREHOUSE','FINISHED','成品仓',50),('WAREHOUSE','MATERIAL','原料仓',60),('WAREHOUSE','OTHER','其他',70);
