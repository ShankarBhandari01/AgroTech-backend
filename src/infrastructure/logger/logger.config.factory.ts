import { Params } from 'nestjs-pino';
import { LogContextService } from './logContext/log-context.service';
import { createMixin } from './mixin';

export const createLoggerConfig = (logContext: LogContextService): Params => {
  const isProd = process.env.NODE_ENV === 'production';
  return {
    pinoHttp: {
      level: isProd ? 'info' : 'debug',

      autoLogging: true,

      mixin: createMixin(logContext),

      redact: {
        paths: [
          'req.headers.authorization',
          'req.headers.cookie',
          'password',
          'passwordHash',
        ],
        censor: '[REDACTED]',
      },

      transport: isProd
        ? {
            target: 'pino-pretty',
            options: {
              singleLine: false,
              colorize: true,
            },
          }
        : {
            target: 'pino-pretty',
            options: {
              singleLine: false,
              colorize: true,
            },
          },
    },
  };
};
