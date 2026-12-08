package dev.forgex.core.generator;

import freemarker.core.TemplateClassResolver;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.util.Map;

/**
 * Restricted FreeMarker renderer (ADR-021): string templates only, no API built-ins, no class
 * resolution, no includes (no template loader is configured), bounded output size and exceptions
 * propagated to the generator.
 */
public final class FreeMarkerRenderer {

    private final Configuration configuration;

    public FreeMarkerRenderer() {
        configuration = new Configuration(Configuration.VERSION_2_3_34);
        configuration.setDefaultEncoding("UTF-8");
        // Machine-format numbers (no locale grouping) and plain booleans: generated YAML/properties
        // must stay parseable regardless of the platform locale.
        configuration.setNumberFormat("0");
        configuration.setBooleanFormat("true,false");
        configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        configuration.setLogTemplateExceptions(false);
        configuration.setWrapUncheckedExceptions(true);
        configuration.setAPIBuiltinEnabled(false);
        configuration.setNewBuiltinClassResolver(TemplateClassResolver.ALLOWS_NOTHING_RESOLVER);
        configuration.setLocalizedLookup(false);
    }

    public String render(String name, String templateText, Map<String, Object> model, long maxBytes) {
        try {
            Template template = new Template(name, new java.io.StringReader(templateText), configuration);
            LimitedWriter writer = new LimitedWriter(maxBytes);
            template.process(model, writer);
            return writer.content();
        } catch (TemplateException e) {
            throw GenerationException.blocked(
                    "RENDER_FAILED",
                    "Template '" + name + "' failed to render: " + rootMessage(e),
                    "Fix the template expression or the parameters it references.");
        } catch (IOException e) {
            throw GenerationException.blocked(
                    "RENDER_OUTPUT_TOO_LARGE",
                    "Template '" + name + "' produced more than " + maxBytes + " bytes.",
                    "Reduce the generated file size or split the template.");
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? throwable.getClass().getSimpleName() : cause.getMessage();
    }

    private static final class LimitedWriter extends Writer {

        private final long limit;
        private final StringWriter delegate = new StringWriter();
        private long written;

        private LimitedWriter(long limit) {
            this.limit = limit;
        }

        @Override
        public void write(char[] buffer, int offset, int length) throws IOException {
            written += length;
            if (written > limit) {
                throw new IOException("render output limit exceeded");
            }
            delegate.write(buffer, offset, length);
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}

        private String content() {
            return delegate.toString();
        }
    }
}
