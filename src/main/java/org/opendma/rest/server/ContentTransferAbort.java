package org.opendma.rest.server;

import java.io.IOException;
import java.util.function.Consumer;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;

import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.apache.coyote.ActionCode;
import org.springframework.boot.context.embedded.EmbeddedServletContainerCustomizer;
import org.springframework.boot.context.embedded.tomcat.TomcatEmbeddedServletContainerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ContentTransferAbort {

    private static final String ABORT = ContentTransferAbort.class.getName();

    @Bean
    EmbeddedServletContainerCustomizer contentTransferAbortCustomizer() {
        return factory -> {
            if (factory instanceof TomcatEmbeddedServletContainerFactory) {
                ((TomcatEmbeddedServletContainerFactory) factory).addContextValves(new AbortValve());
            }
        };
    }

    static void abort(HttpServletRequest request, Throwable failure) {
        Object abort = request.getAttribute(ABORT);
        if (abort != null) {
            @SuppressWarnings("unchecked")
            Consumer<Throwable> handler = (Consumer<Throwable>) abort;
            handler.accept(failure);
        }
    }

    private static class AbortValve extends ValveBase {
        AbortValve() {
            super(true);
        }

        @Override
        public void invoke(Request request, Response response) throws IOException, ServletException {
            // A servlet exception alone can leave a partial response open or finish its chunked framing.
            request.setAttribute(ABORT, (Consumer<Throwable>) failure ->
                    response.getCoyoteResponse().action(ActionCode.CLOSE_NOW, failure));
            try {
                getNext().invoke(request, response);
            } finally {
                request.removeAttribute(ABORT);
            }
        }
    }
}
