import { IsEmail, IsNotEmpty, MinLength } from 'class-validator';
import { LoginDto } from './login.dto';

export class RegisterDto extends LoginDto {
  @IsNotEmpty()
  organizationName!: string;

  @IsNotEmpty()
  roleId!: string;
}
