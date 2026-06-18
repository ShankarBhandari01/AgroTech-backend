import { JwtSignOptions } from '@nestjs/jwt';

export interface JwtSigningOptions extends JwtSignOptions {
  secret: string;
  privateKey?: string | Buffer;
  issuer?: string;
  audience?: string | string[];
  subject?: string;
  jwtId?: string;
  keyId?: string;
}

export interface JwtVerificationOptions extends JwtSignOptions {
  secret: string;
  publicKey?: string | Buffer;
  algorithms?: Algorithm[];
  issuer?: string;
  audience?: string | string[];
  clockTolerance?: number;
  ignoreExpiration?: boolean;
}
