package com.lc.aiphotoediting.session.dto;

import com.lc.aiphotoediting.run.dto.RunOut;

public record ToolInvokeOut(RunOut run, SessionDetailOut session) {
}
