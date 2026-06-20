import { SetMetadata } from '@nestjs/common';

export const TRACE_KEY = 'trace:name';

export const Trace = (name?: string) => SetMetadata(TRACE_KEY, name);
