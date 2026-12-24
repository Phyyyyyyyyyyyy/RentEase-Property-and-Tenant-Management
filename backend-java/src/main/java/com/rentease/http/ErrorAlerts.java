package com.rentease.http;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.ErrorResponse;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import com.rentease.config.AppConfig;

import io.sentry.Sentry;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.SentryException;

/**
 * Optional alerts for unexpected server errors, through Sentry. Off unless SENTRY_DSN is set.
 *
 * Only the type of error and where in the code it happened are sent, never its message (database
 * errors can quote what someone typed), the request, or the user. Alerts go out in the background,
 * and a problem with Sentry never affects the site.
 */
class ErrorAlerts {
    private static final Logger log = LoggerFactory.getLogger(ErrorAlerts.class);

    private final boolean on;

    ErrorAlerts(AppConfig config) {
        on = !config.sentryDsn.isEmpty() && start(config);
    }

    boolean isOn() {
        return on;
    }

    void report(Exception error) {
        // Not faults in the app: a request Spring itself refused, or a visitor who left mid-reply.
        if (!on || error instanceof ErrorResponse || error instanceof AsyncRequestNotUsableException) return;
        try {
            Sentry.captureException(error);
        } catch (RuntimeException | LinkageError e) {
            log.warn("Could not send an error alert: {}", e.getClass().getName());
        }
    }

    private static boolean start(AppConfig config) {
        try {
            Sentry.init(options -> configure(options, config));
            log.info("error alerts: on (Sentry)");
            return true;
        } catch (RuntimeException | LinkageError e) {
            // The setting itself is not logged.
            log.warn("error alerts: off, because SENTRY_DSN is not valid. Copy it again from Sentry.");
            return false;
        }
    }

    private static void configure(SentryOptions options, AppConfig config) {
        options.setDsn(config.sentryDsn);
        options.setEnvironment(config.onRender ? "production" : "local");
        options.setSendDefaultPii(false);
        options.setAttachServerName(false);
        options.setMaxBreadcrumbs(0);
        options.setEnableAutoSessionTracking(false);
        options.setEnableUncaughtExceptionHandler(false);
        options.setBeforeSend((event, hint) -> withoutPersonalData(event));
    }

    private static SentryEvent withoutPersonalData(SentryEvent event) {
        List<SentryException> exceptions = event.getExceptions();
        if (exceptions != null) exceptions.forEach(e -> e.setValue(null));
        event.setMessage(null);
        event.setUser(null);
        event.setRequest(null);
        event.setBreadcrumbs(null);
        event.setExtras(null);
        return event;
    }
}
