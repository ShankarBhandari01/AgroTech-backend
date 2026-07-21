import { FastifyReply, FastifyRequest } from 'fastify';
import { COOKIE_CONFIG } from '../../infrastructure/config/cookies.config';

export function assignAuthCookies(
  reply: FastifyReply,
  tokens: { refreshToken: string },
  remember?: boolean,
) {
  const secure = process.env.NODE_ENV === 'production';

  (reply as any).setCookie('refreshToken', tokens.refreshToken, {
    ...COOKIE_CONFIG.refreshToken,
    secure,
    maxAge: remember ? COOKIE_CONFIG.refreshToken.maxAge : undefined, // undefined makes it a session cookie
  });
}

export function logout(request: FastifyRequest, response: FastifyReply) {
  const secure = process.env.NODE_ENV === 'production';
  const session = (request as any).session;
  session.delete();
  (response as any).clearCookie('refreshToken', {
    ...COOKIE_CONFIG.refreshToken,
    secure,
    maxAge: 0,
  });
}
