package com.example.health;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.slf4j.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RequestLogging extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestLogging.class);

    @EventListener(ApplicationReadyEvent.class)
    public void started() {
        log.atInfo().addKeyValue("event", "app_started").log("Application ready");
    }

    @EventListener(ContextClosedEvent.class)
    public void stopped() {
        log.atInfo().addKeyValue("event", "app_stopping").log("Application shutting down");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        log.atInfo().addKeyValue("event", "http_request")
                .addKeyValue("method", request.getMethod()).addKeyValue("path", request.getRequestURI())
                .addKeyValue("ip", request.getRemoteAddr()).log("Incoming request");
        try {
            chain.doFilter(request, response);
        } catch (Exception ex) {
            log.atError().addKeyValue("event", "application_error")
                    .addKeyValue("exception", ex.getClass().getName()).log("Request failed");
            throw ex;
        }
    }
}
