package com.relay.system.catalog;

public record DictionaryItem(String id, String typeId, String value, String label, int sortOrder,
                             boolean enabled, long version) {}
