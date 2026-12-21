package com.relay.system.catalog;

public record Resource(String key, String parentKey, String realm, String type, String title,
                       String routeKey, String permissionCode, String icon, int sortOrder,
                       boolean enabled, long version) {}
