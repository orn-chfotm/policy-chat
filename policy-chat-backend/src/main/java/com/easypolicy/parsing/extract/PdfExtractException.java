package com.easypolicy.parsing.extract;

/** 텍스트를 뽑지 못했다. message는 화면에 그대로 보여줄 문장이다. */
public class PdfExtractException extends RuntimeException {

    public PdfExtractException(String message) {
        super(message);
    }
}
