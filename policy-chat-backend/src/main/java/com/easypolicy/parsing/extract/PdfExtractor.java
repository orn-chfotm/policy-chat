package com.easypolicy.parsing.extract;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import technology.tabula.ObjectExtractor;
import technology.tabula.Table;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

/** PDF의 줄과 표를 위에서 아래 순서로 뽑는다. 선으로 칸이 나뉜 표만 표로 알아본다. */
class PdfExtractor {

    static ExtractedPdf extract(PDDocument document) throws IOException {
        SpreadsheetExtractionAlgorithm algorithm = new SpreadsheetExtractionAlgorithm();
        // document를 닫는 것은 부른 쪽이 한다
        ObjectExtractor tableExtractor = new ObjectExtractor(document);
        List<ExtractedPdf.Page> pages = new ArrayList<>();
        for (int number = 1; number <= document.getNumberOfPages(); number++) {
            List<Table> tables = algorithm.extract(tableExtractor.extract(number)).stream()
                    .filter(PdfExtractor::isMeaningful)
                    .sorted(Comparator.comparingDouble(Table::getTop))
                    .toList();
            pages.add(new ExtractedPdf.Page(number, new PageStripper(tables).strip(document, number)));
        }
        return new ExtractedPdf(pages);
    }

    // 글상자나 머리글 한 줄도 표로 잡힌다. 2행 2열 이상이고 절반 넘게 찬 것만 표로 본다
    private static boolean isMeaningful(Table table) {
        if (table.getRowCount() < 2 || table.getColCount() < 2) {
            return false;
        }
        long filled = table.getRows().stream().flatMap(List::stream).filter(cell -> !clean(cell.getText()).isEmpty())
                .count();
        return filled * 2 > (long) table.getRowCount() * table.getColCount();
    }

    private static String toText(Table table) {
        return table.getRows().stream()
                .map(row -> row.stream().map(cell -> clean(cell.getText())).collect(Collectors.joining(" | ")))
                .collect(Collectors.joining("\n"));
    }

    // PostgreSQL이 받지 않는 NUL 같은 제어 문자를 없애고 공백을 하나로 줄인다
    private static String clean(String text) {
        return text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
    }

    /** 표 영역의 글자를 빼고 줄을 모은다. 표는 그 위치에 블록 하나로 넣는다. */
    private static class PageStripper extends PDFTextStripper {

        private final List<Table> tables;
        private final List<ExtractedPdf.Block> blocks = new ArrayList<>();
        private final StringBuilder line = new StringBuilder();
        private float lineY;
        private int nextTable;

        PageStripper(List<Table> tables) throws IOException {
            this.tables = tables;
            setSortByPosition(true);
        }

        List<ExtractedPdf.Block> strip(PDDocument document, int number) throws IOException {
            setStartPage(number);
            setEndPage(number);
            getText(document);
            endLine();
            addTablesAbove(Float.MAX_VALUE);
            return blocks;
        }

        @Override
        protected void processTextPosition(TextPosition text) {
            float x = text.getXDirAdj() + text.getWidthDirAdj() / 2;
            float y = text.getYDirAdj() - text.getHeightDir() / 2;
            if (tables.stream().noneMatch(table -> table.contains(x, y))) {
                super.processTextPosition(text);
            }
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            if (line.isEmpty() && !positions.isEmpty()) {
                lineY = positions.getFirst().getYDirAdj();
            }
            line.append(text);
        }

        @Override
        protected void writeWordSeparator() {
            line.append(' ');
        }

        @Override
        protected void writeLineSeparator() {
            endLine();
        }

        private void endLine() {
            String text = clean(line.toString());
            line.setLength(0);
            if (!text.isEmpty()) {
                addTablesAbove(lineY);
                blocks.add(new ExtractedPdf.Block(false, text));
            }
        }

        private void addTablesAbove(float y) {
            while (nextTable < tables.size() && tables.get(nextTable).getTop() < y) {
                blocks.add(new ExtractedPdf.Block(true, toText(tables.get(nextTable++))));
            }
        }
    }
}
