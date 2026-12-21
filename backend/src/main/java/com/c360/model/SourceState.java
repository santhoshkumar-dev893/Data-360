package com.c360.model;

/** What happened when one holdings or timeline source was read. Only OK and EMPTY mean the CRM answered normally. */
public enum SourceState { OK, EMPTY, TIMEOUT, SOURCE_ERROR, RATE_LIMITED, NO_PERMISSION }
