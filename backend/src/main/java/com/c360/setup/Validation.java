package com.c360.setup;

import java.util.List;

/** The result of checking a configuration: errors block publishing, warnings do not. */
public record Validation(boolean ok, List<Issue> errors, List<Issue> warnings) {
    /** where is a path such as holdings[Loans|Loans].valueField, timeline[Calls|Calls].timeField or customer.fields.displayName. */
    public record Issue(String where, String message) {}
}
