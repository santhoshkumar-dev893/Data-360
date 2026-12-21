package com.c360.zoho;

import java.util.List;
import java.util.Map;

/** One page of CRM rows; truncated is true when Zoho reports more records than were returned. */
public record RowPage(List<Map<String, Object>> rows, boolean truncated) {}
