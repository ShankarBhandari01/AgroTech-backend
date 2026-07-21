import {
  IsEmail,
  IsNotEmpty,
  MinLength,
  IsString,
  Matches,
  IsOptional,
} from 'class-validator';
import { Transform } from 'class-transformer';
import { RoleEnum } from '../enums/role.enum';

export class RegisterDto<T> {
  @IsNotEmpty()
  firstName!: string;

  @IsNotEmpty()
  lastName!: string;

  @IsNotEmpty()
  phone!: string;

  @IsNotEmpty()
  address!: string;

  @IsNotEmpty()
  roles?: RoleEnum[];

  @IsEmail()
  @IsString()
  @Transform(({ value }) => value.trim())
  email!: string;

  @IsString()
  @IsNotEmpty()
  @MinLength(6, { message: 'Password must be at lead 8 characters long' })
  @Matches(/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,30}$/, {
    message:
      'Password must contain at least one uppercase letter, one lowercase letter, one number, and one special character',
  })
  @Transform(({ value }) => value.trim())
  password!: string;

  @IsOptional()
  userProfile?: T;
  
  @IsOptional()
  tenantId?: string;
}
