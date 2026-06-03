package com.nova.agent.model;

import java.util.List;

public record ChatRequest(String message, String provider, String sessionId, List<ChatAttachment> attachments) {
}
