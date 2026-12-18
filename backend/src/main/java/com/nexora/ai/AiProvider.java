package com.nexora.ai;

import java.util.List;
import java.util.function.Consumer;

public interface AiProvider {
    record Turn(boolean user, String content) {}

    String label();

    boolean mock();

    /** Answers the last user turn, calling business tools as needed. Returns the full answer text. */
    String chat(List<Turn> history, Consumer<ToolResult> onResult, Consumer<String> onToken);

    /** Single completion without tools. Not available in demo mode. */
    String complete(String system, String user);
}
