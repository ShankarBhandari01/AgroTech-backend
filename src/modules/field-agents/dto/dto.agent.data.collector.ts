import {
  IsAlphanumeric,
  IsEmail,
  IsNotEmpty,
  Max,
  Matches,
  Length,
  MinLength,
} from 'class-validator';
import { Transform } from 'class-transformer';
import { LoginDto } from '../../../common/dto/login.dto';

export class DataCollectorDto extends LoginDto {
  @IsNotEmpty()
  firstName!: string;
  @IsNotEmpty()
  lastName!: string;
  @IsNotEmpty()
  phone!: string;
  @IsNotEmpty()
  address!: string;
  @IsNotEmpty()
  roleId!: string;
}
