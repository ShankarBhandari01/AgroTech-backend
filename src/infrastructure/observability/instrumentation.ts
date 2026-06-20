import { NodeSDK } from '@opentelemetry/sdk-node';

import { getNodeAutoInstrumentations } from '@opentelemetry/auto-instrumentations-node';

import { OTLPTraceExporter } from '@opentelemetry/exporter-trace-otlp-http';


const sdk = new NodeSDK({
  traceExporter: new OTLPTraceExporter({
    url: process.env.OPENTELEMETRY_EXPORTER_OTLP_ENDPOINT,
  }),

  instrumentations: [
    getNodeAutoInstrumentations({
      '@opentelemetry/instrumentation-fs': {
        enabled: false,
      },
    }),
  ],
});

sdk.start();

console.log('OpenTelemetry initialized');
