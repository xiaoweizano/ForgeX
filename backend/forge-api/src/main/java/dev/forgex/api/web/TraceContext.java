package dev.forgex.api.web;

import dev.forgex.common.trace.TraceIds;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

/** Access to the request-scoped trace identifier. */
public final class TraceContext {

    public static final String REQUEST_ATTRIBUTE = TraceContext.class.getName() + ".traceId";
    public static final String MDC_KEY = "traceId";
    private static final String FALLBACK = "no-trace";

    private TraceContext() {}

    public static String from(HttpServletRequest request) {
        Object attribute = request.getAttribute(REQUEST_ATTRIBUTE);
        if (attribute instanceof String traceId && TraceIds.isValid(traceId)) {
            return traceId;
        }
        String fromMdc = MDC.get(MDC_KEY);
        return TraceIds.isValid(fromMdc) ? fromMdc : FALLBACK;
    }
}
