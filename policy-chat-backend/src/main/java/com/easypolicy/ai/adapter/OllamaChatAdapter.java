package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.ai.port.ChatPrompt;

/** Ollama {@code /api/chat} 어댑터. */
public class OllamaChatAdapter implements ChatPort {

    public OllamaChatAdapter(ChatModelProperties properties) {
    }

    @Override
    public ChatCompletion generate(ChatPrompt prompt) {
        return new ChatCompletion("", false, null, null);
    }
}
