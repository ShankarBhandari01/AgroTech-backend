import { context, trace } from '@opentelemetry/api';
import { LogContextService } from './logContext/log-context.service';

export const createMixin = (logContext: LogContextService) => {
  return () => {
    const base = logContext.get(); // ALS + request data
    return {
      ...base,
    };
  };
};
