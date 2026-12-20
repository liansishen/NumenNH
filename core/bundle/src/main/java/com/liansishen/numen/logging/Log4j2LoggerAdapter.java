package com.liansishen.numen.logging;

import org.apache.logging.log4j.LogManager;
import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.LegacyAbstractLogger;
import org.slf4j.helpers.MessageFormatter;

/**
 * SLF4J 2.0 logger adapter delegating to Log4j2 2.0-beta9 public Logger methods.
 */
final class Log4j2LoggerAdapter extends LegacyAbstractLogger {

    private static final long serialVersionUID = 1L;

    private final transient org.apache.logging.log4j.Logger delegate;

    Log4j2LoggerAdapter(String name) {
        this.name = name;
        this.delegate = LogManager.getLogger(name);
    }

    @Override
    protected String getFullyQualifiedCallerName() {
        return Log4j2LoggerAdapter.class.getName();
    }

    @Override
    protected void handleNormalizedLoggingCall(Level level, Marker marker, String messagePattern, Object[] arguments,
        Throwable throwable) {
        String message;
        if (arguments != null && arguments.length > 0) {
            FormattingTuple tuple = MessageFormatter.arrayFormat(messagePattern, arguments);
            message = tuple.getMessage();
            if (throwable == null) {
                throwable = tuple.getThrowable();
            }
        } else {
            message = messagePattern;
        }
        switch (level) {
            case TRACE -> {
                if (throwable != null) {
                    delegate.trace(message, throwable);
                } else {
                    delegate.trace(message);
                }
            }
            case DEBUG -> {
                if (throwable != null) {
                    delegate.debug(message, throwable);
                } else {
                    delegate.debug(message);
                }
            }
            case INFO -> {
                if (throwable != null) {
                    delegate.info(message, throwable);
                } else {
                    delegate.info(message);
                }
            }
            case WARN -> {
                if (throwable != null) {
                    delegate.warn(message, throwable);
                } else {
                    delegate.warn(message);
                }
            }
            case ERROR -> {
                if (throwable != null) {
                    delegate.error(message, throwable);
                } else {
                    delegate.error(message);
                }
            }
        }
    }

    @Override
    public boolean isTraceEnabled() {
        return delegate.isTraceEnabled();
    }

    @Override
    public boolean isDebugEnabled() {
        return delegate.isDebugEnabled();
    }

    @Override
    public boolean isInfoEnabled() {
        return delegate.isInfoEnabled();
    }

    @Override
    public boolean isWarnEnabled() {
        return delegate.isWarnEnabled();
    }

    @Override
    public boolean isErrorEnabled() {
        return delegate.isErrorEnabled();
    }
}
