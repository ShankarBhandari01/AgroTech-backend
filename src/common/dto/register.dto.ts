import { IsEmail, IsNotEmpty, MinLength } from 'class-validator';

export class RegisterDto {
  @IsNotEmpty()
  organizationName: string;

  @IsEmail()
  email: string;

  @IsNotEmpty()
  @MinLength(6)
  password: string;

  constructor(email: string, password: string, organizationName: string) {
    this.email = email;
    this.password = password;
    this.organizationName = organizationName;
  }
}