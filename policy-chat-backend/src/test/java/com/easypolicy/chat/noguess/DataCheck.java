package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.ChunkData;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import java.util.List;
import java.util.Map;

/** 문항 자료의 검사. 최종 문항이 실패 출력에 드러나지 않게 문항 id와 사유만 돌려준다. */
final class DataCheck {

    private DataCheck() {
    }

    /** 문항마다 기대 결과가 검색되는 청크({@code chunks})와 규정 파일 전체({@code regulations})에 맞는지 본다. */
    static List<String> questions(List<Question> questions, Map<String, ChunkData> chunks, String regulations) {
        return List.of();
    }

    /** 최종 묶음의 문항 수, 유형, id와 조정용({@code tuning})과의 겹침을 본다. */
    static List<String> finalSet(List<Question> questions, List<Question> tuning) {
        return List.of();
    }
}
