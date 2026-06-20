import { IsEmail, IsNotEmpty, MinLength } from 'class-validator';
import { LoginDto } from './login.dto';

export class RegisterDto extends LoginDto {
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
