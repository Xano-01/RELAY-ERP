CREATE TABLE IF NOT EXISTS sys_meta (
  meta_key VARCHAR(64) PRIMARY KEY,
  meta_value BIGINT NOT NULL
);
CREATE TABLE IF NOT EXISTS sys_tenant (
  code VARCHAR(64) PRIMARY KEY,
  name VARCHAR(160) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS sys_user (
  id VARCHAR(64) PRIMARY KEY,
  realm VARCHAR(16) NOT NULL,
  tenant_code VARCHAR(64) NOT NULL DEFAULT '',
  username VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  password_hash VARCHAR(128) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  deleted_at TIMESTAMP NULL DEFAULT NULL,
  UNIQUE KEY uq_user (realm, tenant_code, username)
);
CREATE TABLE IF NOT EXISTS sys_role (
  id VARCHAR(96) PRIMARY KEY,
  tenant_code VARCHAR(64) NOT NULL DEFAULT '',
  name VARCHAR(100) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE IF NOT EXISTS sys_user_role (
  user_id VARCHAR(64) NOT NULL,
  role_id VARCHAR(96) NOT NULL,
  PRIMARY KEY (user_id, role_id)
);
CREATE TABLE IF NOT EXISTS sys_resource (
  resource_key VARCHAR(100) PRIMARY KEY,
  parent_key VARCHAR(100) NOT NULL DEFAULT '',
  realm VARCHAR(16) NOT NULL,
  resource_type VARCHAR(16) NOT NULL,
  title VARCHAR(120) NOT NULL,
  route_key VARCHAR(80) NULL,
  permission_code VARCHAR(160) NULL,
  icon VARCHAR(64) NOT NULL DEFAULT 'Document',
  sort_order INT NOT NULL DEFAULT 0,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_route (route_key),
  UNIQUE KEY uq_permission (permission_code),
  KEY idx_resource_parent (parent_key, sort_order)
);
CREATE TABLE IF NOT EXISTS sys_role_grant (
  role_id VARCHAR(96) NOT NULL,
  resource_key VARCHAR(100) NOT NULL,
  PRIMARY KEY(role_id, resource_key)
);
CREATE TABLE IF NOT EXISTS sys_tenant_resource (
  tenant_code VARCHAR(64) NOT NULL,
  resource_key VARCHAR(100) NOT NULL,
  PRIMARY KEY(tenant_code, resource_key)
);
CREATE TABLE IF NOT EXISTS sys_dict_type (
  id VARCHAR(36) PRIMARY KEY,
  code VARCHAR(80) NOT NULL UNIQUE,
  name VARCHAR(100) NOT NULL,
  remark VARCHAR(500) NOT NULL DEFAULT '',
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS sys_dict_item (
  id VARCHAR(36) PRIMARY KEY,
  type_id VARCHAR(36) NOT NULL,
  value VARCHAR(100) NOT NULL,
  label VARCHAR(120) NOT NULL,
  sort_order INT NOT NULL DEFAULT 0,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_dict_value (type_id, value),
  KEY idx_dict_item (type_id, sort_order)
);
CREATE TABLE IF NOT EXISTS auth_session (
  sid VARCHAR(36) PRIMARY KEY,
  user_id VARCHAR(64) NOT NULL,
  realm VARCHAR(16) NOT NULL,
  tenant_code VARCHAR(64) NOT NULL DEFAULT '',
  refresh_round BIGINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL,
  expires_at BIGINT NOT NULL,
  created_at BIGINT NOT NULL,
  revoked_reason VARCHAR(100) NULL,
  KEY idx_session_user (user_id, status)
);
CREATE TABLE IF NOT EXISTS auth_refresh (
  digest CHAR(64) PRIMARY KEY,
  sid VARCHAR(36) NOT NULL,
  round_no BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL,
  expires_at BIGINT NOT NULL,
  replaced_by CHAR(64) NULL,
  UNIQUE KEY uq_refresh_round (sid, round_no)
);
CREATE TABLE IF NOT EXISTS sys_audit_log (
  id VARCHAR(36) PRIMARY KEY,
  realm VARCHAR(16) NOT NULL,
  tenant_code VARCHAR(64) NOT NULL DEFAULT '',
  user_id VARCHAR(64) NOT NULL,
  action VARCHAR(80) NOT NULL,
  target VARCHAR(160) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_audit_user (user_id, created_at)
);
CREATE TABLE IF NOT EXISTS auth_login_attempt (
  attempt_key CHAR(64) PRIMARY KEY,
  attempts INT NOT NULL,
  window_expires_at BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_tenant_profile (
  tenant_code VARCHAR(64) PRIMARY KEY,
  company_name VARCHAR(160) NOT NULL UNIQUE,
  short_name VARCHAR(64),
  uscc CHAR(18) NOT NULL UNIQUE,
  entity VARCHAR(32) NOT NULL,
  industry VARCHAR(100) NOT NULL,
  legal VARCHAR(64) NOT NULL,
  founded DATE,
  capital DECIMAL(16,2),
  region VARCHAR(128) NOT NULL,
  address VARCHAR(255) NOT NULL,
  office VARCHAR(255),
  contact VARCHAR(64) NOT NULL,
  tel VARCHAR(24) NOT NULL,
  email VARCHAR(128),
  admin_name VARCHAR(64) NOT NULL,
  admin_phone VARCHAR(24) NOT NULL,
  admin_mail VARCHAR(128) NOT NULL,
  admin_username VARCHAR(64) NOT NULL,
  invoice VARCHAR(160) NOT NULL,
  bank VARCHAR(128),
  bank_account VARCHAR(32),
  billing VARCHAR(128),
  bill_address VARCHAR(255),
  finance VARCHAR(64),
  service_plan VARCHAR(16) NOT NULL,
  start_date DATE NOT NULL,
  expiry DATE NOT NULL,
  quota INT NOT NULL,
  ai_limit INT NOT NULL,
  contract VARCHAR(80),
  remark VARCHAR(500)
);

CREATE TABLE IF NOT EXISTS sys_resource_publication (
  resource_key VARCHAR(100) PRIMARY KEY,
  scope_mode VARCHAR(16) NOT NULL
);

ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP NULL DEFAULT NULL;

ALTER TABLE sys_dict_type ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP NULL;
ALTER TABLE sys_dict_item ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP NULL;
