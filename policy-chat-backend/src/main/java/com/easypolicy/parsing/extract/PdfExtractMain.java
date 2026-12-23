package com.easypolicy.parsing.extract;

import java.io.IOException;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 별도 프로세스의 시작점. 인자는 PDF 경로, 결과 JSON 경로, 최대 페이지 수다. 결과는 종료 코드로 알린다.
 */
public class PdfExtractMain {

    static final int ENCRYPTED = 2;
    static final int TOO_MANY_PAGES = 3;

    public static void main(String[] args) throws IOException {
        try (PDDocument document = PDDocument.load(Path.of(args[0]).toFile())) {
            if (document.getNumberOfPages() > Integer.parseInt(args[2])) {
                System.exit(TOO_MANY_PAGES);
            }
            JsonMapper.shared().writeValue(Path.of(args[1]).toFile(), PdfExtractor.extract(document));
        } catch (InvalidPasswordException e) {
            System.exit(ENCRYPTED);
        }
    }
}
