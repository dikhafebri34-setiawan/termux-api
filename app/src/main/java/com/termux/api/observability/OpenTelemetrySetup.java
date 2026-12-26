package com.termux.api.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.exporter.otlp.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;

/** Initializes optional OTLP/HTTP tracing and logging for the Android process. */
public final class OpenTelemetrySetup {
    private static final String DEFAULT_SERVICE_NAME = "termux-api";

    private static volatile OpenTelemetry instance;

    private OpenTelemetrySetup() {}

    public static synchronized OpenTelemetry initialize() {
        if (instance != null) {
            return instance;
        }

        String apiKey = environment("MONOSCOPE_API_KEY");
        String endpoint = environment("OTEL_EXPORTER_OTLP_ENDPOINT");
        if (isBlank(apiKey) || isBlank(endpoint)) {
            instance = OpenTelemetry.noop();
            return instance;
        }

        String serviceName = environment("OTEL_SERVICE_NAME");
        if (isBlank(serviceName)) {
            serviceName = DEFAULT_SERVICE_NAME;
        }

        Resource resource = Resource.create(
                Attributes.of(AttributeKey.stringKey("service.name"), serviceName));
        String authorization = "Bearer " + apiKey.trim();

        OtlpHttpSpanExporter spanExporter = OtlpHttpSpanExporter.builder()
                .setEndpoint(signalEndpoint(endpoint, "traces"))
                .addHeader("Authorization", authorization)
                .build();
        OtlpHttpLogRecordExporter logExporter = OtlpHttpLogRecordExporter.builder()
                .setEndpoint(signalEndpoint(endpoint, "logs"))
                .addHeader("Authorization", authorization)
                .build();

        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .setResource(resource)
                .addSpanProcessor(BatchSpanProcessor.builder(spanExporter).build())
                .build();
        SdkLoggerProvider loggerProvider = SdkLoggerProvider.builder()
                .setResource(resource)
                .addLogRecordProcessor(BatchLogRecordProcessor.builder(logExporter).build())
                .build();

        instance = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setLoggerProvider(loggerProvider)
                .buildAndRegisterGlobal();
        return instance;
    }

    private static String signalEndpoint(String endpoint, String signal) {
        String base = endpoint.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/v1/traces")) {
            base = base.substring(0, base.length() - "/v1/traces".length());
        } else if (base.endsWith("/v1/logs")) {
            base = base.substring(0, base.length() - "/v1/logs".length());
        }
        return base + "/v1/" + signal;
    }

    private static String environment(String name) {
        return System.getenv(name);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
