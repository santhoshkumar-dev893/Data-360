package com.c360.pack;

import com.c360.setup.OrgSchema;
import java.util.List;

/** The tenant's working draft: what the last scan generated, the admin's overrides on top, and the schema snapshot. */
public record DraftState(long revision, DomainPack generated, List<ConfigOp> ops, OrgSchema schema) {}
