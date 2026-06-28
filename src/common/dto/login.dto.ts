import {
  IsEmail,
  IsString,
  MinLength,
  IsNotEmpty,
  Matches,
} from 'class-validator';
import { Transform } from 'class-transformer';
export class LoginDto {
  @IsEmail()
  @IsString()
  email!: string;

  @IsString()
  @IsNotEmpty()
  @Transform(({ value }) => value.trim())
  password!: string;
}
