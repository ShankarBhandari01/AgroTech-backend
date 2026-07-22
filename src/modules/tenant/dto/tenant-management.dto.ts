import { IsNotEmpty, IsString, IsEnum, IsOptional, Matches } from 'class-validator';
import { Transform } from 'class-transformer';

export enum TenantTypeEnum {
  PLATFORM = 'PLATFORM',
  GOVERNMENT = 'GOVERNMENT',
  NGO = 'NGO',
  COMPANY = 'COMPANY',
  COOPERATIVE = 'COOPERATIVE',
}

export enum TenantStatusEnum {
  ACTIVE = 'ACTIVE',
  SUSPENDED = 'SUSPENDED',
  DELETED = 'DELETED',
}

export class CreateTenantDto {
  @IsNotEmpty()
  @IsString()
  name!: string;

  @IsOptional()
  @IsString()
  @Matches(/^[a-z0-9-]+$/, {
    message: 'Slug must contain only lowercase letters, numbers, and hyphens',
  })
  @Transform(({ value }) => value?.trim()?.toLowerCase())
  slug?: string;

  @IsNotEmpty()
  @IsEnum(TenantTypeEnum)
  type!: TenantTypeEnum;
}

export class UpdateTenantDto {
  @IsOptional()
  @IsString()
  name?: string;

  @IsOptional()
  @IsString()
  @Matches(/^[a-z0-9-]+$/, {
    message: 'Slug must contain only lowercase letters, numbers, and hyphens',
  })
  @Transform(({ value }) => value?.trim()?.toLowerCase())
  slug?: string;

  @IsOptional()
  @IsEnum(TenantTypeEnum)
  type?: TenantTypeEnum;
}

export class UpdateTenantStatusDto {
  @IsNotEmpty()
  @IsEnum(TenantStatusEnum)
  status!: TenantStatusEnum;
}
