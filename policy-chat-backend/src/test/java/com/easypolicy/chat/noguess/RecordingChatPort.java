package com.easypolicy.chat.noguess;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.ai.port.ChatPrompt;
import com.easypolicy.chat.noguess.Results.ModelCall;
import java.util.ArrayList;
import java.util.List;

/** 실제 {@link ChatPort}를 감싸 모델의 원래 출력과 토큰 수를 모은다. */
final class RecordingChatPort implements ChatPort {

    private final ChatPort delegate;
    private final List<ModelCall> calls = new ArrayList<>();

    RecordingChatPort(ChatPort delegate) {
        this.delegate = delegate;
    }

    @Override
    public synchronized ChatCompletion generate(ChatPrompt prompt) {
        try {
            ChatCompletion completion = delegate.generate(prompt);
            calls.add(new ModelCall(completion.content(), completion.complete(), completion.promptTokens(),
                    completion.outputTokens(), null));
            return completion;
        } catch (ChatModelException e) {
            calls.add(new ModelCall(null, null, null, null, e.getReason().name()));
            throw e;
        }
    }

    /** 지난번 꺼낸 뒤의 호출 기록을 꺼내고 비운다. */
    synchronized List<ModelCall> drain() {
        List<ModelCall> drained = List.copyOf(calls);
        calls.clear();
        return drained;
    }
}
