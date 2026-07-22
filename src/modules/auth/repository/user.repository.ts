import { Injectable, ServiceUnavailableException } from '@nestjs/common';
import { eq, and, or, ilike, count, desc, sql } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { users } from '../../../infrastructure/database/schemas/users/user.schema';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { User } from '../../../common/types/user-type';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { roles } from '../../../infrastructure/database/schemas/roles/role.schema';
import { RoleEnum } from '../../../common/enums/role.enum';
import { CreateFarmerDto } from '../../farmers/dto/create.farmer.dto';
import { farmersProfiles } from '../../../infrastructure/database/schemas/users/farmer.schema';
import { extensionWorkerProfiles } from '../../../infrastructure/database/schemas/users/extension-worker-profiles';
import { officeUserProfiles } from '../../../infrastructure/database/schemas/users/office-user-profiles';
import { userRoles } from '../../../infrastructure/database/schemas/roles/user.roles';
import { farmerMlProfiles } from '../../../infrastructure/database/schemas/farmersML/farmer-ml-profiles.schema';

import { extensionWorkerSpecialties } from '../../../infrastructure/database/schemas/speciality/extension-worker-specialties';

const joins = {
  tenant: true,
  roles: {
    with: {
      role: {
        with: {
          rolePermissions: {
            with: {
              permission: true,
            },
          },
        },
      },
    },
  },
  extensionWorker: {
    with: {
      region: true,
      specialties: {
        with: {
          specialty: true,
        },
      },
    },
  },
  farmer: {
    with: {
      region: true,
    },
  },
  officeProfile: true,
};

@Injectable()
export class UserRepository extends BaseRepository {
  constructor(
    readonly loggerService: LoggerService,
    readonly dbService: DrizzleService,
    readonly dbExecutor: DbExecutorService,
  ) {
    super(dbExecutor, dbService, loggerService);
  }
  async findById(id: string, tenantId: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: and(eq(users.id, id), eq(users.tenantId, tenantId)),
        with: joins,
      });
    });
  }
  async findByEmail(email: string, tenantId: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: and(
          eq(users.email, email.toLocaleLowerCase()),
          eq(users.tenantId, tenantId),
        ),
        with: joins,
      });
    });
  }

  async findUserByPhoneNumber(
    phone: string,
    tenants: string,
  ): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: and(eq(users.phone, phone), eq(users.tenantId, tenants)),
      });
    });
  }
  async findRoleById(id: string) {
    return await this.dbService.db.query.roles.findFirst({
      where: eq(roles.id, id),
    });
  }

  async createUser(data: {
    firstName: string;
    lastName: string;
    address: string;
    email: string;
    phone: string;
    passwordHash: string;
    tenantId: string;
  }) {
    const [user] = await this.dbService.db
      .insert(users)
      .values(data)
      .returning();

    return user;
  }

  async createProfileTx(tx: any, data: any, profileType: string) {
    let profile: any;
    switch (profileType) {
      case RoleEnum.FARMER:
        profile = await tx.insert(farmersProfiles).values(data).returning();
        // create empty ML profile
        await tx.insert(farmerMlProfiles).values({ farmerId: data.userId });
        break;
      case RoleEnum.OFFICE_USER: {
        const mappedData = {
          userId: data.userId,
          department: data.department || data.employeeCode || data.employee_code || data.employeeId,
          designation: data.designation || data.jobTitle || data.job_title,
          employeeCode: data.employeeCode || data.employee_code || data.department || data.employeeId,
          jobTitle: data.jobTitle || data.job_title || data.designation,
        };
        profile = await tx.insert(officeUserProfiles).values(mappedData).returning();
        break;
      }
      case RoleEnum.EXTENSION_WORKER: {
        const { specialtyIds, specialties: specList, ...workerData } = data;
        const [extProfile] = await tx
          .insert(extensionWorkerProfiles)
          .values(workerData)
          .returning();

        const sIds = specialtyIds || specList;
        if (sIds && Array.isArray(sIds) && extProfile) {
          for (const sId of sIds) {
            await tx
              .insert(extensionWorkerSpecialties)
              .values({ workerId: extProfile.id, specialtyId: sId })
              .onConflictDoNothing();
          }
        }
        profile = extProfile;
        break;
      }
    }
    return [profile];
  }

  async getAllUsers(
    tenantId: string,
    status?: string,
    page = 1,
    limit = 10,
    search?: string,
  ) {
    return this.dbExecutor.execute(async () => {
      const conditions: any[] = [eq(users.tenantId, tenantId)];
      if (status) {
        conditions.push(eq(users.status, status));
      }
      if (search) {
        const searchPattern = `%${search}%`;
        conditions.push(
          or(
            ilike(users.firstName, searchPattern),
            ilike(users.lastName, searchPattern),
            ilike(users.email, searchPattern),
          ),
        );
      }

      const offset = (page - 1) * limit;

      const [data, totalResult] = await Promise.all([
        this.dbService.db.query.users.findMany({
          where: and(...conditions),
          with: joins,
          orderBy: (users, { desc }) => [desc(users.createdAt), desc(users.id)],
          limit: limit,
          offset: offset,
        }),
        this.dbService.db
          .select({ total: count() })
          .from(users)
          .where(and(...conditions)),
      ]);

      const total = Number(totalResult[0].total);
      const totalPages = Math.ceil(total / limit);

      return {
        data,
        pagination: {
          page: Number(page),
          limit: Number(limit),
          total,
          totalPages,
          hasNextPage: Number(page) < totalPages,
          hasPreviousPage: Number(page) > 1,
        },
      };
    });
  }

  async updateUser(tx: any, id: string, tenantId: string, data: any) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await tx
        .update(users)
        .set({ ...data, updatedAt: new Date() })
        .where(and(eq(users.id, id), eq(users.tenantId, tenantId)))
        .returning();
      return updated;
    });
  }

  async updateUserStatus(id: string, tenantId: string, status: string) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await this.dbService.db
        .update(users)
        .set({ status, updatedAt: new Date() })
        .where(and(eq(users.id, id), eq(users.tenantId, tenantId)))
        .returning();
      return updated;
    });
  }

  async deleteUser(id: string, tenantId: string) {
    return this.dbExecutor.execute(async () => {
      const [deleted] = await this.dbService.db
        .delete(users)
        .where(and(eq(users.id, id), eq(users.tenantId, tenantId)))
        .returning();
      return deleted;
    });
  }

  async upsertProfile(
    tx: any,
    userId: string,
    roleName: string,
    profileData: any,
  ) {
    return this.dbExecutor.execute(async () => {
      if (roleName === 'FARMER') {
        await tx
          .insert(farmersProfiles)
          .values({ userId, ...profileData })
          .onConflictDoUpdate({
            target: farmersProfiles.userId,
            set: { ...profileData, updatedAt: new Date() },
          });

        await tx
          .insert(farmerMlProfiles)
          .values({ farmerId: userId })
          .onConflictDoNothing();
      } else if (roleName === 'EXTENSION_WORKER') {
        const activeCases =
          profileData.active_cases !== undefined
            ? profileData.active_cases
            : profileData.activeCases;

        const mappedData = {
          regionId: profileData.regionId || profileData.region_id,
          activeCases: activeCases || 0,
        };

        const [profile] = await tx
          .insert(extensionWorkerProfiles)
          .values({ userId, ...mappedData })
          .onConflictDoUpdate({
            target: extensionWorkerProfiles.userId,
            set: { ...mappedData, updatedAt: new Date() },
          })
          .returning();

        const sIds = profileData.specialtyIds || profileData.specialties;
        if (sIds && Array.isArray(sIds) && profile) {
          await tx
            .delete(extensionWorkerSpecialties)
            .where(eq(extensionWorkerSpecialties.workerId, profile.id));

          for (const sId of sIds) {
            await tx
              .insert(extensionWorkerSpecialties)
              .values({ workerId: profile.id, specialtyId: sId })
              .onConflictDoNothing();
          }
        }
      } else if (roleName === 'OFFICE_USER' || roleName === 'ADMIN' || roleName === 'SUPER_ADMIN') {
        const mappedData = {
          department: profileData.department || profileData.dept || '',
          designation: profileData.designation || profileData.jobTitle || profileData.job_title || '',
          employeeCode: profileData.employeeCode || profileData.employee_code || profileData.employeeId || '',
          jobTitle: profileData.jobTitle || profileData.job_title || profileData.designation || '',
        };
        await tx
          .insert(officeUserProfiles)
          .values({ userId, ...mappedData })
          .onConflictDoUpdate({
            target: officeUserProfiles.userId,
            set: { ...mappedData, updatedAt: new Date() },
          });
      }
    });
  }

  async deleteUserRoles(tx: any, userId: string) {
    await tx.delete(userRoles).where(eq(userRoles.userId, userId));
  }

  async getRankedFarmers(
    tenantId: string,
    lga?: string,
    status?: string,
    page = 1,
    limit = 10,
    isHighRisk?: boolean,
    highRiskThreshold?: number,
    createdBy?: string,
  ) {
    return this.dbExecutor.execute(async () => {
      const conditions: any[] = [eq(users.tenantId, tenantId)];
      if (lga) {
        conditions.push(eq(farmersProfiles.lga, lga));
      }

      // Handle High Risk filter
      if (status === 'HIGH_RISK' || isHighRisk) {
        const threshold = highRiskThreshold || 70;
        conditions.push(
          sql`${farmersProfiles.vulnerabilityScore} >= ${threshold}`,
        );
      }

      // Handle Verification Status filter
      if (
        status === 'APPROVED' ||
        (isHighRisk && !status) ||
        status === 'HIGH_RISK'
      ) {
        // Typically High Risk implies we only want approved unless explicitly asked for something else
        conditions.push(eq(farmersProfiles.verificationStatus, 'APPROVED'));
      } else if (status === 'PENDING') {
        conditions.push(eq(farmersProfiles.verificationStatus, 'PENDING'));
      } else if (status === 'REJECTED') {
        conditions.push(eq(farmersProfiles.verificationStatus, 'REJECTED'));
      } else if (
        status &&
        status !== 'ALL' &&
        status !== 'ALL_FARMERS' &&
        status !== 'HIGH_RISK' &&
        status !== ''
      ) {
        conditions.push(eq(farmersProfiles.verificationStatus, status));
      }
      // If status === 'ALL_FARMERS' or 'ALL' or '', we do NOT filter by verificationStatus, showing everyone!

      if (createdBy) {
        conditions.push(eq(users.createdBy, createdBy));
      }

      const offset = (page - 1) * limit;

      const [data, totalResult] = await Promise.all([
        this.dbService.db
          .select({
            user: users,
            profile: farmersProfiles,
          })
          .from(farmersProfiles)
          .innerJoin(users, eq(users.id, farmersProfiles.userId))
          .where(and(...conditions))
          .orderBy((t) => [desc(t.user.createdAt), desc(t.user.id)])
          .limit(limit)
          .offset(offset),

        this.dbService.db
          .select({ total: count() })
          .from(farmersProfiles)
          .innerJoin(users, eq(users.id, farmersProfiles.userId))
          .where(and(...conditions)),
      ]);

      const total = Number(totalResult[0].total);
      const totalPages = Math.ceil(total / limit);

      return {
        data: data.map((r) => {
          const { passwordHash, ...userWithoutPassword } = r.user;
          return { ...userWithoutPassword, profile: r.profile };
        }),
        pagination: {
          page: Number(page),
          limit: Number(limit),
          total,
          totalPages,
          hasNextPage: Number(page) < totalPages,
          hasPreviousPage: Number(page) > 1,
        },
      };
    });
  }

  async reviewFarmer(
    userId: string,
    tenantId: string,
    status: string,
    reason?: string,
  ) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await this.dbService.db
        .update(farmersProfiles)
        .set({
          verificationStatus: status,
          rejectionReason: reason || null,
          updatedAt: new Date(),
        })
        .where(
          eq(farmersProfiles.userId, userId)
        )
        .returning();
      return updated;
    });
  }
}
