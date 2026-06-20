import { FastifyReply } from 'fastify';
import { COOKIE_CONFIG } from '../../infrastructure/config/cookies.config';

export function assignAuthCookies(
  reply: FastifyReply,
  tokens: { accessToken: string; refreshToken: string },
) {
  const secure = process.env.NODE_ENV === 'production';

  reply.setCookie('accessToken', tokens.accessToken, {
    ...COOKIE_CONFIG.accessToken,
    secure,
  });

  reply.setCookie('refreshToken', tokens.refreshToken, {
    ...COOKIE_CONFIG.refreshToken,
    secure,
  });
}
