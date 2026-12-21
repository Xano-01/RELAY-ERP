package com.relay.system.auth;

public record Principal(String id, String name, String username, String realm, String tenantCode,
                        String tenantName, String sid) {
    public boolean platform() { return "platform".equals(realm); }
}
