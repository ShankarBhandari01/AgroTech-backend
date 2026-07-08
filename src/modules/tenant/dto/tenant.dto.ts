import {
  IsEmail,
  IsEnum,
  IsNotEmpty,
  IsOptional,
  IsString,
  MinLength,
} from 'class-validator';

export enum TenantType {
  PLATFORM = 'PLATFORM',
  GOVERNMENT = 'GOVERNMENT',
  NGO = 'NGO',
  COMPANY = 'COMPANY',
  COOPERATIVE = 'COOPERATIVE',
}

export class RegisterTenantDto {
  // Tenant information
  @IsNotEmpty()
  @IsString()
  name!: string;

  @IsOptional()
  @IsEnum(TenantType)
  type?: TenantType;

  // Organization contact
  @IsOptional()
  @IsString()
  phone?: string;

  @IsOptional()
  @IsEmail()
  email?: string;

  @IsOptional()
  @IsString()
  address?: string;

  @IsOptional()
  @IsString()
  country?: string;

  @IsOptional()
  @IsString()
  state?: string;

  // Initial owner user
  @IsNotEmpty()
  @IsString()
  firstName!: string;

  @IsNotEmpty()
  @IsString()
  lastName!: string;

  @IsNotEmpty()
  @IsEmail()
  ownerEmail!: string;

  @IsNotEmpty()
  @IsString()
  ownerPhone!: string;

  @IsNotEmpty()
  @MinLength(8)
  password!: string;
}
