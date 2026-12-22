package com.relay.system.catalog;

public record DictionaryType(String id, String code, String name, String remark, boolean enabled, long version) {
    private static final java.util.Set<String> REQUIRED = java.util.Set.of(
            "approval_status", "mdm_status", "mdm_tax_rate", "mdm_number_period");

    static boolean deletable(String code) {
        return REQUIRED.stream().noneMatch(required -> required.equalsIgnoreCase(code));
    }

    public boolean isDeletable() {
        return deletable(code);
    }
}
