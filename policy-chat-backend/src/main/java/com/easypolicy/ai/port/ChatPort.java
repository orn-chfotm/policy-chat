package com.easypolicy.ai.port;

/** 답변 생성 모델 호출. */
public interface ChatPort {

    /**
     * 모델을 한 번 부른다. 재시도하지 않고 끝까지 받은 답을 돌려준다. 호출한 스레드를 interrupt하면 연결을 끊어 생성을
     * 멈추고 interrupt 상태를 남긴 채 실패한다.
     *
     * @throws ChatModelException 제한 시간 초과, 연결 실패, 잘못된 응답, 취소. 구별은 {@code getReason()}
     */
    ChatCompletion generate(ChatPrompt prompt);
}
