package com.nova.agent.model;

import java.util.List;

public record ChatResponse(String sessionId, String reply, List<ToolEvent> events) {
}
