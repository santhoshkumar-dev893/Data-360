package com.c360.pack;

import java.util.Map;

/**
 * One typed override on top of the generated draft. op is one of DISABLE_SOURCE, ENABLE_SOURCE, SET_FIELD,
 * SET_LABEL, SET_CUSTOMER_FIELD, SET_CUSTOMER_MODULE, ADD_HOLDING, ADD_TIMELINE, ADD_MASK, REMOVE_MASK;
 * which of the other fields it uses depends on the op. A source id is module + "|" + relatedList.
 */
public record ConfigOp(String op, String sourceId, String role, String field, String label, String module,
                       String relatedList, String channel, Map<String, String> fields) {

    public static ConfigOp disableSource(String id) { return new ConfigOp("DISABLE_SOURCE", id, null, null, null, null, null, null, null); }
    public static ConfigOp enableSource(String id) { return new ConfigOp("ENABLE_SOURCE", id, null, null, null, null, null, null, null); }
    public static ConfigOp setField(String id, String role, String field) { return new ConfigOp("SET_FIELD", id, role, field, null, null, null, null, null); }
    public static ConfigOp setLabel(String id, String label) { return new ConfigOp("SET_LABEL", id, null, null, label, null, null, null, null); }
    public static ConfigOp setCustomerField(String role, String field) { return new ConfigOp("SET_CUSTOMER_FIELD", null, role, field, null, null, null, null, null); }
    public static ConfigOp setCustomerModule(String module) { return new ConfigOp("SET_CUSTOMER_MODULE", null, null, null, null, module, null, null, null); }
    public static ConfigOp addMask(String field) { return new ConfigOp("ADD_MASK", null, null, field, null, null, null, null, null); }
    public static ConfigOp removeMask(String field) { return new ConfigOp("REMOVE_MASK", null, null, field, null, null, null, null, null); }
    public static ConfigOp addHolding(String module, String relatedList, String label, Map<String, String> fields) {
        return new ConfigOp("ADD_HOLDING", null, null, null, label, module, relatedList, null, fields);
    }
    public static ConfigOp addTimeline(String module, String relatedList, String channel, Map<String, String> fields) {
        return new ConfigOp("ADD_TIMELINE", null, null, null, null, module, relatedList, channel, fields);
    }
}
