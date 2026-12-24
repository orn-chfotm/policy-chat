package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.EmbeddingPort;
import java.util.List;

/** Ollama {@code /api/embed} 어댑터. */
public class OllamaEmbeddingAdapter implements EmbeddingPort {

    public OllamaEmbeddingAdapter(EmbeddingProperties properties) {
    }

    @Override
    public String modelProfile() {
        return "";
    }

    @Override
    public String fetchModelProfile() {
        return "";
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        return List.of();
    }
}
