import { Injectable, ConflictException } from '@nestjs/common';
import { UserRepository } from '../user.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { JwtService } from '@nestjs/jwt/dist/jwt.service';

@Injectable()
export class LoginUserUseCase {
  constructor(
    private readonly users: UserRepository,
    private readonly jwtService: JwtService,
    private readonly passwordService: PasswordService,
  ) {}

  async execute(email: string, password: string) {
    const user = await this.users.findByEmail(email);

    if (!user) {
      throw new ConflictException('Invalid credentials');
    }

    const passwordValid = await this.passwordService.compare(
      password,
      user.passwordHash,
    );

    if (!passwordValid) {
      throw new ConflictException('Invalid credentials');
    }

    const payload = {
      sub: user.id,
      tenantId: user.tenantId,
      role: user.role,
    };

    const accessToken = await this.jwtService.signAsync(payload, {
      expiresIn: '15m',
    });

    const refreshToken = await this.jwtService.signAsync(payload, {
      expiresIn: '7d',
    });

    return {
      accessToken,
      refreshToken,
      user: {
        id: user.id,
        email: user.email,
        role: user.role,
      },
    };
  }
}
