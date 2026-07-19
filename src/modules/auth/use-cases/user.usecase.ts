import { Injectable } from '@nestjs/common';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { UserRepository } from '../repository/user.repository';
@Injectable()
export class UserUseCase {
  constructor(
    private readonly userRepository: UserRepository,
    private readonly context: RequestContextService,
  ) {}

  async getCurrentUser() {
    const store = this.context.getStore();
    if (!store) {
      throw new Error('Request context is not available');
    }

    const userId = store.userId;
    const tenants = store.tenantId;
    if (!userId) {
      throw new Error('User ID is not available in the request context');
    }
    if (!tenants) {
      throw new Error('Tenants name is not available in the request context');
    }
    const user = await this.userRepository.findById(userId, tenants);
    if (!user) {
      throw new Error(`User with ID ${userId} not found`);
    }
    return user;
  }
}
