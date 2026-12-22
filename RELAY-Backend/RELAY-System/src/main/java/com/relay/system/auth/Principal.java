package com.relay.system.auth;

public record Principal(String id, String name, String username, String realm, String tenantCode,
                        String tenantName, String sid, long permissionVersion) {
    public Principal(String id, String name, String username, String realm, String tenantCode, String tenantName, String sid) {
        this(id, name, username, realm, tenantCode, tenantName, sid, -1);
    }
    public boolean platform() { return "platform".equals(realm); }
}
