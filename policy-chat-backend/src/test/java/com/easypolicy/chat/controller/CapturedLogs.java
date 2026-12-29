package com.easypolicy.chat.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.LoggerFactory;

/** 테스트하는 동안의 모든 로그. */
final class CapturedLogs implements AutoCloseable {

    private final Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    CapturedLogs() {
        appender.list = new CopyOnWriteArrayList<>();
        appender.start();
        root.addAppender(appender);
    }

    /** 메시지에 {@code text}가 있는 로그 */
    List<ILoggingEvent> containing(String text) {
        return appender.list.stream().filter(event -> event.getFormattedMessage().contains(text)).toList();
    }

    /** 오류 로그와 이 프로젝트가 남긴 경고 로그 */
    List<String> problems() {
        return appender.list.stream()
                .filter(event -> event.getLevel() == Level.ERROR
                        || event.getLevel() == Level.WARN && event.getLoggerName().startsWith("com.easypolicy"))
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    /** 메시지와 stack trace를 합친 전체 내용 */
    String text() {
        StringBuilder text = new StringBuilder();
        for (ILoggingEvent event : appender.list) {
            text.append(event.getFormattedMessage()).append('\n');
            if (event.getThrowableProxy() != null) {
                text.append(ThrowableProxyUtil.asString(event.getThrowableProxy())).append('\n');
            }
        }
        return text.toString();
    }

    @Override
    public void close() {
        root.detachAppender(appender);
    }
}
